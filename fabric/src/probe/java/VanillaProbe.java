package dev.litmus.tome;

import static dev.litmus.tome.Probe.require;

import dev.litmus.tome.adapter.BookCarrierAdapter;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;

class VanillaProbe {
  static void test(ServerPlayer p) {
    var inv = p.getInventory();
    var blank = new ItemStack(Items.WRITABLE_BOOK);
    var editable = BookCarrierAdapter.project(blank, UUID.randomUUID(), "Draft", "", false);
    var signed = BookCarrierAdapter.project(blank, UUID.randomUUID(), "Signed", "Player", true);
    var legacy = blank.copy();
    var pages = new net.minecraft.nbt.ListTag();
    pages.add(net.minecraft.nbt.StringTag.valueOf("original"));
    legacy.getOrCreateTag().put("pages", pages);
    for (var stack : List.of(blank, editable, legacy)) {
      inv.setItem(0, stack);
      var before = stack.copy();
      for (boolean sign : new boolean[] {false, true}) {
        p.connection.handleEditBook(
            new ServerboundEditBookPacket(
                0, List.of("bad"), sign ? Optional.of("bad") : Optional.empty()));
        require(ItemStack.matches(before, inv.getItem(0)));
      }
    }
    var grid = new CraftingContainer(p.inventoryMenu, 3, 3);
    var recipe =
        new BookCloningRecipe(
            new net.minecraft.resources.ResourceLocation("probe"), CraftingBookCategory.MISC);
    var vanilla = signed.copy();
    vanilla.removeTagKey("litmus_tome");
    grid.setItem(0, vanilla);
    grid.setItem(8, blank);
    require(recipe.matches(grid, p.level));
    grid.setItem(8, editable);
    require(
        !recipe.matches(grid, p.level)
            && recipe.assemble(grid, p.level.registryAccess()).isEmpty());
    grid.setItem(0, signed);
    grid.setItem(8, blank);
    require(
        !recipe.matches(grid, p.level)
            && recipe.assemble(grid, p.level.registryAccess()).isEmpty());
    require(new ItemStack(Items.WRITTEN_BOOK).getMaxStackSize() == 16);
    inv.setItem(0, blank);
    System.out.println("TOME VANILLA PASS");
  }

  static void gestures(ServerPlayer p) {
    var inv = p.getInventory();
    inv.selected = 0;
    var source = inv.getItem(10);
    var hand = inv.getItem(0);
    for (var type : ClickType.values()) {
      p.connection.handleContainerClick(
          new ServerboundContainerClickPacket(
              0,
              0,
              10,
              0,
              type,
              ItemStack.EMPTY,
              new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>()));
      require(inv.getItem(10) == source && source.getCount() == 1);
    }
    for (var action :
        List.of(
            ServerboundPlayerActionPacket.Action.DROP_ITEM,
            ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
            ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS)) {
      p.connection.handlePlayerAction(
          new ServerboundPlayerActionPacket(action, BlockPos.ZERO, Direction.UP));
      require(inv.getItem(0) == hand && hand.getCount() == 1);
    }
  }
}
