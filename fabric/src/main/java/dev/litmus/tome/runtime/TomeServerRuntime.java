package dev.litmus.tome.runtime;

import dev.litmus.tome.Tome;
import dev.litmus.tome.api.TomeApi.*;
import dev.litmus.tome.server.Commands;
import java.util.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public class TomeServerRuntime {
  public final Map<ServerPlayer, dev.litmus.tome.server.CopyTarget> offers =
      new IdentityHashMap<>();
  public final Database database = new Database();
  public final Saves saves = new Saves(database);
  public final Commands api = new Commands(this);

  public interface Host {
    TomeServerRuntime tomeRuntime();
  }

  public static TomeServerRuntime get(MinecraftServer server) {
    return ((Host) server).tomeRuntime();
  }

  private final Map<ServerPlayer, UUID> requests = new IdentityHashMap<>();
  private final Map<ServerPlayer, Opened> screens = new IdentityHashMap<>();

  public TomeServerRuntime() {
    api.onAccessLost(
        (p, token) -> {
          if (matches(p, token)) {
            screens.remove(p);
            if (p.server.getPlayerList().getPlayer(p.getUUID()) == p
                && ServerPlayNetworking.canSend(p, Tome.LOST)) {
              var buf = PacketByteBufs.create();
              buf.writeUUID(token);
              ServerPlayNetworking.send(p, Tome.LOST, buf);
            }
          }
        });
  }

  public boolean matches(ServerPlayer p, UUID token) {
    var view = screens.get(p);
    return view != null && view.session().equals(token);
  }

  public void open(ServerPlayer p, Source source) {
    var request = UUID.randomUUID();
    requests.put(p, request);
    api.openBook(
        p,
        source,
        reply -> {
          if (!requests.remove(p, request)) {
            if (reply.value() != null) api.closeBook(p, reply.value().session());
            return;
          }
          if (reply.error() != null) {
            p.sendSystemMessage(Component.literal(reply.error()));
            return;
          }
          var opened = reply.value();
          var old = screens.put(p, opened);
          if (old != null) api.closeBook(p, old.session());
          var buf = PacketByteBufs.create();
          buf.writeBoolean(source instanceof Lectern);
          buf.writeUUID(opened.session());
          buf.writeUtf(opened.header().title(), 512);
          buf.writeLong(opened.version());
          ServerPlayNetworking.send(p, Tome.OPEN, buf);
        });
  }

  public void leave(ServerPlayer p, UUID token) {
    if (matches(p, token)) {
      screens.remove(p);
      api.closeBook(p, token);
    }
  }

  public void take(ServerPlayer p, UUID token) {
    if (matches(p, token)) api.take(p, token);
  }

  public void tick() {
    api.tick();
    offers.entrySet().removeIf(e -> !matches(e.getKey(), e.getValue().session()));
    database.tick();
    saves.tick();
    requests.keySet().removeIf(p -> p.server.getPlayerList().getPlayer(p.getUUID()) != p);
  }

  public void close() {
    api.close();
    requests.clear();
    screens.clear();
    offers.clear();
    saves.close();
    database.close();
  }
}
