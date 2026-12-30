package dev.litmus.tome.storage;

import static dev.litmus.tome.core.BookService.*;
import static java.util.UUID.randomUUID;
import static org.junit.jupiter.api.Assertions.*;

import dev.litmus.tome.core.*;
import java.sql.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;

@org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(
    named = "TOME_TEST_DB",
    matches = ".+")
class StoreTest {
  @Test
  void transactions() throws Exception {
    String url = System.getenv("TOME_TEST_DB"),
        schema = "t" + randomUUID().toString().replace("-", "");
    var world = randomUUID();
    var actor = randomUUID();
    var config = new Store.Config(url, "postgres", "", schema, 3, 4);
    try (var init = new Store(config, world)) {}
    assertThrows(Exception.class, () -> new Store(config, randomUUID()));
    try (var db = new Store(config, world)) {
      var d = Book.draft();
      var section = d.parts().get(0).chapters().get(0).sections().get(0).id();
      var first =
          new Change(
              randomUUID(), actor, "Alice", null, 0, d, new Write(section, "A", false, null, null));
      var b = db.save(first).book();
      assertEquals(1, b.version());
      var append =
          new Change(
              randomUUID(),
              actor,
              "Alice",
              b.id(),
              1,
              null,
              new Write(section, "B", true, null, null));
      var ab = db.save(append).book();
      assertEquals("AB", ab.section(section).text());
      assertTrue(db.save(first).replay());
      assertTrue(db.save(append).replay());
      assertThrows(Book.Failure.class, () -> db.read(b.id(), 1));
      try (var conn = DriverManager.getConnection(url, "postgres", "");
          var st = conn.createStatement()) {
        st.execute("set search_path to " + schema);
        st.execute("update tome_meta set world_uuid=gen_random_uuid()");
        assertThrows(Book.Failure.class, db::healthy);
        assertThrows(Book.Failure.class, () -> db.read(b.id(), 2));
        st.execute("update tome_meta set world_uuid='" + world + "'");
        assertTrue(db.healthy());
        st.execute("alter table operation_receipts add constraint fault check(false) not valid");
        assertThrows(
            Exception.class,
            () ->
                db.save(
                    new Change(randomUUID(), actor, "Alice", b.id(), 2, null, new Rename("bad"))));
        assertEquals("Untitled", db.read(b.id(), 2).title());
        st.execute("alter table operation_receipts drop constraint fault");
        var start = new CountDownLatch(1);
        Callable<Boolean> race =
            () -> {
              start.await();
              try {
                db.save(
                    new Change(
                        randomUUID(),
                        actor,
                        "Alice",
                        b.id(),
                        2,
                        null,
                        new Write(section, "C", false, null, null)));
                return true;
              } catch (Book.Failure e) {
                assertEquals("BOOK_VERSION_CONFLICT", e.getMessage());
                return false;
              }
            };
        var pool = Executors.newFixedThreadPool(2);
        try {
          var x = pool.submit(race);
          var y = pool.submit(race);
          start.countDown();
          assertNotEquals(x.get(), y.get());
        } finally {
          pool.shutdownNow();
        }
        assertEquals("C", db.read(b.id(), 3).section(section).text());
        var signed =
            db.save(new Change(randomUUID(), actor, "Alice", b.id(), 3, null, new Sign("Final")))
                .book();
        assertThrows(
            Book.Failure.class,
            () ->
                db.save(
                    new Change(randomUUID(), actor, "Alice", b.id(), 4, null, new Rename("bad"))));
        for (boolean draft : new boolean[] {true, false}) {
          var copy = new Change(randomUUID(), actor, "Alice", b.id(), 4, null, new Copy(draft));
          var other = db.save(copy).book();
          assertNotEquals(b.id(), other.id());
          assertEquals(draft ? null : signed.signature(), other.signature());
          assertTrue(db.save(copy).replay());
          assertThrows(Book.Failure.class, () -> other.section(section));
          assertThrows(
              SQLException.class,
              () ->
                  st.execute(
                      "update book_sections set book_id='"
                          + other.id()
                          + "' where section_id='"
                          + section
                          + "'"));
        }
        assertEquals(1, db.save(first).version());
      }
    }
  }

