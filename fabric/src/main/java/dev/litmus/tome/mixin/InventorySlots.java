package dev.litmus.tome.mixin;

import dev.litmus.tome.server.TrackedSlots;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(Inventory.class)
abstract class InventorySlots {
  @Redirect(
      method = "<init>",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/core/NonNullList;withSize(ILjava/lang/Object;)Lnet/minecraft/core/NonNullList;"))
  private NonNullList<Object> tomeTrack(int n, Object empty) {
    return new TrackedSlots<>(n, empty);
  }
}
