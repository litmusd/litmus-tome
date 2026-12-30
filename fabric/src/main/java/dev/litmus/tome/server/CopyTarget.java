package dev.litmus.tome.server;

import dev.litmus.tome.adapter.BookCarrierAdapter;
import java.util.UUID;
import java.util.function.IntPredicate;
import net.minecraft.world.entity.player.Inventory;

public record CopyTarget(UUID session, UUID offer, Held target) {
  public static int first(IntPredicate blank) {
    if (blank.test(40)) return 40;
    for (int i = 0; i < 36; i++) if (blank.test(i)) return i;
    return -1;
  }

  public static int find(Inventory inv) {
    return first(
        i -> {
          var item = inv.getItem(i);
          var h = BookCarrierAdapter.read(item);
          return item.getCount() == 1 && h != null && h.state().equals("blank");
        });
  }
}
