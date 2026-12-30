package dev.litmus.tome.net;

import static dev.litmus.tome.api.TomeApi.*;

import dev.litmus.tome.runtime.TomeServerRuntime;
import dev.litmus.tome.server.*;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class EditorPackets {
  public static void register() {
    ServerPlayNetworking.registerGlobalReceiver(
        Wire.CHANNEL,
        (server, p, handler, data, sender) -> {
          var request = Wire.request(data);
          server.execute(() -> handle(p, request));
        });
  }

  private static <T> Consumer<Reply<T>> reply(ServerPlayer p, Wire.Request r) {
    return response -> {
      if (p.server.getPlayerList().getPlayer(p.getUUID()) == p)
        ServerPlayNetworking.send(
            p, Wire.CHANNEL, Wire.answer(r, response.value(), response.error()).encode());
    };
  }

  private static void handle(ServerPlayer p, Wire.Request r) {
    if (p.server.getPlayerList().getPlayer(p.getUUID()) != p) return;
    var runtime = TomeServerRuntime.get(p.server);
    var api = runtime.api;
    var token = r.token();
    long v = r.version();
    var op = r.operation();
    if (!runtime.matches(p, token)) {
      reply(p, r).accept(new Reply<>(null, "BOOK_ACCESS_LOST"));
      return;
    }
    switch (r.action()) {
      case INFO ->
          api.query(
              p,
              token,
              v,
              b ->
                  new Wire.Info(
                      b.id(),
                      b.title(),
                      b.id() == null ? "draft" : b.signature() == null ? "editable" : "signed",
                      b.count()),
              reply(p, r));
      case LIST -> api.listDirectoryPage(p, token, v, r.node(), r.index(), 10, reply(p, r));
      case READ -> api.readSection(p, token, v, r.node(), r.index(), 1024, reply(p, r));
      case WRITE ->
          api.writeSection(
              p, token, v, op, r.node(), Mode.REPLACE, r.value(), null, null, reply(p, r));
      case RENAME -> api.renameBook(p, token, v, op, r.title(), reply(p, r));
      case OUTLINE -> {
        NodeOp kind;
        try {
          kind = NodeOp.valueOf(r.value());
        } catch (IllegalArgumentException invalid) {
          reply(p, r).accept(new Reply<>(null, "BOOK_NOT_FOUND"));
          return;
        }
        api.manageOutline(
            p,
            token,
            v,
            op,
            new Edit(kind, r.node(), r.parent(), r.index(), r.title(), r.summary()),
            reply(p, r));
      }
      case SIGN -> api.signBook(p, token, v, op, r.title(), reply(p, r));
      case OFFER -> {
        runtime.offers.remove(p);
        int index = CopyTarget.find(p.getInventory());
        if (index < 0 || index != r.index())
          reply(p, r).accept(new Reply<>(null, "BOOK_INVALID_BLANK"));
        else {
          runtime.offers.put(p, new CopyTarget(token, op, Held.capture(p, index)));
          reply(p, r).accept(new Reply<>(new Outcome(op, v, false), null));
        }
      }
      case COPY -> {
        var offer = runtime.offers.remove(p);
        if (offer == null
            || !offer.session().equals(token)
            || !offer.offer().equals(r.node())
            || !offer.target().valid(p)) {
          reply(p, r).accept(new Reply<>(null, "BOOK_INVALID_BLANK"));
          return;
        }
        api.copyBook(
            p,
            token,
            v,
            op,
            offer.target().slot(),
            r.index() == 1 ? CopyMode.AS_DRAFT : CopyMode.PRESERVE,
            reply(p, r));
      }
    }
  }
}
