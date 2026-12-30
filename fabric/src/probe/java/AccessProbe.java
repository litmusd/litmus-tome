package dev.litmus.tome;

import static dev.litmus.tome.Probe.require;
import static dev.litmus.tome.api.TomeApi.*;

import dev.litmus.tome.api.TomeApi;
import dev.litmus.tome.runtime.TomeServerRuntime;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.*;

class AccessProbe {
  static void run(ServerPlayer p) {
    var api = TomeApi.get(p.server);
    require(api.capabilities().equals(Set.of("tome.item_book.v1")));
    var db = TomeServerRuntime.get(p.server).database;
    long submitted = db.submissions();
    for (int i = 0; i < 20; i++)
      require(api.readHeader(p.getInventory().getItem(10)).state().equals("signed"));
    require(db.submissions() == submitted);
    api.openBook(
        p,
        new Personal(13),
        draft -> {
          var d = draft.value();
          require(d.header().bookId() == null);
          var op = UUID.randomUUID();
          api.renameBook(
              p,
              d.session(),
              0,
              op,
              "A",
              r -> {
                require(r.value().version() == 1);
                api.renameBook(
                    p,
                    d.session(),
                    0,
                    op,
                    "A",
                    replay -> {
                      require(replay.value().replay());
                      api.listDirectoryPage(
                          p,
                          d.session(),
                          0,
                          null,
                          0,
                          10,
                          stale -> require("BOOK_VERSION_CONFLICT".equals(stale.error())));
                      api.closeBook(p, d.session());
                      api.listDirectoryPage(
                          p,
                          d.session(),
                          1,
                          null,
                          0,
                          10,
                          closed -> require("BOOK_SESSION_EXPIRED".equals(closed.error())));
                      concurrent(p, api);
                    });
              });
        });
  }

  static void chest(ServerPlayer p, TomeApi api) {
    var chest = new SimpleContainer(27);
    chest.setItem(0, p.getInventory().removeItemNoUpdate(10));
    p.containerMenu = ChestMenu.threeRows(77, p.getInventory(), chest);
    var source = new ContainerSlot(77, 0);
    var lost = new HashSet<UUID>();
    api.onAccessLost((player, id) -> lost.add(id));
    api.openBook(
        p,
        source,
        reply -> {
          var b = reply.value();
          var id = b.session();
          long v = b.version();
          api.renameBook(
              p, id, v, UUID.randomUUID(), "bad", r -> require("BOOK_READONLY".equals(r.error())));
          api.enterPart(
              p,
              id,
              v,
              b.parts().items().get(0).id(),
              part ->
                  api.enterChapter(
                      p,
                      id,
                      v,
                      part.value().items().get(0).id(),
                      chapter -> {
                        var key = chapter.value().items().get(0).id();
                        api.readSection(
                            p,
                            id,
                            v,
                            key,
                            0,
                            1024,
                            text -> {
                              require("AB".equals(text.value().content()));
                              api.readSection(
                                  p,
                                  id,
                                  v,
                                  key,
                                  0,
                                  1024,
                                  late -> {
                                    require(late.value() == null && lost.contains(id));
                                    api.openBook(
                                        p,
                                        source,
                                        closed ->
                                            require("BOOK_ACCESS_LOST".equals(closed.error())));
                                    ender(p, api, chest.removeItemNoUpdate(0));
                                  });
                              p.containerMenu = p.inventoryMenu;
                            });
                      }));
        });
  }

