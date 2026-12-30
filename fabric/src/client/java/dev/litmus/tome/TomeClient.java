package dev.litmus.tome;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class TomeClient implements ClientModInitializer {
  private java.util.UUID current;
  private String body = "";
  private int page;

  public void onInitializeClient() {
    ClientPlayNetworking.registerGlobalReceiver(
        Tome.LOST,
        (c, h, d, w) -> {
          var id = d.readUUID();
          c.execute(
              () -> {
                if (c.getConnection() == h && id.equals(current)) c.setScreen(null);
              });
        });
    ClientPlayNetworking.registerGlobalReceiver(
        Tome.PAGE,
        (c, h, d, w) -> {
          var id = d.readUUID();
          int n = d.readVarInt();
          String value = d.readUtf(2048);
          c.execute(
              () -> {
                if (c.getConnection() == h && id.equals(current)) {
                  body = value;
                  page = n;
                }
              });
        });
    ClientLoginNetworking.registerGlobalReceiver(
        Tome.LOGIN,
        (client, handler, data, sender) -> {
          var buf = PacketByteBufs.create();
          buf.writeInt(Tome.VERSION);
          return CompletableFuture.completedFuture(buf);
        });
    ClientPlayNetworking.registerGlobalReceiver(
        Tome.OPEN,
        (client, handler, data, sender) -> {
          boolean lectern = data.readBoolean();
          var pos = data.readUUID();
          var label = Component.literal(data.readUtf(512));
          client.execute(
              () -> {
                if (client.getConnection() != handler) return;
                client.setScreen(
                    new Screen(label) {
                      void turn(int n) {
                        var b = PacketByteBufs.create();
                        b.writeUUID(pos);
                        b.writeVarInt(n);
                        ClientPlayNetworking.send(Tome.PAGE, b);
                      }

                      public void removed() {
                        if (pos != null && client.getConnection() == handler) {
                          var b = PacketByteBufs.create();
                          b.writeUUID(pos);
                          ClientPlayNetworking.send(Tome.CLOSE, b);
                        }
                        current = null;
                      }

                      protected void init() {
                        current = pos;
                        body = "";
                        page = 0;
                        turn(0);
                        for (int dir : new int[] {-1, 1})
                          addRenderableWidget(
                              Button.builder(
                                      Component.literal(dir < 0 ? "<" : ">"), b -> turn(page + dir))
                                  .bounds(width / 2 + dir * 70 - 10, height / 2 + 20, 20, 20)
                                  .build());
                        if (lectern)
                          addRenderableWidget(
                              Button.builder(
                                      Component.literal("Take Book"),
                                      b -> {
                                        var buf = PacketByteBufs.create();
                                        buf.writeUUID(pos);
                                        ClientPlayNetworking.send(Tome.TAKE, buf);
                                        onClose();
                                      })
                                  .bounds(width / 2 - 50, height / 2 + 20, 100, 20)
                                  .build());
                      }

                      public void render(PoseStack pose, int x, int y, float delta) {
                        renderBackground(pose);
                        font.drawWordWrap(
                            pose,
                            Component.literal(body),
                            width / 2 - 120,
                            height / 2 - 60,
                            240,
                            0xffffff);
                        drawCenteredString(pose, font, title, width / 2, height / 2 - 78, 0xffffff);
                        super.render(pose, x, y, delta);
                      }
                    });
              });
        });
  }
}
