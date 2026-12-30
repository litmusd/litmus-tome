package dev.litmus.tome;

import static dev.litmus.tome.Probe.require;
import static dev.litmus.tome.api.TomeApi.*;

import dev.litmus.tome.adapter.BookCarrierAdapter;
import dev.litmus.tome.api.TomeApi;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.world.item.*;

public class NotebookProbe implements ModInitializer {
  boolean started;

  public void onInitialize() {
    ServerTickEvents.END_SERVER_TICK.register(
        server -> {
          var a = server.getPlayerList().getPlayerByName("TomeBot");
          var b = server.getPlayerList().getPlayerByName("TomePeer");
          var api = TomeApi.get(server);
          if (started || a == null || b == null || api.capabilities().isEmpty()) return;
          started = true;
          require(api.capabilities().contains("tome.item_book.v1"));
          if (!api.capabilities().contains("tome.notebook.v1")) {
            api.openBook(
                a,
                new Notebook(),
                reply -> {
                  require(reply.error() != null);
                  System.out.println("NOTEBOOK DISABLED PASS");
                });
            return;
          }
          require(
              a.getClass().getSimpleName().equals("EntityPlayerMPFake")
                  && b.getClass().getSimpleName().equals("EntityPlayerMPFake"));
          api.openBook(
              a,
              new Notebook(),
              reply -> {
                var n = reply.value();
                require(
                    n.version() == 1
                        && n.totalChars() == 30
                        && n.parts().items().size() == 1
                        && n.parts().items().get(0).title().equals("Body"));
                for (int i = 0; i < 36; i++)
                  a.getInventory().setItem(i, new ItemStack(Items.STONE));
                var token = n.session();
                long v = n.version();
                api.listDirectoryPage(
                    b, token, v, null, 0, 10, r -> require(r.value() == null && r.error() != null));
                api.renameBook(
                    b, token, v, UUID.randomUUID(), "bad", r -> require(r.error() != null));
                api.signBook(
                    a,
                    token,
                    v,
                    UUID.randomUUID(),
                    "bad",
                    r -> require("BOOK_READONLY".equals(r.error())));
                api.copyBook(
                    a,
                    token,
                    v,
                    UUID.randomUUID(),
                    1,
                    CopyMode.PRESERVE,
                    r -> require("BOOK_READONLY".equals(r.error())));
                b.getInventory()
                    .setItem(
                        0,
                        BookCarrierAdapter.project(
                            ItemStack.EMPTY, n.header().bookId(), "fake", "", false));
                api.openBook(
                    b,
                    new Personal(0),
                    fake -> {
                      require(fake.value() == null && "BOOK_NOT_FOUND".equals(fake.error()));
                      var operation = UUID.randomUUID();
                      api.renameBook(
                          a,
                          token,
                          v,
                          operation,
                          "private",
                          saved -> {
                            require(saved.value().version() == v + 1);
                            api.notebookReceipt(
                                b,
                                operation,
                                denied -> {
                                  require("BOOK_ACCESS_LOST".equals(denied.error()));
                                  api.notebookReceipt(
                                      a,
                                      null,
                                      r -> require("BOOK_SOURCE_CHANGED".equals(r.error())));
                                  api.readSection(
                                      b,
                                      token,
                                      v + 1,
                                      UUID.randomUUID(),
                                      0,
                                      10,
                                      r ->
                                          require(
                                              "BOOK_SESSION_EXPIRED".equals(r.error())
                                                  && r.value() == null));
                                  api.closeBook(a, token);
                                  api.openBook(
                                      a,
                                      new Notebook(),
                                      again -> {
                                        require(
                                            again.value().header().title().equals("private")
                                                && again.value().version() == v + 1);
                                        for (int i = 0; i < 36; i++)
                                          require(a.getInventory().getItem(i).is(Items.STONE));
                                        new NotebookLimitProbe(a, b, again.value());
                                      });
                                });
                          });
                    });
              });
        });
  }
}
