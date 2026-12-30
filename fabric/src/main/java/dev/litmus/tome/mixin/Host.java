package dev.litmus.tome.mixin;

import dev.litmus.tome.runtime.TomeServerRuntime;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.*;

@Mixin(MinecraftServer.class)
abstract class Host implements TomeServerRuntime.Host {
  @Unique private final TomeServerRuntime tomeInstance = new TomeServerRuntime();

  public TomeServerRuntime tomeRuntime() {
    return tomeInstance;
  }
}
