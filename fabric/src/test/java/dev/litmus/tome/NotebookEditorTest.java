package dev.litmus.tome;

import static org.junit.jupiter.api.Assertions.*;

import dev.litmus.tome.net.Wire.Info;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotebookEditorTest {
  @Test
  void editorModes() {
    var note = new EditorModel(UUID.randomUUID(), 1, false, true, () -> {});
    var item = new EditorModel(UUID.randomUUID(), 1, false, false, () -> {});
    var desk = new EditorModel(UUID.randomUUID(), 1, true, false, () -> {});
    note.info = item.info = desk.info = new Info(UUID.randomUUID(), "T", "editable", 30);
    assertTrue(note.editable());
    assertFalse(note.itemActions());
    assertEquals(500000, note.limit());
    note.info = new Info(UUID.randomUUID(), "Notebook", "editable", 500000);
    note.draft.load(UUID.randomUUID(), "a");
    note.draft.edit("😀");
    assertEquals(note.limit(), note.count());
    note.draft.edit("😀b");
    assertEquals(note.limit() + 1, note.count());
    assertTrue(item.editable());
    assertTrue(item.itemActions());
    assertEquals(50000, item.limit());
    assertFalse(desk.editable());
    assertFalse(desk.itemActions());
  }
}
