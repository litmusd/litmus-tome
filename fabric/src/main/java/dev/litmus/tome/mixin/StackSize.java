package dev.litmus.tome.mixin;

import dev.litmus.tome.adapter.BookCarrierAdapter;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
abstract class StackSize {
  @Inject(method = "getMaxStackSize", at = @At("HEAD"), cancellable = true)
  private void tomeSingle(CallbackInfoReturnable<Integer> result) {
    var stack = (ItemStack) (Object) this;
    if (BookCarrierAdapter.marked(stack) && BookCarrierAdapter.read(stack) != null)
      result.setReturnValue(1);
  }
}
