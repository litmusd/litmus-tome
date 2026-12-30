package dev.litmus.tome.runtime;

import dev.litmus.tome.Tome;
import dev.litmus.tome.adapter.BookCarrierAdapter;
import java.util.*;
import java.util.concurrent.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.LecternBlockEntity;

public class TomeServerRuntime {
  public final Database database = new Database();
  public final Saves saves = new Saves(database);

  public interface Host {
    TomeServerRuntime tomeRuntime();
  }

  public static TomeServerRuntime get(MinecraftServer server) {
    return ((Host) server).tomeRuntime();
  }

  private final Map<ServerPlayer, dev.litmus.tome.server.BookSession> hands =
      new IdentityHashMap<>();

  public void open(ServerPlayer p, int slot) {
    try {
      var session = new dev.litmus.tome.server.BookSession(p, slot);
      var previous = hands.put(p, session);
      if (previous != null) previous.close();
      session.read(
          (book, error) -> {
            if (hands.get(p) != session || !session.valid(p)) return;
            var buf = PacketByteBufs.create();
            buf.writeBoolean(false);
            buf.writeUUID(session.token);
            buf.writeUtf(error == null ? book.title() : error, 512);
            ServerPlayNetworking.send(p, Tome.OPEN, buf);
          });
    } catch (dev.litmus.tome.core.Book.Failure failure) {
      p.sendSystemMessage(net.minecraft.network.chat.Component.literal(failure.getMessage()));
    }
  }

  private record Viewer(LecternBlockEntity desk, ItemStack stack, UUID token) {}

  private final Map<ServerPlayer, Viewer> readers = new IdentityHashMap<>();

  public UUID view(ServerPlayer p, LecternBlockEntity desk) {
    var token = UUID.randomUUID();
    readers.put(p, new Viewer(desk, desk.getBook(), token));
    return token;
  }

  private boolean valid(ServerPlayer p, Viewer v) {
    return p.level == v.desk.getLevel()
        && Tome.near(p, v.desk)
        && v.desk.getBook() == v.stack
        && !v.stack.isEmpty()
        && p.server.getPlayerList().getPlayer(p.getUUID()) == p;
  }

  public void take(ServerPlayer p, UUID token) {
    var v = readers.get(p);
    if (v == null || !token.equals(v.token) || !valid(p, v)) return;
    var menu = v.desk.createMenu(0, p.getInventory(), p);
    if (menu != null && menu.stillValid(p)) menu.clickMenuButton(p, 3);
    tick();
  }

  private final Map<UUID, List<String>> memory = new ConcurrentHashMap<>();
  private final ThreadPoolExecutor worker =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.SECONDS,
          new ArrayBlockingQueue<>(16),
          new ThreadPoolExecutor.AbortPolicy());

  public void seed(UUID id, List<String> pages) {
    memory.put(id, List.copyOf(pages));
  }

  public void leave(ServerPlayer p, UUID token) {
    var session = hands.get(p);
    if (session != null && session.token.equals(token)) hands.remove(p).close();
    var v = readers.get(p);
    if (v != null && v.token.equals(token)) readers.remove(p);
  }

  public void page(ServerPlayer p, UUID token, int index) {
    var v = readers.get(p);
    if (v == null || !token.equals(v.token) || !valid(p, v) || index < 0) return;
    var id = BookCarrierAdapter.read(v.stack).id();
    if (id == null) return;
    var server = p.server;
    try {
      worker.execute(
          () -> {
            var pages = memory.getOrDefault(id, List.of("Book unavailable"));
            if (index >= pages.size()) return;
            server.execute(
                () -> {
                  if (readers.get(p) != v || !valid(p, v)) return;
                  var buf = PacketByteBufs.create();
                  buf.writeUUID(token);
                  buf.writeVarInt(index);
                  buf.writeUtf(pages.get(index), 2048);
                  ServerPlayNetworking.send(p, Tome.PAGE, buf);
                });
          });
    } catch (RejectedExecutionException busy) {
      p.sendSystemMessage(net.minecraft.network.chat.Component.literal("BOOK_BUSY"));
    }
  }

  public void tick() {
    saves.tick();
    hands
        .entrySet()
        .removeIf(
            e -> {
              if (e.getValue().valid(e.getKey())) return false;
              e.getValue().close();
              return true;
            });
    readers
        .entrySet()
        .removeIf(
            e -> {
              var p = e.getKey();
              var v = e.getValue();
              if (valid(p, v)) return false;
              if (p.connection != null && ServerPlayNetworking.canSend(p, Tome.LOST)) {
                var buf = PacketByteBufs.create();
                buf.writeUUID(v.token);
                ServerPlayNetworking.send(p, Tome.LOST, buf);
              }
              return true;
            });
  }

  public void close() {
    saves.close();
    hands.values().forEach(s -> s.close());
    hands.clear();
    database.close();
    readers.clear();
    worker.shutdownNow();
    memory.clear();
  }
}
