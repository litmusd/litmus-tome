package dev.litmus.tome.mixin;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.BookCloningRecipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BookCloningRecipe.class)
abstract class Clones {
  private boolean tomeMarked(CraftingContainer grid) {
    for (int i = 0; i < grid.getContainerSize(); i++)
      if (dev.litmus.tome.adapter.BookCarrierAdapter.marked(grid.getItem(i))) return true;
    return false;
  }

  @Inject(
      method =
          "matches(Lnet/minecraft/world/inventory/CraftingContainer;Lnet/minecraft/world/level/Level;)Z",
      at = @At("HEAD"),
      cancellable = true)
  private void tomeMatch(CraftingContainer grid, Level level, CallbackInfoReturnable<Boolean> ci) {
    if (tomeMarked(grid)) ci.setReturnValue(false);
  }

  @Inject(
      method =
          "assemble(Lnet/minecraft/world/inventory/CraftingContainer;Lnet/minecraft/core/RegistryAccess;)Lnet/minecraft/world/item/ItemStack;",
      at = @At("HEAD"),
      cancellable = true)
  private void tomeCraft(
      CraftingContainer grid, RegistryAccess access, CallbackInfoReturnable<ItemStack> ci) {
    if (tomeMarked(grid)) ci.setReturnValue(ItemStack.EMPTY);
  }
}
