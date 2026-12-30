package dev.litmus.tome;

import static org.junit.jupiter.api.Assertions.*;

import dev.litmus.tome.core.Book;
import dev.litmus.tome.net.Wire;
import dev.litmus.tome.server.Pages;
import java.util.*;
import org.junit.jupiter.api.Test;

class WireTest {
  @Test
  void fullBook() {
    UUID token = UUID.randomUUID();
    var sections = new ArrayList<Book.Section>();
    for (int i = 0; i < 10; i++) sections.add(new Book.Section(UUID.randomUUID(), "s", "", ""));
    var chapter = new Book.Chapter(UUID.randomUUID(), "c", "", sections);
    var b =
        new Book(
            UUID.randomUUID(),
            1,
            "b",
            null,
            List.of(new Book.Part(UUID.randomUUID(), "p", List.of(chapter))));
    for (int i = 0; i < 10; i++) {
      String body = "😀".repeat(i == 9 ? 4987 : 5000);
      var id = sections.get(i).id();
      var request =
          new Wire.Request(
              token, UUID.randomUUID(), 1, Wire.Action.WRITE, id, null, 0, "", "", body);
      var buf = request.encode();
      assertTrue(buf.readableBytes() < 32768);
      assertEquals(request, Wire.request(buf));
      b = b.write(id, body, false, null, null);
      var out = new StringBuilder();
      int next = 0;
      do {
        var page = Pages.text(b, id, next, 1024);
        var answer = Wire.answer(request, page, null);
        var payload = answer.encode();
        assertTrue(payload.readableBytes() < 32768);
        var decoded = Wire.response(payload);
        assertEquals(answer, decoded);
        out.append(decoded.text().content());
        next = decoded.text().nextOffset();
      } while (next < Book.chars(body));
      assertEquals(body, out.toString());
    }
    assertEquals(50000, b.count());
    var full = b;
    assertThrows(Book.Failure.class, () -> full.write(sections.get(9).id(), "x", true, null, null));
  }

  @Test
  void maxDirectory() {
    var items = new ArrayList<dev.litmus.tome.api.TomeApi.Entry>();
    for (int i = 0; i < 10; i++)
      items.add(
          new dev.litmus.tome.api.TomeApi.Entry(
              UUID.randomUUID(), "😀".repeat(64), "😀".repeat(160), 5000));
    var reply =
        new Wire.Response(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "",
            null,
            new dev.litmus.tome.api.TomeApi.Directory(2, items, 0, 2, true),
            null,
            null);
    var packet = reply.encode();
    assertTrue(packet.readableBytes() > 8960 && packet.readableBytes() < 32768);
    assertEquals(reply, Wire.response(packet));
    var extra = reply.encode();
    extra.writeByte(1);
    assertThrows(IllegalArgumentException.class, () -> Wire.response(extra));
  }

  @Test
  void boundary() {
    var d = Book.draft();
    var id = d.parts().get(0).chapters().get(0).sections().get(0).id();
    var b = d.write(id, "a".repeat(1023) + "😀B", false, null, null);
    var request =
        new Wire.Request(
            UUID.randomUUID(), UUID.randomUUID(), 1, Wire.Action.READ, id, null, 0, "", "", "x");
    var bad = request.encode();
    bad.setByte(bad.writerIndex() - 1, 255);
    assertThrows(IllegalArgumentException.class, () -> Wire.request(bad));
    var first =
        Wire.response(Wire.answer(request, Pages.text(b, id, 0, 1024), null).encode()).text();
    assertTrue(first.hasMore());
    assertEquals(1024, first.nextOffset());
    assertTrue(first.content().endsWith("😀"));
    var last =
        Wire.response(
                Wire.answer(request, Pages.text(b, id, first.nextOffset(), 1024), null).encode())
            .text();
    assertEquals("B", last.content());
    assertFalse(last.hasMore());
  }
}
