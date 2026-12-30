package dev.litmus.tome.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class Packets {
  @org.spongepowered.asm.mixin.Shadow public net.minecraft.server.level.ServerPlayer player;

  @Inject(
      method = {
        "handleContainerClick",
        "handleSetCreativeModeSlot",
        "handlePlaceRecipe",
        "handlePickItem",
        "handleUseItemOn",
        "handleInteract",
        "handleContainerButtonClick"
      },
      at = @At("HEAD"),
      cancellable = true)
  private void tomeProtect(CallbackInfo ci) {
    if (player.server.isSameThread()
        && dev.litmus.tome.runtime.TomeServerRuntime.get(player.server).saves.busy(player)) {
      player.containerMenu.sendAllDataToRemote();
      ci.cancel();
    }
  }

  @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
  private void tomeSwap(
      net.minecraft.network.protocol.game.ServerboundPlayerActionPacket packet, CallbackInfo ci) {
    switch (packet.getAction()) {
      case DROP_ITEM, DROP_ALL_ITEMS, SWAP_ITEM_WITH_OFFHAND -> tomeProtect(ci);
      default -> {}
    }
  }

  @Inject(method = "handleEditBook", at = @At("HEAD"), cancellable = true)
  private void tomeBlock(CallbackInfo ci) {
    ci.cancel();
  }
}
