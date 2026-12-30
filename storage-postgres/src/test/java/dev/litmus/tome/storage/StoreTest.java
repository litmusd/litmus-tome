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
}
