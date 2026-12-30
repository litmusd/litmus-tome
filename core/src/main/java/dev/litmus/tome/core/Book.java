package dev.litmus.tome.core;

import static java.util.UUID.randomUUID;

import java.time.Instant;
import java.util.*;

public record Book(
    UUID id,
    long version,
    String title,
    Signature signature,
    List<Part> parts,
    UUID owner,
    int count) {
  public Book(
      UUID id, long version, String title, Signature signature, List<Part> parts, UUID owner) {
    this(id, version, title, signature, parts, owner, 0);
  }

  public static final int NOTEBOOK_LIMIT = 500000, ITEM_LIMIT = 50000;

  public Book(UUID id, long version, String title, Signature signature, List<Part> parts) {
    this(id, version, title, signature, parts, null);
  }

  public record Signature(UUID actor, String name, Instant time) {}

  public record Part(UUID id, String title, List<Chapter> chapters) {
    public Part {
      chapters = List.copyOf(chapters);
    }
  }

  public record Chapter(UUID id, String title, String summary, List<Section> sections) {
    public Chapter {
      sections = List.copyOf(sections);
    }
  }

  public record Section(UUID id, String title, String summary, String text) {}

  public static class Failure extends RuntimeException {
    public Failure(String code) {
      super(code);
    }
  }

  public static int chars(String s) {
    return s.codePointCount(0, s.length());
  }

  private static void require(boolean condition) {
    if (!condition) throw new Failure("BOOK_CAPACITY_EXCEEDED");
  }

  private static int length(String s, int max) {
    int n = chars(s);
    require(
        n <= max
            && s.indexOf(0) < 0
            && java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(s));
    return n;
  }

  public Book {
    parts = List.copyOf(parts);
    // Derived once from the immutable tree, never trust a caller-provided total.
    count = measure(title, parts, owner);
  }

  private static int measure(String title, List<Part> parts, UUID owner) {
    int total = length(title, 64), chapters = 0, sections = 0;
    var ids = new HashSet<UUID>();
    ids.add(null);
    require(parts.size() <= 16);
    for (var p : parts) {
      require(ids.add(p.id) && p.chapters.size() <= 25 && (chapters += p.chapters.size()) <= 100);
      total += length(p.title, 64);
      for (var c : p.chapters) {
        require(ids.add(c.id) && c.sections.size() <= 50 && (sections += c.sections.size()) <= 300);
        total += length(c.title, 64) + length(c.summary, 160);
        for (var s : c.sections) {
          require(ids.add(s.id));
          total += length(s.title, 64) + length(s.summary, 160) + length(s.text, 5000);
          require(s.text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 24576);
        }
      }
    }
    require(total <= (owner == null ? ITEM_LIMIT : NOTEBOOK_LIMIT));
    return total;
  }

  public static Book draft() {
    var section = new Section(randomUUID(), "Section 1", "", "");
    var chapter = new Chapter(randomUUID(), "Chapter 1", "", List.of(section));
    return new Book(
        null, 0, "Untitled", null, List.of(new Part(randomUUID(), "Body", List.of(chapter))));
  }

  public Section section(UUID key) {
    return parts.stream()
        .flatMap(p -> p.chapters.stream())
        .flatMap(c -> c.sections.stream())
        .filter(s -> s.id.equals(key))
        .findFirst()
        .orElseThrow(() -> new Failure("BOOK_NOT_FOUND"));
  }

  private List<Part> transform(boolean copy, java.util.function.UnaryOperator<Section> change) {
    var result = new ArrayList<Part>();
    for (var p : parts) {
      var chapters = new ArrayList<Chapter>();
      for (var c : p.chapters)
        chapters.add(
            new Chapter(
                copy ? randomUUID() : c.id,
                c.title,
                c.summary,
                c.sections.stream().map(change).toList()));
      result.add(new Part(copy ? randomUUID() : p.id, p.title, chapters));
    }
    return result;
  }

  public Book copy(boolean draft) {
    if (owner != null) throw new Failure("BOOK_READONLY");
    return new Book(
        randomUUID(),
        1,
        title,
        draft ? null : signature,
        transform(true, s -> new Section(randomUUID(), s.title, s.summary, s.text)));
  }

  public Book write(UUID key, String body, boolean append, String heading, String summary) {
    var old = section(key);
    var updated =
        new Section(
            key,
            heading == null ? old.title : heading,
            summary == null ? old.summary : summary,
            append ? old.text + body : body);
    return new Book(
        id, version, title, signature, transform(false, s -> s == old ? updated : s), owner);
  }
}
