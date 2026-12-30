package dev.litmus.tome;

import dev.litmus.tome.net.Wire;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;

public class TomeClient implements ClientModInitializer {
  public void onInitializeClient() {
    ClientLoginNetworking.registerGlobalReceiver(
        Tome.LOGIN,
        (client, handler, data, sender) -> {
          var buf = PacketByteBufs.create();
          buf.writeInt(Tome.VERSION);
          return CompletableFuture.completedFuture(buf);
        });
    ClientPlayNetworking.registerGlobalReceiver(
        Tome.OPEN,
        (c, h, d, w) -> {
          boolean lectern = d.readBoolean();
          var token = d.readUUID();
          String title = d.readUtf(512);
          long version = d.readLong();
          c.execute(
              () -> {
                if (c.getConnection() == h)
                  c.setScreen(new EditorScreen(token, version, lectern, title));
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
