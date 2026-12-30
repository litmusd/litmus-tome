package dev.litmus.tome;

import static org.junit.jupiter.api.Assertions.*;

import dev.litmus.tome.adapter.BookCarrierAdapter;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.*;
import org.junit.jupiter.api.Test;

class CarrierTest {
  @Test
  void movement() {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    var blank = new ItemStack(Items.WRITABLE_BOOK);
    assertEquals("blank", BookCarrierAdapter.read(blank).state());
    var id = java.util.UUID.randomUUID();
    var managed = BookCarrierAdapter.project(blank, id, "Test", "Alice", true);
    assertEquals(id, BookCarrierAdapter.read(managed.copy()).id());
    var ref = managed.getTagElement("litmus_tome");
    ref.putLong("format", 4294967297L);
    assertEquals("broken", BookCarrierAdapter.read(managed).state());
    blank.getOrCreateTag().putString("litmus_tome", "bad");
    assertEquals("broken", BookCarrierAdapter.read(blank).state());
  }
}