  @Test
  void outline() throws Exception {
    String schema = "t" + randomUUID().toString().replace("-", "");
    var actor = randomUUID();
    try (var db =
        new Store(
            new Store.Config(System.getenv("TOME_TEST_DB"), "postgres", "", schema, 2, 4),
            randomUUID())) {
      var d = Book.draft();
      var part = d.parts().get(0);
      var ch = part.chapters().get(0);
      var leaf = ch.sections().get(0);
      var base =
          db.save(
                  new Change(
                      randomUUID(),
                      actor,
                      "A",
                      null,
                      0,
                      d,
                      new Write(leaf.id(), "text", false, null, null)))
              .book();
      java.util.function.Consumer<Outline> edit =
          op -> {
            var b = db.read(base.id(), 0);
            var result =
                db.save(new Change(randomUUID(), actor, "A", b.id(), b.version(), null, op));
            assertEquals(b.version() + 1, result.version());
            assertEquals(result.book(), db.read(b.id(), result.version()));
          };
      edit.accept(new Outline("CREATE_NODE", null, part.id(), 0, "B", ""));
      var other = db.read(base.id(), 2).parts().get(0).chapters().get(0);
      for (int i = 0; i < 2; i++)
        edit.accept(new Outline("CREATE_NODE", null, other.id(), 0, "S", ""));
      edit.accept(new Outline("UPDATE_NODE", leaf.id(), null, 0, "Heading", "Summary"));
      edit.accept(new Outline("REORDER_SIBLINGS", ch.id(), part.id(), 0, null, null));
      edit.accept(new Outline("MOVE_NODE", leaf.id(), other.id(), 1, null, null));
      var b = db.read(base.id(), 7);
      try (var conn = DriverManager.getConnection(System.getenv("TOME_TEST_DB"), "postgres", "");
          var st = conn.createStatement();
          var row =
              st.executeQuery(
                  "select part_count,chapter_count,section_count,total_chars,version from "
                      + schema
                      + ".books")) {
        assertTrue(row.next());
        assertArrayEquals(
            new int[] {1, 2, 3, 42, 7},
            new int[] {row.getInt(1), row.getInt(2), row.getInt(3), row.getInt(4), row.getInt(5)});
      }
      var foreign =
          db.save(
                  new Change(
                      randomUUID(), actor, "A", null, 0, Book.draft(), new Rename("foreign")))
              .book();
      assertEquals(ch.id(), b.parts().get(0).chapters().get(0).id());
      assertEquals(
          new Book.Section(leaf.id(), "Heading", "Summary", "text"),
          b.parts().get(0).chapters().get(1).sections().get(1));
      assertThrows(
          Book.Failure.class,
          () ->
              edit.accept(
                  new Outline(
                      "MOVE_NODE",
                      leaf.id(),
                      foreign.parts().get(0).chapters().get(0).id(),
                      0,
                      null,
                      null)));
      assertEquals(
          "BOOK_NODE_NOT_EMPTY",
          assertThrows(
                  Book.Failure.class,
                  () -> edit.accept(new Outline("DELETE_NODE", other.id(), null, 0, null, null)))
              .getMessage());
      assertEquals(foreign, db.read(foreign.id(), 1));
      assertEquals(
          "BOOK_NODE_NOT_EMPTY",
          assertThrows(
                  Book.Failure.class,
                  () -> edit.accept(new Outline("DELETE_NODE", part.id(), null, 0, null, null)))
              .getMessage());
      assertEquals(b, db.read(b.id(), 7));
      edit.accept(new Outline("DELETE_NODE", ch.id(), null, 0, null, null));
      for (var section : b.parts().get(0).chapters().get(1).sections())
        edit.accept(new Outline("DELETE_NODE", section.id(), null, 0, null, null));
      edit.accept(new Outline("DELETE_NODE", other.id(), null, 0, null, null));
      edit.accept(new Outline("DELETE_NODE", part.id(), null, 0, null, null));
      assertTrue(db.read(b.id(), 13).parts().isEmpty());
    }
  }

  @Test
  void incrementalFullBook() {
    var actor = randomUUID();
    try (var db =
        new Store(
            new Store.Config(
                System.getenv("TOME_TEST_DB"),
                "postgres",
                "",
                "t" + randomUUID().toString().replace("-", ""),
                2,
                4),
            randomUUID())) {
      var entries = new java.util.ArrayList<Book.Section>();
      for (int i = 0; i < 10; i++) entries.add(new Book.Section(randomUUID(), "s", "", ""));
      var chapter = new Book.Chapter(randomUUID(), "c", "", entries);
      var draft =
          new Book(
              null,
              0,
              "b",
              null,
              java.util.List.of(new Book.Part(randomUUID(), "p", java.util.List.of(chapter))));
      var b = draft;
      for (int i = 0; i < 10; i++) {
        String content = "😀".repeat(i == 9 ? 4987 : 5000);
        var id = entries.get(i).id();
        b =
            db.save(
                    new Change(
                        randomUUID(),
                        actor,
                        "A",
                        b.id(),
                        b.version(),
                        draft,
                        new Write(id, content, false, null, null)))
                .book();
        assertEquals(content, db.read(b.id(), b.version()).section(id).text());
      }
      var full = b;
      assertEquals(50000, full.count());
      assertEquals(
          "BOOK_CAPACITY_EXCEEDED",
          assertThrows(
                  Book.Failure.class,
                  () ->
                      db.save(
                          new Change(
                              randomUUID(),
                              actor,
                              "A",
                              full.id(),
                              10,
                              null,
                              new Write(entries.get(9).id(), "x", true, null, null))))
              .getMessage());
      assertEquals(full, db.read(full.id(), 10));
    }
  }
}
