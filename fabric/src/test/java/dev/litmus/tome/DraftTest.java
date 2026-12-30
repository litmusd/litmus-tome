package dev.litmus.tome;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class DraftTest {
  @Test
  void saveBeforeSwitch() {
    var d = new Draft();
    var id = UUID.randomUUID();
    d.load(id, "old");
    d.edit("changed");
    assertTrue(d.dirty());
    assertThrows(IllegalStateException.class, () -> d.load(UUID.randomUUID(), ""));
    var pending = d.begin();
    assertEquals("changed", pending.body());
    assertThrows(IllegalStateException.class, () -> d.edit("late"));
    d.finish(false);
    assertTrue(d.dirty());
    assertEquals("changed", d.body);
    d.begin();
    d.finish(true);
    assertFalse(d.dirty());
    d.edit("x");
    d.discard();
    assertEquals("changed", d.body);
  }

  @Test
  void unicode() {
    var d = new Draft();
    d.load(UUID.randomUUID(), "");
    d.edit("😀".repeat(5000));
    assertTrue(d.fits());
    d.edit(d.body + "x");
    assertFalse(d.fits());
  }
}
