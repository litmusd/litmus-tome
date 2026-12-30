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

  private record ImportOffer(
      UUID token,
      dev.litmus.tome.server.Held source,
      net.minecraft.world.item.ItemStack original,
      net.minecraft.world.level.Level level,
      int expires) {}

  private final Map<ServerPlayer, ImportOffer> imports = new IdentityHashMap<>();

  public void offerImport(ServerPlayer p, int slot) {
    if (!p.isAlive() || p.isSpectator() || p.getInventory().getItem(slot).getCount() != 1) {
      p.sendSystemMessage(Component.literal("Hold one legacy book to import"));
      return;
    }
    var token = UUID.randomUUID();
    var held = dev.litmus.tome.server.Held.capture(p, slot);
    imports.put(p, new ImportOffer(token, held, held.stack().copy(), p.level, p.tickCount + 1200));
    var buf = PacketByteBufs.create();
    buf.writeUUID(token);
    ServerPlayNetworking.send(p, Tome.IMPORT, buf);
  }

  private boolean valid(ServerPlayer p, ImportOffer offer) {
    return p.server.getPlayerList().getPlayer(p.getUUID()) == p
        && p.isAlive()
        && !p.isSpectator()
        && p.level == offer.level
        && p.tickCount < offer.expires
        && offer.source.valid(p);
  }

  public void confirmImport(ServerPlayer p, UUID token) {
    var offer = imports.get(p);
    if (offer == null
        || !offer.token.equals(token)
        || !valid(p, offer)
        || !net.minecraft.world.item.ItemStack.matches(offer.original, offer.source.stack())) {
      p.sendSystemMessage(Component.literal("BOOK_SOURCE_CHANGED"));
      return;
    }
    imports.remove(p);
    int slot = offer.source.slot();
    api.importLegacyBook(
        p,
        slot,
        token,
        r -> {
          if (r.error() != null) p.sendSystemMessage(Component.literal(r.error()));
          else open(p, new Personal(slot));
        });
  }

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
    if (source instanceof Notebook && (requests.containsKey(p) || screens.containsKey(p))) return;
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
          buf.writeBoolean(source instanceof Notebook);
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
    imports.entrySet().removeIf(e -> !valid(e.getKey(), e.getValue()));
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
    imports.clear();
    saves.close();
    database.close();
  }
}
