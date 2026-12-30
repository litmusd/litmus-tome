package dev.litmus.tome.server;

import static dev.litmus.tome.api.TomeApi.*;
import static dev.litmus.tome.core.Book.*;

import dev.litmus.tome.core.Book;
import java.util.*;

public final class Pages {
  public static Text text(Book b, UUID key, int offset, int limit) {
    String content = b.section(key).text();
    int n = chars(content);
    if (offset < 0 || offset > n || limit < 1 || limit > 1024)
      throw new Failure("BOOK_CAPACITY_EXCEEDED");
    int end = Math.min(offset + limit, n);
    return new Text(
        b.version(),
        content.substring(
            content.offsetByCodePoints(0, offset), content.offsetByCodePoints(0, end)),
        offset,
        end,
        n,
        end < n);
  }

  private static int count(Chapter c) {
    return chars(c.title())
        + chars(c.summary())
        + c.sections().stream()
            .mapToInt(s -> chars(s.title()) + chars(s.summary()) + chars(s.text()))
            .sum();
  }

  public static Directory list(Book b, UUID parent, int page, int size) {
    if (size < 1 || size > 10 || page < 0) throw new Failure("BOOK_CAPACITY_EXCEEDED");
    var entries = new ArrayList<Entry>();
    boolean found = parent == null;
    for (var p : b.parts()) {
      if (parent == null)
        entries.add(
            new Entry(
                p.id(),
                p.title(),
                "",
                chars(p.title()) + p.chapters().stream().mapToInt(Pages::count).sum()));
      if (p.id().equals(parent)) found = true;
      for (var c : p.chapters()) {
        if (p.id().equals(parent)) entries.add(new Entry(c.id(), c.title(), c.summary(), count(c)));
        if (c.id().equals(parent)) {
          found = true;
          for (var s : c.sections())
            entries.add(new Entry(s.id(), s.title(), s.summary(), chars(s.text())));
        }
      }
    }
    if (!found) throw new Failure("BOOK_NOT_FOUND");
    int pages = (entries.size() + size - 1) / size;
    if (page >= Math.max(1, pages)) throw new Failure("BOOK_NOT_FOUND");
    // Ten entries of 64+160 code points fit 2240 code points / 8960 UTF-8 bytes.
    return new Directory(
        b.version(),
        List.copyOf(entries.subList(page * size, Math.min(entries.size(), (page + 1) * size))),
        page,
        pages,
        page + 1 < pages);
  }
}
