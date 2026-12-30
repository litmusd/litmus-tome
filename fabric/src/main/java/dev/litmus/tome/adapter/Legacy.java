package dev.litmus.tome.adapter;

import com.google.gson.*;
import dev.litmus.tome.core.Book;
import dev.litmus.tome.core.Book.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.*;

public final class Legacy {
  public static Book extract(ItemStack stack) {
    var tag = stack.getTag();
    if (tag == null
        || !(tag.get("pages") instanceof ListTag pages)
        || pages.getElementType() != Tag.TAG_STRING) throw new Failure("BOOK_NOT_MANAGED");
    if (pages.size() > 50) throw new Failure("BOOK_CAPACITY_EXCEEDED");
    return parse(
        tag.getString("title"),
        pages.stream().map(Tag::getAsString).toList(),
        stack.is(Items.WRITTEN_BOOK));
  }

  public static Book parse(String title, List<String> pages, boolean rich) {
    if (pages.isEmpty()) throw new Failure("BOOK_NOT_MANAGED");
    List<Section> sections = new ArrayList<>();
    int page = 0;
    var reader = new Legacy();
    for (String raw : pages) {
      page++;
      if (raw.length() > 32767 || page > 50) throw new Failure("BOOK_CAPACITY_EXCEEDED");
      String text = raw;
      if (rich) {
        try {
          var out = new StringBuilder();
          reader.visible(JsonParser.parseString(raw), out, 0);
          text = out.toString();
        } catch (JsonParseException | IllegalStateException ex) {
          throw new Failure("BOOK_NOT_MANAGED");
        }
      }
      int offset = 0, chunk = 0;
      do {
        if (sections.size() >= 50) throw new Failure("BOOK_CAPACITY_EXCEEDED");
        int end =
            text.offsetByCodePoints(
                offset, Math.min(5000, text.codePointCount(offset, text.length())));
        sections.add(
            new Section(
                UUID.randomUUID(),
                "Page " + page + (chunk == 0 ? "" : "." + (chunk + 1)),
                "",
                text.substring(offset, end)));
        offset = end;
        chunk++;
      } while (offset < text.length());
    }
    var chapter = new Chapter(UUID.randomUUID(), "Chapter 1", "", sections);
    return new Book(
        null,
        0,
        title.isBlank() ? "Imported" : title,
        null,
        List.of(new Part(UUID.randomUUID(), "Body", List.of(chapter))));
  }

  // Only traverse visible fields. Never resolve entity selectors, scoreboards or NBT.
  private int remaining = 200000;

  private void spend(int cost) {
    remaining -= cost;
    if (remaining < 0) throw new Failure("BOOK_CAPACITY_EXCEEDED");
  }

  private void visible(JsonElement e, StringBuilder out, int depth) {
    spend(1);
    if (depth > 64 || out.length() > 100000) throw new Failure("BOOK_CAPACITY_EXCEEDED");
    if (e.isJsonPrimitive()) out.append(e.getAsString());
    else if (e.isJsonArray()) for (var child : e.getAsJsonArray()) visible(child, out, depth + 1);
    else if (e.isJsonObject()) {
      var o = e.getAsJsonObject();
      if (o.has("text") && o.get("text").isJsonPrimitive()) out.append(o.get("text").getAsString());
      else if (o.has("keybind") && o.get("keybind").isJsonPrimitive())
        out.append(o.get("keybind").getAsString());
      else if (o.has("translate") && o.get("translate").isJsonPrimitive()) {
        String key = o.get("translate").getAsString();
        String fallback =
            o.has("fallback") && o.get("fallback").isJsonPrimitive()
                ? o.get("fallback").getAsString()
                : key;
        String format = net.minecraft.locale.Language.getInstance().getOrDefault(key, fallback);
        spend(format.length());
        var args =
            o.has("with") && o.get("with").isJsonArray()
                ? o.getAsJsonArray("with")
                : new JsonArray();
        var matcher = java.util.regex.Pattern.compile("%(?:([0-9]{1,6})\\$)?[s%]").matcher(format);
        int pos = 0, index = 0;
        while (matcher.find()) {
          out.append(format, pos, matcher.start());
          if (matcher.group().equals("%%")) out.append('%');
          else {
            int i = matcher.group(1) == null ? index++ : Integer.parseInt(matcher.group(1)) - 1;
            if (i >= 0 && i < args.size()) visible(args.get(i), out, depth + 1);
          }
          pos = matcher.end();
        }
        out.append(format.substring(pos));
      }
      if (o.has("extra") && o.get("extra").isJsonArray()) visible(o.get("extra"), out, depth + 1);
    }
  }
}
