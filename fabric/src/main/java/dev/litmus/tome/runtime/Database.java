package dev.litmus.tome.runtime;

import com.google.gson.Gson;
import dev.litmus.tome.core.Book.Failure;
import dev.litmus.tome.storage.Store;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

public final class Database {
  private volatile Store store;
  private volatile boolean healthy;
  private boolean notebooks;

  public boolean notebooksReady() {
    return ready() && notebooks;
  }

  private int ticks;
  private boolean checking;
  private MinecraftServer owner;
  private long submitted;

  public long submissions() {
    return submitted;
  }

  public int capacity() {
    return workers.getMaximumPoolSize()
        + workers.getQueue().size()
        + workers.getQueue().remainingCapacity();
  }

  public void tick() {
    if (workers == null || checking || ++ticks % 100 != 0) return;
    checking = true;
    submit(
        owner,
        Store::healthy,
        (ok, error) -> {
          checking = false;
          if (!"BOOK_BUSY".equals(error)) healthy = Boolean.TRUE.equals(ok);
        });
  }

  private volatile boolean stopped;
  private volatile ThreadPoolExecutor workers;
  private final ExecutorService lifecycle = Executors.newSingleThreadExecutor();

  public void start(MinecraftServer server) {
    owner = server;
    Path root = server.getWorldPath(LevelResource.ROOT),
        config = FabricLoader.getInstance().getConfigDir().resolve("litmus-tome.json");
    lifecycle.execute(
        () -> {
          try {
            var json =
                com.google.gson.JsonParser.parseString(Files.readString(config)).getAsJsonObject();
            var cfg = new Gson().fromJson(json, Store.Config.class);
            notebooks = !json.has("notebooks") || json.get("notebooks").getAsBoolean();
            String password = System.getenv("LITMUS_TOME_DB_PASSWORD");
            if (password != null)
              cfg =
                  new Store.Config(
                      cfg.url(), cfg.username(), password, cfg.schema(), cfg.pool(), cfg.queue());
            var file = root.resolve("world_uuid");
            if (!Files.exists(file))
              Files.writeString(file, UUID.randomUUID().toString(), StandardOpenOption.CREATE_NEW);
            var world = UUID.fromString(Files.readString(file).trim());
            store = new Store(cfg, world);
            healthy = true;
            workers =
                new ThreadPoolExecutor(
                    cfg.pool(),
                    cfg.pool(),
                    0,
                    TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(cfg.queue()),
                    new ThreadPoolExecutor.AbortPolicy());
          } catch (Exception unavailable) {
            org.slf4j.LoggerFactory.getLogger("litmus_tome")
                .warn("Book storage unavailable. Check database configuration and world binding.");
          }
        });
  }

  public boolean ready() {
    return !stopped && workers != null && healthy;
  }

  public <T> void submit(
      MinecraftServer server, Function<Store, T> task, BiConsumer<T, String> done) {
    if (stopped || workers == null) {
      done.accept(null, "BOOK_STORAGE_UNAVAILABLE");
      return;
    }
    try {
      submitted++;
      workers.execute(
          () -> {
            T value = null;
            String error = null;
            try {
              value = task.apply(store);
            } catch (Failure e) {
              error = e.getMessage();
            } catch (RuntimeException e) {
              error = "BOOK_STORAGE_UNAVAILABLE";
            }
            if ("BOOK_STORAGE_UNAVAILABLE".equals(error) || "OUTCOME_UNKNOWN".equals(error))
              healthy = false;
            T result = value;
            String failure = error;
            if (!stopped)
              server.execute(
                  () -> {
                    if (!stopped) done.accept(result, failure);
                  });
          });
    } catch (RejectedExecutionException e) {
      done.accept(null, "BOOK_BUSY");
    }
  }

  public void close() {
    stopped = true;
    lifecycle.execute(
        () -> {
          if (workers != null) {
            workers.shutdownNow();
            try {
              workers.awaitTermination(35, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          }
          if (store != null) store.close();
        });
    lifecycle.shutdown();
  }
}
