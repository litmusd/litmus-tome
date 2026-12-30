package dev.litmus.tome.runtime;

import dev.litmus.tome.adapter.BookCarrierAdapter;
import dev.litmus.tome.core.*;
import dev.litmus.tome.core.Book.Failure;
import dev.litmus.tome.core.BookService.*;
import dev.litmus.tome.server.Held;
import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerPlayer;

public final class Saves {
  private final Database database;
  private final Set<ServerPlayer> uncertain = Collections.newSetFromMap(new IdentityHashMap<>());
  private int ticks;

  public void tick() {
    if (++ticks % 20 != 0) return;
    for (var p : List.copyOf(uncertain)) {
      uncertain.remove(p);
      var change = pending.get(p);
      database.submit(
          p.server,
          db -> db.receipt(change.operation(), change.actor()),
          (value, error) -> {
            if (pending.get(p) != change) return;
            if (error != null) uncertain.add(p);
            else pending.remove(p);
          });
    }
  }

  private final Map<ServerPlayer, Change> pending = new IdentityHashMap<>();

  Saves(Database database) {
    this.database = database;
  }

  public boolean busy(ServerPlayer p) {
    return pending.containsKey(p);
  }

  void close() {
    pending.clear();
    uncertain.clear();
  }

  public static void repair(Held held, Book book) {
    var sig = book.signature();
    var projection =
        BookCarrierAdapter.project(
            held.stack(), book.id(), book.title(), sig == null ? "" : sig.name(), sig != null);
    if (!net.minecraft.world.item.ItemStack.matches(projection, held.stack())) {
      held.inventory().setItem(held.slot(), projection);
      held.inventory().setChanged();
    }
  }

  public void save(
      ServerPlayer p, Held source, int targetSlot, Change change, BiConsumer<Result, String> done) {
    submit(p, source, targetSlot, change, done, false);
  }

  public void importLegacy(
      ServerPlayer p, Held source, Change change, BiConsumer<Result, String> done) {
    submit(p, source, -1, change, done, true);
  }

  private void submit(
      ServerPlayer p,
      Held source,
      int targetSlot,
      Change change,
      BiConsumer<Result, String> done,
      boolean legacy) {
    var original = legacy ? source.stack().copy() : null;
    if (!source.valid(p) || !Objects.equals(source.header().id(), change.source()))
      throw new Failure("BOOK_SOURCE_CHANGED");
    boolean copy = change.action() instanceof Copy;
    Held target = source;
    if (copy) {
      if (source.slot() == targetSlot || change.source() == null)
        throw new Failure("BOOK_INVALID_BLANK");
      try {
        target = Held.capture(p, targetSlot);
      } catch (Failure bad) {
        throw new Failure("BOOK_INVALID_BLANK");
      }
    }
    if ((copy || change.source() == null)
        && !target.header().state().equals(legacy ? "legacy" : "blank"))
      throw new Failure("BOOK_INVALID_BLANK");
    if (pending.putIfAbsent(p, change) != null) throw new Failure("BOOK_BUSY");
    var destination = target;
    var level = p.level;
    database.submit(
        p.server,
        db -> db.save(change),
        (result, error) -> {
          if (pending.get(p) != change) return;
          if ("OUTCOME_UNKNOWN".equals(error)) uncertain.add(p);
          else pending.remove(p);
          if (p.server.getPlayerList().getPlayer(p.getUUID()) != p) return;
          if (error != null) {
            done.accept(null, error);
            return;
          }
          if (result.replay()) {
            done.accept(result, null);
            return;
          }
          boolean replace =
              copy
                  || change.source() == null
                  || change.action() instanceof Sign
                  || change.action() instanceof Rename;
          if (!p.isAlive()
              || p.level != level
              || !source.valid(p)
              || !destination.valid(p)
              || legacy
                  && (p.isSpectator()
                      || !net.minecraft.world.item.ItemStack.matches(original, source.stack()))) {
            done.accept(result, replace ? "PARTIAL_EFFECT" : "BOOK_ACCESS_LOST");
            return;
          }
          if (replace) repair(destination, result.book());
          done.accept(result, null);
        });
  }
}
