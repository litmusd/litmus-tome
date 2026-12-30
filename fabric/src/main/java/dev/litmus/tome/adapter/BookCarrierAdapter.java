package dev.litmus.tome.adapter;

import java.util.UUID;
import net.minecraft.nbt.*;
import net.minecraft.world.item.*;

public final class BookCarrierAdapter {
  public record Header(UUID id, String title, String author, String state) {}

  public static boolean marked(ItemStack stack) {
    return stack.hasTag() && stack.getTag().contains("litmus_tome");
  }

  public static Header read(ItemStack stack) {
    if (!stack.is(Items.WRITABLE_BOOK) && !stack.is(Items.WRITTEN_BOOK)) return null;
    if (!marked(stack))
      return new Header(
          null,
          "",
          "",
          stack.is(Items.WRITABLE_BOOK)
                  && (!stack.hasTag()
                      || !stack.getTag().contains("pages")
                      || stack.getTag().get("pages") instanceof ListTag list && list.isEmpty())
              ? "blank"
              : "legacy");
    var tag = stack.getTag().getCompound("litmus_tome");
    String id = tag.getString("book_id");
    try {
      if (tag.contains("format", Tag.TAG_INT)
          && java.util.Set.of("editable", "signed").contains(tag.getString("state"))
          && tag.getString("title").length() <= 128
          && tag.getString("author").length() <= 128
          && tag.getInt("format") == 1
          && UUID.fromString(id).toString().equalsIgnoreCase(id))
        return new Header(
            UUID.fromString(id),
            tag.getString("title"),
            tag.getString("author"),
            tag.getString("state"));
    } catch (IllegalArgumentException ignored) {
    }
    return new Header(null, "", "", "broken");
  }

  public static ItemStack project(
      ItemStack old, UUID id, String title, String author, boolean signed) {
    var stack = new ItemStack(signed ? Items.WRITTEN_BOOK : Items.WRITABLE_BOOK);
    var tag = stack.getOrCreateTag();
    if (old.getTagElement("display") != null)
      tag.put("display", old.getTagElement("display").copy());
    var ref = new CompoundTag();
    ref.putInt("format", 1);
    ref.putString("book_id", id.toString());
    ref.putString("title", title);
    ref.putString("author", author);
    ref.putString("state", signed ? "signed" : "editable");
    tag.put("litmus_tome", ref);
    if (signed) {
      tag.putString("title", "Tome");
      tag.putString("author", author);
      tag.putBoolean("resolved", true);
      var pages = new ListTag();
      pages.add(StringTag.valueOf("\"Tome\""));
      tag.put("pages", pages);
    }
    return stack;
  }
}
