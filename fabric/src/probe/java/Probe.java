package dev.litmus.tome;

import dev.litmus.tome.core.BookService.*;
import dev.litmus.tome.runtime.*;
import dev.litmus.tome.server.*;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;

public class Probe implements ModInitializer {
  private boolean started;

  public void onInitialize() {
    ServerTickEvents.END_SERVER_TICK.register(
        server -> {
          var p = server.getPlayerList().getPlayerByName("TomeBot");
          if (started
              || p == null
              || !p.getClass().getSimpleName().equals("EntityPlayerMPFake")
              || !TomeServerRuntime.get(server).database.ready()) return;
          started = true;
          test(p);
        });
  }

  static void require(boolean ok) {
    if (!ok) throw new AssertionError("Tome probe failure");
  }

  static void test(ServerPlayer p) {
    var inv = p.getInventory();
    for (int i = 0; i < 36; i++) inv.setItem(i, new ItemStack(Items.WRITABLE_BOOK));
    VanillaProbe.test(p);
    var orphan = new BookSession(p, 10);
    var original = inv.getItem(10);
    orphan.mutate(
        UUID.randomUUID(),
        0,
        new Rename("orphan"),
        -1,
        (r, e) -> {
          require("PARTIAL_EFFECT".equals(e) && inv.getItem(10) == original);
          var s = new BookSession(p, 10);
          s.read(
              (draft, err) -> {
                var key = draft.parts().get(0).chapters().get(0).sections().get(0).id();
                s.mutate(
                    UUID.randomUUID(),
                    0,
                    new Write(key, "A", false, null, null),
                    -1,
                    (a, x) -> {
                      require(x == null && Held.capture(p, 10).header().id().equals(a.id()));
                      s.mutate(
                          UUID.randomUUID(),
                          1,
                          new Write(key, "B", true, null, null),
                          -1,
                          (b, y) -> {
                            require(y == null && b.book().section(key).text().equals("AB"));
                            s.mutate(
                                UUID.randomUUID(),
                                2,
                                new Copy(),
                                11,
                                (c, z) -> {
                                  require(
                                      z == null
                                          && Held.capture(p, 11).header().id().equals(c.id()));
                                  s.mutate(
                                      UUID.randomUUID(),
                                      2,
                                      new Sign("Signed"),
                                      -1,
                                      (d, w) -> {
                                        require(
                                            w == null && inv.getItem(10).is(Items.WRITTEN_BOOK));
                                        fault(p, 0);
                                      });
                                });
                          });
                    });
              });
        });
    VanillaProbe.gestures(p);
    inv.setItem(10, new ItemStack(Items.WRITABLE_BOOK));
    inv.setItem(10, original);
  }

  static void fault(ServerPlayer p, int n) {
    var s = new BookSession(p, 11);
    s.read(
        (book, error) -> {
          require(error == null);
          if (n == 4) {
            require(p.getInventory().getItem(11).is(Items.WRITTEN_BOOK));
            System.out.println("TOME DELIVERY PASS");
            AccessProbe.run(p);
            return;
          }
          var section = book.parts().get(0).chapters().get(0).sections().get(0);
          if (n == 1) require(section.text().equals("ABC"));
          if (n == 2) require(Held.capture(p, 11).header().title().equals("Renamed"));
          Mutation change =
              switch (n) {
                case 0 -> new Write(section.id(), "C", true, null, null);
                case 1 -> new Rename("Renamed");
                case 2 -> new Copy();
                default -> new Sign("Sealed");
              };
          int slot = n == 2 ? 12 : 11;
          var old = p.getInventory().getItem(slot);
          s.mutate(
              UUID.randomUUID(),
              book.version(),
              change,
              12,
              (result, status) -> {
                require(result != null && status != null && p.getInventory().getItem(slot) == old);
                fault(p, n + 1);
              });
          p.getInventory().setItem(slot, ItemStack.EMPTY);
          p.getInventory().setItem(slot, old);
        });
  }
}
