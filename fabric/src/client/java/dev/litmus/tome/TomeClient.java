package dev.litmus.tome;

import dev.litmus.tome.net.Wire;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;

public class TomeClient implements ClientModInitializer {
  public void onInitializeClient() {
    var shortcut =
        net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(
            new net.minecraft.client.KeyMapping(
                "key.litmus_tome.notebook",
                org.lwjgl.glfw.GLFW.GLFW_KEY_N,
                "key.categories.inventory"));
    net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(
        c -> {
          while (shortcut.consumeClick()) {
            if (c.screen == null
                && c.player != null
                && c.player.isAlive()
                && ClientPlayNetworking.canSend(Tome.NOTEBOOK))
              ClientPlayNetworking.send(Tome.NOTEBOOK, PacketByteBufs.create());
          }
        });
    net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register(
        (stack, context, lines) -> {
          var h = dev.litmus.tome.adapter.BookCarrierAdapter.read(stack);
          if (h == null) return;
          if (!h.title().isEmpty())
            lines.add(net.minecraft.network.chat.Component.literal(h.title()));
          if (!h.author().isEmpty() && !stack.is(net.minecraft.world.item.Items.WRITTEN_BOOK))
            lines.add(net.minecraft.network.chat.Component.literal(h.author()));
          lines.add(
              net.minecraft.network.chat.Component.literal(
                  switch (h.state()) {
                    case "signed" -> "[Signed]";
                    case "legacy" -> "[Legacy book – import available]";
                    case "broken" -> "[Invalid book data]";
                    default -> "[Draft]";
                  }));
        });
    ClientLoginNetworking.registerGlobalReceiver(
        Tome.LOGIN,
        (client, handler, data, sender) -> {
          var buf = PacketByteBufs.create();
          buf.writeInt(Tome.VERSION);
          return CompletableFuture.completedFuture(buf);
        });
    ClientPlayNetworking.registerGlobalReceiver(
        Tome.IMPORT,
        (c, h, d, w) -> {
          var token = d.readUUID();
          c.execute(
              () -> {
                if (c.getConnection() == h)
                  c.setScreen(
                      new net.minecraft.client.gui.screens.ConfirmScreen(
                          yes -> {
                            c.setScreen(null);
                            if (yes && c.getConnection() == h) {
                              var buf = PacketByteBufs.create();
                              buf.writeUUID(token);
                              ClientPlayNetworking.send(Tome.IMPORT, buf);
                            }
                          },
                          net.minecraft.network.chat.Component.literal("Import legacy book?"),
                          net.minecraft.network.chat.Component.literal(
                              "Replace this book with an editable plain-text copy. Formatting and"
                                  + " events will be removed.")));
              });
        });
    ClientPlayNetworking.registerGlobalReceiver(
        Tome.OPEN,
        (c, h, d, w) -> {
          boolean lectern = d.readBoolean();
          boolean notebook = d.readBoolean();
          var token = d.readUUID();
          String title = d.readUtf(512);
          long version = d.readLong();
          c.execute(
              () -> {
                if (c.getConnection() != h) return;
                if (notebook && (c.screen != null || c.player == null || !c.player.isAlive())) {
                  var close = PacketByteBufs.create();
                  close.writeUUID(token);
                  ClientPlayNetworking.send(Tome.CLOSE, close);
                  return;
                }
                c.setScreen(new EditorScreen(token, version, lectern, notebook, title));
              });
        });
    ClientPlayNetworking.registerGlobalReceiver(
        Wire.CHANNEL,
        (c, h, d, w) -> {
          var reply = Wire.response(d);
          c.execute(
              () -> {
                if (c.getConnection() == h && c.screen instanceof EditorScreen screen)
                  screen.model.accept(reply);
              });
        });
    ClientPlayNetworking.registerGlobalReceiver(
        Tome.LOST,
        (c, h, d, w) -> {
          var id = d.readUUID();
          c.execute(
              () -> {
                if (c.getConnection() == h
                    && c.screen instanceof EditorScreen screen
                    && id.equals(screen.model.token)) screen.accessLost();
              });
        });
  }
}
