package dev.litmus.tome;

import static dev.litmus.tome.Probe.require;
import static dev.litmus.tome.api.TomeApi.*;

import dev.litmus.tome.api.TomeApi;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;

// Only run in a disposable world with a fresh TomeBot notebook.
final class NotebookLimitProbe {
  final ServerPlayer player, peer;
  final TomeApi api;
  final UUID token;
  long version;
  int remaining;
  final List<UUID> sections = new ArrayList<>();
  final Queue<Runnable> steps = new ArrayDeque<>();

  NotebookLimitProbe(ServerPlayer player, ServerPlayer peer, Opened book) {
    this.player = player;
    this.peer = peer;
    this.api = TomeApi.get(player.server);
    token = book.session();
    version = book.version();
    require(book.totalChars() == 29);
    remaining = 500000 - book.totalChars();
    var part = book.parts().items().get(0).id();
    create(part, 1);
    steps.add(
        () ->
            api.enterPart(
                player,
                token,
                version,
                part,
                r -> {
                  for (var chapter : r.value().items()) {
                    var id = chapter.id();
                    for (int i = chapter.title().equals("C") ? 0 : 1; i < 50; i++) create(id, i);
                    for (int i = 0; i < 5; i++) {
                      int page = i;
                      steps.add(
                          () ->
                              api.listDirectoryPage(
                                  player,
                                  token,
                                  version,
                                  id,
                                  page,
                                  10,
                                  dir -> {
                                    for (var entry : dir.value().items()) sections.add(entry.id());
                                    next();
                                  }));
                    }
                  }
                  steps.add(this::fill);
                  next();
                }));
    next();
  }

  void next() {
    steps.remove().run();
  }

  void create(UUID parent, int index) {
    remaining--;
    steps.add(
        () ->
            api.manageOutline(
                player,
                token,
                version,
                UUID.randomUUID(),
                new Edit(NodeOp.CREATE_NODE, null, parent, index, "C", ""),
                this::accept));
  }

  void accept(Reply<Outcome> result) {
    require(result.value().version() == version + 1);
    version++;
    next();
  }

  void fill() {
    require(sections.size() == 100);
    for (var section : sections) {
      String text = "a".repeat(Math.min(5000, remaining));
      remaining -= text.length();
      steps.add(
          () ->
              api.writeSection(
                  player,
                  token,
                  version,
                  UUID.randomUUID(),
                  section,
                  Mode.REPLACE,
                  text,
                  null,
                  null,
                  this::accept));
    }
    require(remaining == 0);
    steps.add(this::overflow);
    next();
  }

  void overflow() {
    var last = sections.get(99);
    api.readSection(
        peer,
        token,
        version,
        last,
        0,
        10,
        r -> require(r.value() == null && "BOOK_SESSION_EXPIRED".equals(r.error())));
    api.writeSection(
        peer,
        token,
        version,
        UUID.randomUUID(),
        last,
        Mode.REPLACE,
        "bad",
        null,
        null,
        r -> require("BOOK_SESSION_EXPIRED".equals(r.error())));
    api.writeSection(
        player,
        token,
        version,
        UUID.randomUUID(),
        last,
        Mode.APPEND,
        "😀",
        null,
        null,
        r -> {
          require("BOOK_CAPACITY_EXCEEDED".equals(r.error()));
          api.readSection(
              player,
              token,
              version,
              last,
              4870,
              10,
              text -> {
                require(text.value().totalChars() == 4871 && text.value().content().equals("a"));
                api.closeBook(player, token);
                api.openBook(
                    player,
                    new Notebook(),
                    check -> {
                      require(
                          check.value().totalChars() == 500000
                              && check.value().version() == version);
                      api.closeBook(player, check.value().session());
                      System.out.println("NOTEBOOK LIMIT PASS");
                    });
              });
        });
  }
}
