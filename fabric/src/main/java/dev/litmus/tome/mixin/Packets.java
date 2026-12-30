package dev.litmus.tome.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class Packets {
  @Inject(method = "handleEditBook", at = @At("HEAD"), cancellable = true)
  private void tomeBlock(CallbackInfo ci) {
    ci.cancel();
  }
}
