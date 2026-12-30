package dev.litmus.tome.storage;

import static dev.litmus.tome.core.BookService.*;
import static java.util.UUID.randomUUID;
import static org.junit.jupiter.api.Assertions.*;

import dev.litmus.tome.core.Book;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class NotebookTest {
  @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(
      named = "TOME_TEST_DB",
      matches = ".+")
  @Test
  void ownership() throws Exception {
    var a = randomUUID();
    var b = randomUUID();
    var world = randomUUID();
    var cfg =
        new Store.Config(
            System.getenv("TOME_TEST_DB"),
            "postgres",
            "",
            "n" + randomUUID().toString().replace("-", ""),
            3,
            4);
    try (var con = java.sql.DriverManager.getConnection(cfg.url(), "postgres", "");
        var st = con.createStatement();
        var sql = Store.class.getResourceAsStream("/V1.sql")) {
      st.execute("create schema " + cfg.schema());
      st.execute("set search_path to " + cfg.schema());
      st.execute(new String(sql.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
      st.execute("insert into tome_meta values(1,'" + world + "')");
    }
    UUID id;
    try (var db = new Store(cfg, world)) {
      var start = new CountDownLatch(1);
      Callable<Book> open =
          () -> {
            start.await();
            return db.notebook(a);
          };
      var pool = Executors.newFixedThreadPool(2);
      try {
        var x = pool.submit(open);
        var y = pool.submit(open);
        start.countDown();
        id = x.get().id();
        assertEquals(id, y.get().id());
      } finally {
        pool.shutdownNow();
      }
      assertNotEquals(id, db.notebook(b).id());
      assertThrows(Book.Failure.class, () -> db.read(id, 0));
      assertThrows(Book.Failure.class, () -> db.readNotebook(b, id, 0));
      var edit = new Change(randomUUID(), a, "A", id, 1, null, new Rename("Mine"));
      assertThrows(Book.Failure.class, () -> db.save(edit));
      assertThrows(
          Book.Failure.class,
          () ->
              db.saveNotebook(new Change(randomUUID(), b, "B", id, 1, null, new Rename("Other"))));
      for (var action : List.<Mutation>of(new Sign("Bad"), new Copy()))
        assertThrows(
            Book.Failure.class,
            () -> db.saveNotebook(new Change(randomUUID(), a, "A", id, 1, null, action)));
      assertEquals(2, db.saveNotebook(edit).version());
      assertTrue(db.saveNotebook(edit).replay());
      assertThrows(Book.Failure.class, () -> db.receipt(edit.operation(), a));
      assertEquals(id, db.notebookReceipt(edit.operation(), a).id());
      assertThrows(Book.Failure.class, () -> db.notebookReceipt(edit.operation(), b));
      assertThrows(Book.Failure.class, () -> db.readNotebook(a, id, 1));
    }
    try (var db = new Store(cfg, world)) {
      assertEquals("Mine", db.readNotebook(a, id, 2).title());
    }
  }

  @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(
      named = "TOME_TEST_DB",
      matches = ".+")
  @Test
  void persistedLimit() {
    var owner = randomUUID();
    var cfg =
        new Store.Config(
            System.getenv("TOME_TEST_DB"),
            "postgres",
            "",
            "n" + randomUUID().toString().replace("-", ""),
            2,
            4);
    try (var db = new Store(cfg, randomUUID())) {
      var itemSections = new ArrayList<Book.Section>();
      for (int i = 0; i < 10; i++)
        itemSections.add(new Book.Section(randomUUID(), "S", "", "a".repeat(i == 9 ? 4987 : 5000)));
      var item =
          new Book(
              null,
              0,
              "I",
              null,
              List.of(
                  new Book.Part(
                      randomUUID(),
                      "P",
                      List.of(new Book.Chapter(randomUUID(), "C", "", itemSections)))));
      var stored =
          db.save(new Change(randomUUID(), owner, "A", null, 0, item, new Rename("I"))).book();
      assertEquals(50000, stored.count());
      var book = db.notebook(owner);
      var part = book.parts().get(0);
      book = change(db, book, new Outline("CREATE_NODE", null, part.id(), 1, "C", ""));
      for (var chapter : book.parts().get(0).chapters()) {
        for (int i = chapter.sections().size(); i < 50; i++)
          book = change(db, book, new Outline("CREATE_NODE", null, chapter.id(), i, "S", ""));
      }
      var sections =
          book.parts().get(0).chapters().stream().flatMap(ch -> ch.sections().stream()).toList();
      for (var section : sections)
        book =
            change(
                db,
                book,
                new Write(
                    section.id(),
                    "a".repeat(Math.min(5000, 500000 - book.count())),
                    false,
                    null,
                    null));
      var full = db.readNotebook(owner, book.id(), book.version());
      assertEquals(500000, full.count());
      var overflow = new Write(sections.get(99).id(), "😀", true, null, null);
      assertEquals(
          "BOOK_CAPACITY_EXCEEDED",
          assertThrows(Book.Failure.class, () -> change(db, full, overflow)).getMessage());
      assertEquals(full, db.notebook(owner));
      assertEquals(stored, db.read(stored.id(), 1));
    }
  }

  private Book change(Store db, Book book, Mutation action) {
    return db.saveNotebook(
            new Change(randomUUID(), book.owner(), "A", book.id(), book.version(), null, action))
        .book();
  }

  @Test
  void capacity() {
    var chapters = new ArrayList<Book.Chapter>();
    for (int i = 0; i < 2; i++) {
      var sections = new ArrayList<Book.Section>();
      for (int j = 0; j < 50; j++)
        sections.add(
            new Book.Section(randomUUID(), "S", "", "😀".repeat(i == 1 && j == 49 ? 4896 : 5000)));
      chapters.add(new Book.Chapter(randomUUID(), "C", "", sections));
    }
    var parts = List.of(new Book.Part(randomUUID(), "P", chapters));
    var book = new Book(randomUUID(), 1, "N", null, parts, randomUUID());
    assertEquals(500000, book.count());
    assertThrows(
        Book.Failure.class,
        () -> book.write(chapters.get(1).sections().get(49).id(), "x", true, null, null));
    assertThrows(Book.Failure.class, () -> new Book(randomUUID(), 1, "N", null, parts));
  }
}
