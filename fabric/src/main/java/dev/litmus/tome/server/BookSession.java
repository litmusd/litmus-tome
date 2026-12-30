package dev.litmus.tome.server;

import dev.litmus.tome.core.*;
import dev.litmus.tome.core.Book.Failure;
import dev.litmus.tome.core.BookService.*;
import dev.litmus.tome.runtime.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.server.level.ServerPlayer;

public final class BookSession {
  public final UUID token = UUID.randomUUID();
  private final ServerPlayer player;
  private final net.minecraft.world.level.Level level;
  private final TomeServerRuntime runtime;
  private final UUID notebookOwner;
  private Held held;
  private Borrowed borrowed;

  public ServerPlayer owner() {
    return player;
  }

  public long version() {
    return version;
  }

  public void take() {
    if (!valid(player) || borrowed == null || borrowed.desk() == null) return;
    var menu = borrowed.desk().createMenu(0, player.getInventory(), player);
    if (menu != null && menu.stillValid(player)) menu.clickMenuButton(player, 3);
  }

  private Book draft;
  private UUID id;
  private long version;
  private boolean closed;
  private UUID unresolved;

  private void reconcile(UUID op, Result receipt) {
    if (op.equals(unresolved)
        && receipt != null
        && receipt.id().equals(id)
        && receipt.version() == version + 1
        && valid(player)) {
      version = receipt.version();
      unresolved = null;
    }
  }

  public BookSession(ServerPlayer p, int slot) {
    this(p, new dev.litmus.tome.api.TomeApi.Personal(slot));
  }

  public BookSession(ServerPlayer p, dev.litmus.tome.api.TomeApi.Source source) {
    player = p;
    level = p.level;
    runtime = TomeServerRuntime.get(p.server);
    notebookOwner = source instanceof dev.litmus.tome.api.TomeApi.Notebook ? p.getUUID() : null;
    if (notebookOwner != null) {
      if (!runtime.database.notebooksReady()) throw new Failure("BOOK_STORAGE_UNAVAILABLE");
      return;
    }
    if (!(source instanceof dev.litmus.tome.api.TomeApi.Personal personal)) {
      borrowed = Borrowed.bind(p, source);
      id = borrowed.id();
      return;
    }
    held = Held.capture(p, personal.slot());
    id = held.header().id();
    if (id == null) {
      if (!held.header().state().equals("blank")) throw new Failure("BOOK_NOT_MANAGED");
      draft = Book.draft();
    }
  }

  public void close() {
    closed = true;
  }

  public boolean valid(ServerPlayer p) {
    return !closed
        && p == player
        && p.isAlive()
        && !p.isSpectator()
        && p.level == level
        && p.server.getPlayerList().getPlayer(p.getUUID()) == p
        && (notebookOwner != null
            ? notebookOwner.equals(p.getUUID())
            : held == null ? borrowed.valid().getAsBoolean() : held.valid(p));
  }

  public void read(BiConsumer<Book, String> done) {
    if (!valid(player)) throw new Failure("BOOK_ACCESS_LOST");
    if (draft != null) {
      done.accept(draft, null);
      return;
    }
    var bookId = id;
    long expected = version;
    runtime.database.submit(
        player.server,
        store ->
            notebookOwner == null
                ? store.read(bookId, expected)
                : bookId == null
                    ? store.notebook(notebookOwner)
                    : store.readNotebook(notebookOwner, bookId, expected),
        (book, error) -> {
          if (!valid(player)) {
            done.accept(null, "BOOK_ACCESS_LOST");
            return;
          }
          if (error != null) {
            done.accept(null, error);
            return;
          }
          if (version != expected) {
            done.accept(null, "BOOK_VERSION_CONFLICT");
            return;
          }
          if (version == 0) {
            if (held != null && runtime.saves.busy(player)) {
              done.accept(null, "BOOK_BUSY");
              return;
            } else if (held != null) {
              Saves.repair(held, book);
              held = Held.capture(player, held.slot());
            }
            id = book.id();
            version = book.version();
          }
          done.accept(book, null);
        });
  }

  public void mutate(
      UUID op, long expected, Mutation action, int target, BiConsumer<Result, String> done) {
    if (!valid(player)) throw new Failure("BOOK_ACCESS_LOST");
    if (held == null && (notebookOwner == null || action instanceof Sign || action instanceof Copy))
      throw new Failure("BOOK_READONLY");
    if (op == null) throw new Failure("BOOK_SOURCE_CHANGED");
    String rejected = "BOOK_VERSION_CONFLICT";
    if (version == expected && (id == null || version != 0)) {
      try {
        commit(op, action, target, done);
        return;
      } catch (Failure failure) {
        if (!"BOOK_INVALID_BLANK".equals(failure.getMessage())) throw failure;
        rejected = failure.getMessage();
      }
    }
    String reason = rejected;
    var actor = player.getUUID();
    runtime.database.submit(
        player.server,
        db -> notebookOwner == null ? db.receipt(op, actor) : db.notebookReceipt(op, actor),
        (receipt, error) -> {
          if (!valid(player)) {
            done.accept(null, "BOOK_ACCESS_LOST");
            return;
          }
          reconcile(op, receipt);
          done.accept(receipt, error != null ? error : receipt == null ? reason : null);
        });
  }

  private void commit(UUID op, Mutation action, int target, BiConsumer<Result, String> done) {
    var change =
        new Change(
            op, player.getUUID(), player.getGameProfile().getName(), id, version, draft, action);
    if (notebookOwner != null) {
      runtime.database.submit(
          player.server,
          db -> db.saveNotebook(change),
          (result, error) -> {
            if (!valid(player)) {
              // A closed editor cannot undo a committed write. Return only its receipt.
              done.accept(
                  result == null
                      ? null
                      : new Result(result.id(), result.version(), result.replay(), null),
                  error);
              return;
            }
            if ("OUTCOME_UNKNOWN".equals(error)) unresolved = op;
            if (result != null) {
              if (result.replay()) reconcile(op, result);
              else version = result.version();
            }
            done.accept(result, error);
          });
      return;
    }
    runtime.saves.save(
        player,
        held,
        target,
        change,
        (result, error) -> {
          if ("OUTCOME_UNKNOWN".equals(error)) unresolved = op;
          else if (result != null && result.replay()) reconcile(op, result);
          if (error == null && !result.replay() && !closed && !(action instanceof Copy)) {
            held = Held.capture(player, held.slot());
            id = result.id();
            version = result.version();
            draft = null;
          }
          done.accept(result, error);
        });
  }
}
