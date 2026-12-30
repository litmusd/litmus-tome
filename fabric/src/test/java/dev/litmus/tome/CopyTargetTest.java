package dev.litmus.tome;

import static org.junit.jupiter.api.Assertions.*;

import dev.litmus.tome.server.CopyTarget;
import org.junit.jupiter.api.Test;

class CopyTargetTest {
  @Test
  void priority() {
    assertEquals(40, CopyTarget.first(i -> i == 40 || i == 0));
    assertEquals(3, CopyTarget.first(i -> i == 3 || i == 35));
    assertEquals(35, CopyTarget.first(i -> i == 35));
    assertEquals(-1, CopyTarget.first(i -> i >= 36 && i < 40));
    assertEquals(-1, CopyTarget.first(i -> false));
  }
}
