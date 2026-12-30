package dev.litmus.tome;

import static org.junit.jupiter.api.Assertions.*;

import dev.litmus.tome.server.TrackedSlots;
import org.junit.jupiter.api.Test;

class GenerationTest {
  @Test
  void aba() {
    var original = new Object();
    var slots = new TrackedSlots<>(2, original);
    long v = slots.generation(0);
    slots.set(1, new Object());
    assertEquals(v, slots.generation(0));
    slots.set(0, new Object());
    slots.set(0, original);
    assertNotEquals(v, slots.generation(0));
  }
}
