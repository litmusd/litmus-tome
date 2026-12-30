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

  public void page(ServerPlayer p, UUID token, int index) {
    if (!matches(p, token) || index < 0 || index > 500) return;
    api.query(
        p,
        token,
        screens.get(p).version(),
        book -> {
          StringBuilder body = new StringBuilder();
          for (var part : book.parts())
            for (var chapter : part.chapters())
              for (var section : chapter.sections()) body.append(section.text()).append('\n');
          int begin = 128 * index;
          if (begin >= body.codePointCount(0, body.length())) return "";
          int from = body.offsetByCodePoints(0, begin);
          return body.substring(
              from,
              body.offsetByCodePoints(
                  from, Math.min(128, body.codePointCount(from, body.length()))));
        },
        reply -> {
          if (!matches(p, token)) return;
          String value = reply.error() == null ? reply.value() : reply.error();
          if (value.isEmpty() && index > 0) return;
          var buf = PacketByteBufs.create();
          buf.writeUUID(token);
          buf.writeVarInt(index);
          buf.writeUtf(value, 2048);
          ServerPlayNetworking.send(p, Tome.PAGE, buf);
        });
  }

  public void tick() {
    api.tick();
    database.tick();
    saves.tick();
    requests.keySet().removeIf(p -> p.server.getPlayerList().getPlayer(p.getUUID()) != p);
  }

  public void close() {
    api.close();
    requests.clear();
    screens.clear();
    saves.close();
    database.close();
  }
}