  static void saturate(ServerPlayer p) {
    var db = TomeServerRuntime.get(p.server).database;
    var latch = new CountDownLatch(1);
    int[] busy = {0};
    try {
      for (int i = 0; i <= db.capacity(); i++)
        db.submit(
            p.server,
            store -> {
              require(!p.server.isSameThread());
              try {
                latch.await(3, TimeUnit.SECONDS);
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
              return true;
            },
            (r, error) -> {
              if ("BOOK_BUSY".equals(error)) busy[0]++;
            });
      require(busy[0] >= 1);
    } finally {
      latch.countDown();
    }
    System.out.println("TOME ACCESS PASS");
    ShutdownProbe.start(p.server);
  }

  static void lectern(ServerPlayer p, TomeApi api, ItemStack item) {
    require(item.getMaxStackSize() == 1);
    var level = p.level;
    var pos = p.blockPosition().east();
    var block = net.minecraft.world.level.block.Blocks.LECTERN;
    level.setBlockAndUpdate(pos, block.defaultBlockState());
    require(
        net.minecraft.world.level.block.LecternBlock.tryPlaceBook(
            p, level, pos, level.getBlockState(pos), item));
    var desk =
        (net.minecraft.world.level.block.entity.LecternBlockEntity) level.getBlockEntity(pos);
    require(desk.getRedstoneSignal() == 1);
    var other = p.server.getPlayerList().getPlayerByName("TomePeer");
    require(other != null);
    other.teleportTo(p.getX(), p.getY(), p.getZ());
    var lost = new HashSet<UUID>();
    api.onAccessLost((player, id) -> lost.add(id));
    api.openBook(
        p,
        new Lectern(pos),
        a -> {
          var first = a.value();
          api.listDirectoryPage(
              other,
              first.session(),
              first.version(),
              null,
              0,
              10,
              denied -> require("BOOK_SESSION_EXPIRED".equals(denied.error())));
          api.openBook(
              other,
              new Lectern(pos),
              b -> {
                var second = b.value();
                require(!first.session().equals(second.session()));
                api.copyBook(
                    other,
                    second.session(),
                    second.version(),
                    UUID.randomUUID(),
                    0,
                    CopyMode.PRESERVE,
                    denied -> require("BOOK_READONLY".equals(denied.error())));
                TomeServerRuntime.get(p.server).api.take(p, first.session());
                require(
                    !desk.hasBook()
                        && lost.contains(first.session())
                        && lost.contains(second.session()));
                require(block.getAnalogOutputSignal(level.getBlockState(pos), level, pos) == 0);
                level.removeBlock(pos, false);
                saturate(p);
              });
        });
  }

  static void ender(ServerPlayer p, TomeApi api, ItemStack item) {
    var pos = p.blockPosition().east();
    p.level.setBlockAndUpdate(
        pos, net.minecraft.world.level.block.Blocks.ENDER_CHEST.defaultBlockState());
    var chest = p.getEnderChestInventory();
    chest.setActiveChest(
        (net.minecraft.world.level.block.entity.EnderChestBlockEntity) p.level.getBlockEntity(pos));
    p.containerMenu = ChestMenu.threeRows(78, p.getInventory(), chest);
    chest.setItem(0, item);
    var source = new ContainerSlot(78, 0);
    api.openBook(
        p,
        source,
        opened -> {
          var session = opened.value();
          api.signBook(
              p,
              session.session(),
              session.version(),
              UUID.randomUUID(),
              "No",
              denied -> require("BOOK_READONLY".equals(denied.error())));
          var stack = chest.removeItemNoUpdate(0);
          p.containerMenu.removed(p);
          p.containerMenu = p.inventoryMenu;
          api.listDirectoryPage(
              p,
              session.session(),
              session.version(),
              null,
              0,
              1,
              closed -> require("BOOK_ACCESS_LOST".equals(closed.error())));
          p.level.removeBlock(pos, false);
          lectern(p, api, stack);
        });
  }

  static void concurrent(ServerPlayer p, TomeApi api) {
    var source = new Personal(13);
    api.openBook(
        p,
        source,
        a ->
            api.openBook(
                p,
                source,
                b -> {
                  var first = a.value();
                  var second = b.value();
                  var chapter = first.parts().items().get(0);
                  api.enterPart(
                      p,
                      first.session(),
                      first.version(),
                      chapter.id(),
                      part ->
                          api.enterChapter(
                              p,
                              first.session(),
                              first.version(),
                              part.value().items().get(0).id(),
                              leaf -> {
                                var section = leaf.value().items().get(0).id();
                                api.writeSection(
                                    p,
                                    second.session(),
                                    second.version(),
                                    UUID.randomUUID(),
                                    section,
                                    Mode.REPLACE,
                                    "changed",
                                    null,
                                    null,
                                    write -> {
                                      require(write.value().version() == 2);
                                      api.readSection(
                                          p,
                                          first.session(),
                                          first.version(),
                                          section,
                                          0,
                                          1,
                                          stale -> {
                                            require("BOOK_VERSION_CONFLICT".equals(stale.error()));
                                            chest(p, api);
                                          });
                                    });
                              }));
                }));
  }
}
