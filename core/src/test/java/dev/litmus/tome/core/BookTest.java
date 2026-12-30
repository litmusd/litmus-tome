package dev.litmus.tome.core;

import static dev.litmus.tome.core.Book.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class BookTest {
  @Test
  void limits() {
    var d = draft();
    var id = d.parts().get(0).chapters().get(0).sections().get(0).id();
    var full = d.write(id, "😀".repeat(5000), false, null, null);
    assertEquals(5000 + d.count(), full.count());
    assertThrows(Failure.class, () -> full.write(id, "x", true, null, null));
    for (int n : new int[] {16, 17}) check(n, 1, 1, n == 16);
    check(1, 25, 1, true);
    check(1, 26, 1, false);
    check(1, 1, 50, true);
    check(1, 1, 51, false);
    check(4, 25, 3, true);
    check(5, 21, 1, false);
    check(7, 1, 43, false);
    var sections = new ArrayList<Section>();
    for (int i = 0; i < 10; i++)
      sections.add(new Section(UUID.randomUUID(), "", "", "a".repeat(5000)));
    assertEquals(50000, tree(sections, "").count());
    assertThrows(Failure.class, () -> tree(sections, "x"));
  }

  Book tree(List<Section> sections, String summary) {
    return new Book(
        null,
        0,
        "",
        null,
        List.of(
            new Part(
                UUID.randomUUID(),
                "",
                List.of(new Chapter(UUID.randomUUID(), "", summary, sections)))));
  }

  void check(int p, int c, int s, boolean valid) {
    var parts = new ArrayList<Part>();
    for (int i = 0; i < p; i++) {
      var chapters = new ArrayList<Chapter>();
      for (int j = 0; j < c; j++) {
        var sections = new ArrayList<Section>();
        for (int k = 0; k < s; k++) sections.add(new Section(UUID.randomUUID(), "", "", ""));
        chapters.add(new Chapter(UUID.randomUUID(), "", "", sections));
      }
      parts.add(new Part(UUID.randomUUID(), "", chapters));
    }
    if (valid) new Book(null, 0, "", null, parts);
    else assertThrows(Failure.class, () -> new Book(null, 0, "", null, parts));
  }
}
