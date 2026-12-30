package dev.litmus.tome;

import static org.junit.jupiter.api.Assertions.*;

import dev.litmus.tome.adapter.Legacy;
import dev.litmus.tome.core.Book.Failure;
import java.util.*;
import org.junit.jupiter.api.Test;

class LegacyTest {
  @Test
  void richPages() {
    String page =
        """
[{"extra":[{"text":" B","hoverEvent":{"action":"show_text","contents":{"text":"hidden"}}},{"selector":"@a"},{"score":{"name":"abc"}},{"nbt":"secret"}],"text":"A","clickEvent":{"action":"run_command","value":"/kill @a"}}," C"]
""";
    var sections =
        Legacy.parse("Old", List.of(page, "\"😀\""), true)
            .parts()
            .get(0)
            .chapters()
            .get(0)
            .sections();
    assertEquals("A B C", sections.get(0).text());
    assertEquals("😀", sections.get(1).text());
  }

  @Test
  void exactBudget() {
    var pages = new ArrayList<>(Collections.nCopies(9, "a".repeat(5000)));
    pages.add("z".repeat(4918));
    assertEquals(50000, Legacy.parse("", pages, false).count());
    pages.set(9, pages.get(9) + "x");
    assertThrows(Failure.class, () -> Legacy.parse("", pages, false));
  }

  @Test
  void boundedTranslation() {
    String json = "\"\"";
    for (int i = 0; i < 20; i++) json = "{\"translate\":\"%1$s%1$s\",\"with\":[" + json + "]}";
    var page = json;
    assertThrows(Failure.class, () -> Legacy.parse("", List.of(page), true));
    var book = Legacy.parse("", List.of("{\"keybind\":\"key.jump\"}"), true);
    assertEquals("key.jump", book.parts().get(0).chapters().get(0).sections().get(0).text());
  }

  @Test
  void split() {
    var pages =
        Legacy.parse("", List.of("😀".repeat(5000) + "Z", "second"), false)
            .parts()
            .get(0)
            .chapters()
            .get(0)
            .sections();
    assertEquals("😀".repeat(5000), pages.get(0).text());
    assertEquals("Z", pages.get(1).text());
    assertEquals("second", pages.get(2).text());
    assertThrows(
        Failure.class, () -> Legacy.parse("", Collections.nCopies(10, "a".repeat(5000)), false));
    assertThrows(Failure.class, () -> Legacy.parse("", Collections.nCopies(51, "x"), false));
    assertThrows(
        Failure.class,
        () -> Legacy.parse("", List.of("[".repeat(500) + "1" + "]".repeat(500)), true));
  }
}
