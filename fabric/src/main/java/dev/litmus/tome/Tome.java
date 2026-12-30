package dev.litmus.tome;

import dev.litmus.tome.adapter.BookCarrierAdapter;
import dev.litmus.tome.runtime.TomeServerRuntime;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.level.block.entity.LecternBlockEntity;

public class Tome implements ModInitializer {
  public static final ResourceLocation LOGIN = new ResourceLocation("litmus_tome", "login"),
      OPEN = new ResourceLocation("litmus_tome", "open"),
      CLOSE = new ResourceLocation("litmus_tome", "close"),
      LOST = new ResourceLocation("litmus_tome", "lost"),
      PAGE = new ResourceLocation("litmus_tome", "page"),
      TAKE = new ResourceLocation("litmus_tome", "take");
  public static final int VERSION = 1;

  public void onInitialize() {
    dev.litmus.tome.net.EditorPackets.register();
    ServerLifecycleEvents.SERVER_STARTING.register(s -> TomeServerRuntime.get(s).database.start(s));
    ServerTickEvents.END_SERVER_TICK.register(s -> TomeServerRuntime.get(s).tick());
    ServerLifecycleEvents.SERVER_STOPPING.register(s -> TomeServerRuntime.get(s).close());
    ServerLoginConnectionEvents.QUERY_START.register(
        (handler, server, sender, sync) ->
            sender.sendPacket(LOGIN, PacketByteBufs.create().writeVarInt(VERSION)));
    ServerLoginNetworking.registerGlobalReceiver(
        LOGIN,
        (server, handler, ok, data, sync, sender) -> {
          if (!ok || data.readableBytes() != 4 || data.readInt() != VERSION)
            handler.disconnect(Component.literal("Compatible Litmus Tome required"));
        });
    UseItemCallback.EVENT.register(
        (player, level, hand) -> {
          var item = player.getItemInHand(hand);
          var header = BookCarrierAdapter.read(item);
          if (header == null
              || (header.state().equals("legacy")
                  && item.is(net.minecraft.world.item.Items.WRITTEN_BOOK)))
            return InteractionResultHolder.pass(item);
          if (player instanceof ServerPlayer p && ServerPlayNetworking.canSend(p, OPEN)) {
            TomeServerRuntime.get(p.server)
                .open(
                    p,
                    new dev.litmus.tome.api.TomeApi.Personal(
                        hand == InteractionHand.MAIN_HAND ? p.getInventory().selected : 40));
          }
          return InteractionResultHolder.success(item);
        });
    UseBlockCallback.EVENT.register(
        (player, level, hand, hit) -> {
          var pos = hit.getBlockPos();
          if (!(level.getBlockEntity(pos) instanceof LecternBlockEntity desk)
              || !BookCarrierAdapter.marked(desk.getBook())) return InteractionResult.PASS;
          if (player instanceof ServerPlayer p
              && ServerPlayNetworking.canSend(p, OPEN)
              && near(p, desk)) {
            TomeServerRuntime.get(p.server).open(p, new dev.litmus.tome.api.TomeApi.Lectern(pos));
          }
          return InteractionResult.SUCCESS;
        });
    ServerPlayNetworking.registerGlobalReceiver(
        CLOSE,
        (s, p, h, d, w) -> {
          var id = d.readUUID();
          s.execute(() -> TomeServerRuntime.get(s).leave(p, id));
        });
    ServerPlayNetworking.registerGlobalReceiver(
        PAGE,
        (s, p, h, d, w) -> {
          var id = d.readUUID();
          int page = d.readVarInt();
          s.execute(() -> TomeServerRuntime.get(s).page(p, id, page));
        });
    ServerPlayNetworking.registerGlobalReceiver(
        TAKE,
        (server, p, handler, data, sender) -> {
          var token = data.readUUID();
          server.execute(() -> TomeServerRuntime.get(server).take(p, token));
        });
  }

  public static boolean near(ServerPlayer p, LecternBlockEntity desk) {
    return !p.isSpectator()
        && p.isAlive()
        && desk.getBlockPos().closerToCenterThan(p.position(), 5)
        && !desk.isRemoved();
  }
}
