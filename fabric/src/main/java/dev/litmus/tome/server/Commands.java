package dev.litmus.tome.server;

import static dev.litmus.tome.core.BookService.*;

import dev.litmus.tome.adapter.BookCarrierAdapter;
import dev.litmus.tome.api.TomeApi;
import dev.litmus.tome.core.Book;
import dev.litmus.tome.core.Book.Failure;
import dev.litmus.tome.runtime.TomeServerRuntime;
import java.util.*;
import java.util.function.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public final class Commands implements TomeApi {
  private final TomeServerRuntime runtime;
  private final Map<UUID, BookSession> sessions = new HashMap<>();
  private final List<BiConsumer<ServerPlayer, UUID>> listeners = new ArrayList<>();

  public Commands(TomeServerRuntime runtime) {
    this.runtime = runtime;
  }

  public Set<String> capabilities() {
    if (runtime.database.notebooksReady()) return Set.of("tome.item_book.v1", "tome.notebook.v1");
    return runtime.database.ready() ? Set.of("tome.item_book.v1") : Set.of();
  }

  public Header readHeader(ItemStack item) {
    var h = BookCarrierAdapter.read(item);
    return h == null ? null : new Header(h.id(), h.title(), h.author(), h.state());
  }

  public AutoCloseable onAccessLost(BiConsumer<ServerPlayer, UUID> callback) {
    listeners.add(callback);
    return () -> listeners.remove(callback);
  }

  private boolean current(ServerPlayer p) {
    return p.server.isSameThread()
        && TomeServerRuntime.get(p.server) == runtime
        && p.server.getPlayerList().getPlayer(p.getUUID()) == p;
  }

  private void lost(BookSession s) {
    if (sessions.remove(s.token) == null) return;
    s.close();
    for (var callback : List.copyOf(listeners))
      try {
        callback.accept(s.owner(), s.token);
      } catch (RuntimeException e) {
        org.slf4j.LoggerFactory.getLogger("litmus_tome").warn("Access listener failed");
      }
  }

  public void tick() {
    for (var s : List.copyOf(sessions.values())) if (!s.valid(s.owner())) lost(s);
  }

  public void close() {
    sessions.values().forEach(BookSession::close);
    sessions.clear();
    listeners.clear();
  }

  public void closeBook(ServerPlayer p, UUID token) {
    var s = sessions.get(token);
    if (s != null && s.owner() == p) {
      sessions.remove(token);
      s.close();
    }
  }

  private BookSession session(ServerPlayer p, UUID token) {
    var s = sessions.get(token);
    if (s == null || s.owner() != p) throw new Failure("BOOK_SESSION_EXPIRED");
    if (!s.valid(p)) {
      lost(s);
      throw new Failure("BOOK_ACCESS_LOST");
    }
    return s;
  }

  private static <T> void guarded(Consumer<Reply<T>> done, Runnable work) {
    try {
      work.run();
    } catch (Failure failure) {
      done.accept(new Reply<>(null, failure.getMessage()));
    }
  }

  public void openBook(ServerPlayer p, Source source, Consumer<Reply<Opened>> done) {
    guarded(
        done,
        () -> {
          if (!current(p) || !p.isAlive() || p.isSpectator()) throw new Failure("BOOK_ACCESS_LOST");
          if (sessions.values().stream().filter(s -> s.owner() == p).count() >= 32)
            throw new Failure("BOOK_BUSY");
          if (source instanceof Notebook && !runtime.database.notebooksReady())
            throw new Failure("BOOK_STORAGE_UNAVAILABLE");
          var s = new BookSession(p, source);
          sessions.put(s.token, s);
          s.read(
              (book, error) -> {
                if (!current(p)) return;
                if (error != null) {
                  if (!s.valid(p)) lost(s);
                  else closeBook(p, s.token);
                  done.accept(new Reply<>(null, error));
                  return;
                }
                var sig = book.signature();
                var header =
                    new Header(
                        book.id(),
                        book.title(),
                        sig == null ? "" : sig.name(),
                        book.id() == null ? "draft" : sig == null ? "editable" : "signed");
                done.accept(
                    new Reply<>(
                        new Opened(
                            s.token,
                            header,
                            book.version(),
                            book.count(),
                            Pages.list(book, null, 0, 10)),
                        null));
              });
        });
  }

  public <T> void query(
      ServerPlayer p,
      UUID token,
      long version,
      Function<Book, T> projection,
      Consumer<Reply<T>> done) {
    guarded(
        done,
        () -> {
          var s = session(p, token);
          if (s.version() != version) throw new Failure("BOOK_VERSION_CONFLICT");
          s.read(
              (book, error) -> {
                if (!current(p)) return;
                if (error != null) {
                  if (!s.valid(p)) lost(s);
                  done.accept(new Reply<>(null, error));
                  return;
                }
                guarded(done, () -> done.accept(new Reply<>(projection.apply(book), null)));
              });
        });
  }

  public void listDirectoryPage(
      ServerPlayer p,
      UUID token,
      long version,
      UUID parent,
      int page,
      int size,
      Consumer<Reply<Directory>> done) {
    query(p, token, version, b -> Pages.list(b, parent, page, size), done);
  }

  public void enterPart(
      ServerPlayer p, UUID token, long version, UUID key, Consumer<Reply<Directory>> done) {
    query(
        p,
        token,
        version,
        b -> {
          if (b.parts().stream().noneMatch(part -> part.id().equals(key)))
            throw new Failure("BOOK_NOT_FOUND");
          return Pages.list(b, key, 0, 10);
        },
        done);
  }

  public void enterChapter(
      ServerPlayer p, UUID token, long version, UUID key, Consumer<Reply<Directory>> done) {
    query(
        p,
        token,
        version,
        b -> {
          if (b.parts().stream()
              .flatMap(part -> part.chapters().stream())
              .noneMatch(c -> c.id().equals(key))) throw new Failure("BOOK_NOT_FOUND");
          return Pages.list(b, key, 0, 10);
        },
        done);
  }

  public void readSection(
      ServerPlayer p,
      UUID token,
      long version,
      UUID key,
      int offset,
      int limit,
      Consumer<Reply<Text>> done) {
    query(p, token, version, b -> Pages.text(b, key, offset, limit), done);
  }

  private static Reply<Outcome> result(Result value, String error) {
    return new Reply<>(
        value == null ? null : new Outcome(value.id(), value.version(), value.replay()), error);
  }

  private void mutate(
      ServerPlayer p,
      UUID token,
      long version,
      UUID op,
      Mutation mutation,
      int target,
      Consumer<Reply<Outcome>> done) {
    guarded(
        done,
        () ->
            session(p, token)
                .mutate(
                    op,
                    version,
                    mutation,
                    target,
                    (value, error) -> {
                      if (current(p)) done.accept(result(value, error));
                    }));
  }

  public void manageOutline(
      ServerPlayer p,
      UUID token,
      long version,
      UUID operation,
      Edit edit,
      Consumer<Reply<Outcome>> done) {
    mutate(
        p,
        token,
        version,
        operation,
        new Outline(
            edit.op().name(),
            edit.node(),
            edit.parent(),
            edit.index(),
            edit.title(),
            edit.summary()),
        -1,
        done);
  }

  public void renameBook(
      ServerPlayer p,
      UUID token,
      long version,
      UUID op,
      String title,
      Consumer<Reply<Outcome>> done) {
    mutate(p, token, version, op, new Rename(title), -1, done);
  }

  public void signBook(
      ServerPlayer p,
      UUID token,
      long version,
      UUID op,
      String title,
      Consumer<Reply<Outcome>> done) {
    mutate(p, token, version, op, new Sign(title), -1, done);
  }

  public void writeSection(
      ServerPlayer p,
      UUID token,
      long version,
      UUID op,
      UUID section,
      Mode mode,
      String text,
      String title,
      String summary,
      Consumer<Reply<Outcome>> done) {
    if (text == null || mode == null || text.length() > 10000) {
      done.accept(result(null, "BOOK_CAPACITY_EXCEEDED"));
      return;
    }
    mutate(
        p,
        token,
        version,
        op,
        new Write(section, text, mode == Mode.APPEND, title, summary),
        -1,
        done);
  }

  public void importLegacyBook(
      ServerPlayer p, int slot, UUID operation, Consumer<Reply<Outcome>> done) {
    guarded(
        done,
        () -> {
          if (!current(p) || !p.isAlive() || p.isSpectator()) throw new Failure("BOOK_ACCESS_LOST");
          if (operation == null || slot < 0 || slot >= 36 && slot != 40)
            throw new Failure("BOOK_SOURCE_CHANGED");
          var source = Held.capture(p, slot);
          if (!source.header().state().equals("legacy")) throw new Failure("BOOK_NOT_MANAGED");
          var draft = dev.litmus.tome.adapter.Legacy.extract(source.stack());
          var change =
              new Change(
                  operation,
                  p.getUUID(),
                  p.getGameProfile().getName(),
                  null,
                  0,
                  draft,
                  new Rename(draft.title()));
          runtime.saves.importLegacy(
              p,
              source,
              change,
              (value, error) -> {
                if (current(p)) done.accept(result(value, error));
              });
        });
  }

  public void copyBook(
      ServerPlayer p,
      UUID token,
      long version,
      UUID op,
      int target,
      CopyMode mode,
      Consumer<Reply<Outcome>> done) {
    mutate(p, token, version, op, new Copy(mode == CopyMode.AS_DRAFT), target, done);
  }

  public void receipt(ServerPlayer p, UUID op, Consumer<Reply<Outcome>> done) {
    receipt(p, op, false, done);
  }

  public void notebookReceipt(ServerPlayer p, UUID op, Consumer<Reply<Outcome>> done) {
    receipt(p, op, true, done);
  }

  private void receipt(ServerPlayer p, UUID op, boolean notebook, Consumer<Reply<Outcome>> done) {
    if (op == null) {
      done.accept(result(null, "BOOK_SOURCE_CHANGED"));
      return;
    }
    if (notebook && !runtime.database.notebooksReady()) {
      done.accept(result(null, "BOOK_STORAGE_UNAVAILABLE"));
      return;
    }
    if (!current(p)) {
      done.accept(result(null, "BOOK_ACCESS_LOST"));
      return;
    }
    var actor = p.getUUID();
    runtime.database.submit(
        p.server,
        db -> notebook ? db.notebookReceipt(op, actor) : db.receipt(op, actor),
        (value, error) -> {
          if (current(p))
            done.accept(result(value, error == null && value == null ? "BOOK_NOT_FOUND" : error));
        });
  }

  public void take(ServerPlayer p, UUID token) {
    try {
      session(p, token).take();
      tick();
    } catch (Failure ignored) {
    }
  }
}
