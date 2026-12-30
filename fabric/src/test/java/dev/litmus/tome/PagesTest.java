package dev.litmus.tome;

import static org.junit.jupiter.api.Assertions.*;

import dev.litmus.tome.core.Book;
import dev.litmus.tome.server.Pages;
import java.util.*;
import org.junit.jupiter.api.Test;

class PagesTest {
  @Test
  void unicode() {
    var d = Book.draft();
    var id = d.parts().get(0).chapters().get(0).sections().get(0).id();
    var text = "a".repeat(1023) + "😀B";
    var b = d.write(id, text, false, null, null);
    var first = Pages.text(b, id, 0, 1024);
    assertEquals(1024, first.nextOffset());
    assertTrue(first.content().endsWith("😀"));
    assertEquals(text, first.content() + Pages.text(b, id, 1024, 1).content());
    assertThrows(Book.Failure.class, () -> Pages.text(b, id, 0, 1025));
    assertThrows(Book.Failure.class, () -> Pages.text(b, id, Integer.MAX_VALUE, 1));
  }

  @Test
  void directory() {
    var parts = new ArrayList<Book.Part>();
    var chapters = new ArrayList<Book.Chapter>();
    for (int i = 0; i < 11; i++)
      chapters.add(
          new Book.Chapter(UUID.randomUUID(), "😀".repeat(64), "😀".repeat(160), List.of()));
    var part = new Book.Part(UUID.randomUUID(), "", chapters);
    parts.add(part);
    var b = new Book(UUID.randomUUID(), 1, "", null, parts);
    var page = Pages.list(b, part.id(), 0, 10);
    assertEquals(10, page.items().size());
    assertEquals(2, page.totalPages());
    assertTrue(page.hasMore());
    assertEquals(1, Pages.list(b, part.id(), 1, 10).items().size());
    assertThrows(Book.Failure.class, () -> Pages.list(b, null, 0, 11));
  }
}
