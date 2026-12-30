package dev.litmus.tome.mixin;

import net.minecraft.world.level.block.entity.LecternBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LecternBlockEntity.class)
abstract class Signal {
  @Inject(method = "getRedstoneSignal", at = @At("HEAD"), cancellable = true)
  private void tomeSignal(CallbackInfoReturnable<Integer> ci) {
    if (dev.litmus.tome.adapter.BookCarrierAdapter.marked(
        ((LecternBlockEntity) (Object) this).getBook())) ci.setReturnValue(1);
  }
}
