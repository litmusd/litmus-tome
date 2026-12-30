package dev.litmus.tome.server;

import dev.litmus.tome.adapter.BookCarrierAdapter;
import dev.litmus.tome.adapter.BookCarrierAdapter.Header;
import dev.litmus.tome.core.Book.Failure;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public record Held(Inventory inventory, int slot, long generation, ItemStack stack, Header header) {
  public static Held capture(ServerPlayer p, int slot) {
    var inv = p.getInventory();
    if (slot < 0 || slot >= inv.getContainerSize()) throw new Failure("BOOK_SOURCE_CHANGED");
    var stack = inv.getItem(slot);
    var header = BookCarrierAdapter.read(stack);
    if (header == null || stack.getCount() != 1) throw new Failure("BOOK_NOT_MANAGED");
    return new Held(inv, slot, generation(inv, slot), stack, header);
  }

  private static long generation(Inventory inv, int slot) {
    var list = slot < 36 ? inv.items : slot < 40 ? inv.armor : inv.offhand;
    return ((TrackedSlots<?>) list).generation(slot < 36 ? slot : slot < 40 ? slot - 36 : 0);
  }

  public boolean valid(ServerPlayer p) {
    return p.getInventory() == inventory
        && generation(inventory, slot) == generation
        && inventory.getItem(slot) == stack
        && stack.getCount() == 1
        && header.equals(BookCarrierAdapter.read(stack));
  }
}
