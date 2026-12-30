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
  private Held held;
  private Book draft;
  private UUID id;
  private long version;
  private boolean closed;

  public BookSession(ServerPlayer p, int slot) {
    player = p;
    level = p.level;
    runtime = TomeServerRuntime.get(p.server);
    held = Held.capture(p, slot);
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
        && held.valid(p);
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
        store -> store.read(bookId, expected),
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
            if (runtime.saves.busy(player)) {
              done.accept(null, "BOOK_BUSY");
              return;
            } else {
              Saves.repair(held, book);
              held = Held.capture(player, held.slot());
            }
            version = book.version();
          }
          done.accept(book, null);
        });
  }

  public void mutate(
      UUID op, long expected, Mutation action, int target, BiConsumer<Result, String> done) {
    if (!valid(player)) throw new Failure("BOOK_ACCESS_LOST");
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
        db -> db.receipt(op, actor),
        (receipt, error) -> {
          if (!valid(player)) {
            done.accept(null, "BOOK_ACCESS_LOST");
            return;
          }
          done.accept(receipt, error != null ? error : receipt == null ? reason : null);
        });
  }

  private void commit(UUID op, Mutation action, int target, BiConsumer<Result, String> done) {
    var change =
        new Change(
            op, player.getUUID(), player.getGameProfile().getName(), id, version, draft, action);
    runtime.saves.save(
        player,
        held,
        target,
        change,
        (result, error) -> {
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
