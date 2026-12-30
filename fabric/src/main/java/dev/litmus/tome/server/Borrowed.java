package dev.litmus.tome.server;

import static dev.litmus.tome.api.TomeApi.*;

import dev.litmus.tome.Tome;
import dev.litmus.tome.adapter.BookCarrierAdapter;
import dev.litmus.tome.core.Book.Failure;
import java.util.*;
import java.util.function.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.*;

record Borrowed(UUID id, BooleanSupplier valid, LecternBlockEntity desk) {
  static Borrowed bind(ServerPlayer player, Source source) {
    if (source instanceof ContainerSlot request) {
      var menu = player.containerMenu;
      int index = request.slot();
      if (menu == player.inventoryMenu
          || menu instanceof LecternMenu
          || menu.containerId != request.menuId()
          || index < 0
          || index >= menu.slots.size()
          || !menu.stillValid(player)) throw new Failure("BOOK_ACCESS_LOST");
      var slot = menu.getSlot(index);
      if (slot.container == player.getInventory()
          || slot.container instanceof ChiseledBookShelfBlockEntity
          || !slot.isActive()
          || !slot.mayPickup(player)) throw new Failure("BOOK_ACCESS_LOST");
      var stack = slot.getItem();
      return checked(
          stack,
          () ->
              player.containerMenu == menu
                  && menu.stillValid(player)
                  && index < menu.slots.size()
                  && menu.getSlot(index) == slot
                  && slot.isActive()
                  && slot.mayPickup(player)
                  && slot.getItem() == stack,
          null);
    }
    if (source instanceof Lectern request) {
      var pos = request.position();
      if (pos.closerToCenterThan(player.position(), 5)
          && player.level.isLoaded(pos)
          && player.level.getBlockEntity(pos) instanceof LecternBlockEntity desk
          && Tome.near(player, desk)) {
        var stack = desk.getBook();
        return checked(
            stack,
            () ->
                Tome.near(player, desk)
                    && player.level.isLoaded(pos)
                    && player.level.getBlockEntity(pos) == desk
                    && desk.getBook() == stack,
            desk);
      }
    }
    throw new Failure("BOOK_ACCESS_LOST");
  }

  private static Borrowed checked(
      ItemStack stack, BooleanSupplier access, LecternBlockEntity desk) {
    var header = BookCarrierAdapter.read(stack);
    if (header == null || header.id() == null || stack.getCount() != 1)
      throw new Failure("BOOK_NOT_MANAGED");
    return new Borrowed(
        header.id(),
        () ->
            access.getAsBoolean()
                && stack.getCount() == 1
                && header.equals(BookCarrierAdapter.read(stack)),
        desk);
  }
}
