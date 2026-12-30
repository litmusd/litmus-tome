package dev.litmus.tome;

import dev.litmus.tome.api.TomeApi.*;
import dev.litmus.tome.net.Wire;
import dev.litmus.tome.net.Wire.*;
import java.util.*;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

final class EditorModel {
  record Row(Entry entry, UUID parent, int depth, int index) {
    UUID id() {
      return entry.id();
    }
  }

  final UUID token;
  final boolean lectern, notebook;

  int count() {
    return info == null
        ? 0
        : info.count() + draft.size() - draft.saved.codePointCount(0, draft.saved.length());
  }

  boolean itemActions() {
    return !lectern && !notebook;
  }

  int limit() {
    return notebook
        ? dev.litmus.tome.core.Book.NOTEBOOK_LIMIT
        : dev.litmus.tome.core.Book.ITEM_LIMIT;
  }

  long version;
  Info info;
  final Draft draft = new Draft();
  final List<Row> tree = new ArrayList<>();
  private Request pending;
  private Consumer<Response> receive;
  String notice = "";
  boolean lost;
  final Runnable refresh;

  EditorModel(UUID token, long version, boolean lectern, boolean notebook, Runnable refresh) {
    this.token = token;
    this.version = version;
    this.lectern = lectern;
    this.notebook = notebook;
    this.refresh = refresh;
  }

  boolean busy() {
    return pending != null;
  }

  boolean editable() {
    return !lost && !lectern && info != null && !info.state().equals("signed");
  }

  Row row(UUID key) {
    return tree.stream().filter(r -> r.id().equals(key)).findFirst().orElse(null);
  }

  void send(
      Action action,
      UUID node,
      UUID parent,
      int index,
      String title,
      String summary,
      String value,
      Consumer<Response> next) {
    if (busy() || lost) return;
    pending =
        new Request(
            token, UUID.randomUUID(), version, action, node, parent, index, title, summary, value);
    receive = next;
    notice = "";
    ClientPlayNetworking.send(Wire.CHANNEL, pending.encode());
    refresh.run();
  }

  void accept(Response response) {
    if (pending == null
        || !pending.operation().equals(response.operation())
        || !token.equals(response.token())) return;
    var callback = receive;
    pending = null;
    receive = null;
    if (!response.error().isEmpty()) {
      failed(response.error());
      return;
    }
    callback.accept(response);
    refresh.run();
  }

  void failed(String message) {
    if (draft.saving) draft.finish(false);
    pending = null;
    receive = null;
    notice = message;
    if (message.equals("BOOK_ACCESS_LOST")
        || message.equals("BOOK_SESSION_EXPIRED")
        || message.equals("OUTCOME_UNKNOWN")
        || message.equals("BOOK_VERSION_CONFLICT")) lost = true;
    refresh.run();
  }

  void start() {
    tree.clear();
    draft.load(null, "");
    info = null;
    info(() -> reload(null));
  }

  private void info(Runnable next) {
    send(
        Action.INFO,
        null,
        null,
        0,
        "",
        "",
        "",
        r -> {
          info = r.info();
          next.run();
        });
  }

  private void reload(UUID prefer) {
    var rows = new ArrayList<Row>();
    directory(
        rows,
        null,
        0,
        0,
        () -> {
          tree.clear();
          tree.addAll(rows);
          UUID section =
              row(prefer) != null
                  ? prefer
                  : tree.stream().filter(r -> r.depth == 2).map(Row::id).findFirst().orElse(null);
          if (section == null) draft.load(null, "");
          else read(section, () -> {});
        });
  }

  private void directory(List<Row> rows, UUID parent, int depth, int page, Runnable done) {
    send(
        Action.LIST,
        parent,
        null,
        page,
        "",
        "",
        "",
        r -> {
          var dir = r.directory();
          var queue = new ArrayDeque<>(dir.items());
          children(
              rows,
              queue,
              parent,
              depth,
              page * 10,
              () -> {
                if (dir.hasMore()) directory(rows, parent, depth, page + 1, done);
                else done.run();
              });
        });
  }

  private void children(
      List<Row> rows, ArrayDeque<Entry> queue, UUID parent, int depth, int index, Runnable done) {
    if (queue.isEmpty()) {
      done.run();
      return;
    }
    var child = queue.remove();
    rows.add(new Row(child, parent, depth, index));
    Runnable more = () -> children(rows, queue, parent, depth, index + 1, done);
    if (depth == 2) more.run();
    else directory(rows, child.id(), depth + 1, 0, more);
  }

  void read(UUID section, Runnable selected) {
    part(section, 0, new StringBuilder(), selected);
  }

  private void part(UUID section, int offset, StringBuilder result, Runnable selected) {
    send(
        Action.READ,
        section,
        null,
        offset,
        "",
        "",
        "",
        r -> {
          var chunk = r.text();
          result.append(chunk.content());
          if (chunk.hasMore()) part(section, chunk.nextOffset(), result, selected);
          else {
            draft.load(section, result.toString());
            selected.run();
          }
        });
  }

  void save(Runnable next) {
    if (!editable() || busy()) return;
    if (!draft.fits()) {
      failed("Maximum 5,000 characters");
      return;
    }
    var edit = draft.begin();
    send(
        Action.WRITE,
        edit.id(),
        null,
        0,
        "",
        "",
        edit.body(),
        r -> {
          version = r.outcome().version();
          info =
              new Info(
                  r.outcome().bookId(),
                  info.title(),
                  "editable",
                  info.count()
                      + draft.size()
                      - draft.saved.codePointCount(0, draft.saved.length()));
          draft.finish(true);
          notice = "Saved";
          next.run();
        });
  }

  void outline(Edit edit) {
    send(
        Action.OUTLINE,
        edit.node(),
        edit.parent(),
        edit.index(),
        edit.title(),
        edit.summary(),
        edit.op().name(),
        r -> {
          version = r.outcome().version();
          var previous = draft.id;
          draft.load(null, "");
          tree.clear();
          info = null;
          info(() -> reload(previous));
        });
  }

  void title(Action action, String title) {
    send(
        action,
        null,
        null,
        0,
        title,
        "",
        "",
        r -> {
          version = r.outcome().version();
          info =
              new Info(
                  r.outcome().bookId(),
                  title,
                  action == Action.SIGN ? "signed" : "editable",
                  info.count()
                      - info.title().codePointCount(0, info.title().length())
                      + title.codePointCount(0, title.length()));
          notice = "Saved";
        });
  }
}
