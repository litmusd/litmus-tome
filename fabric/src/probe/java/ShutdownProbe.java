package dev.litmus.tome;

import dev.litmus.tome.runtime.Database;
import java.util.concurrent.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;

final class ShutdownProbe {
  static void start(MinecraftServer server) {
    var old = new Database();
    old.start(server);
    var entered = new CountDownLatch(1);
    var resume = new CountDownLatch(1);
    var finished = new CountDownLatch(1);
    ServerTickEvents.END_SERVER_TICK.register(
        new ServerTickEvents.EndTick() {
          int phase;

          public void onEndTick(MinecraftServer s) {
            if (s != server) return;
            if (phase == 0 && old.ready()) {
              phase++;
              old.submit(
                  s,
                  db -> {
                    entered.countDown();
                    try {
                      resume.await(3, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {
                    } finally {
                      finished.countDown();
                    }
                    return "stale";
                  },
                  (value, error) -> {
                    throw new AssertionError("Stale delivery");
                  });
            } else if (phase == 1 && entered.getCount() == 0) {
              old.close();
              resume.countDown();
              phase++;
            } else if (phase == 2 && finished.getCount() == 0) {
              phase++;
              System.out.println("TOME SHUTDOWN PASS");
            }
          }
        });
  }
}
