package dev.litmus.tome.core;

import static dev.litmus.tome.core.Book.*;

import java.time.Instant;
import java.util.*;

public interface BookService {
  sealed interface Mutation permits Rename, Sign, Write, Copy, Outline {}

  record Outline(String op, UUID node, UUID parent, int index, String title, String summary)
      implements Mutation {}

  record Rename(String title) implements Mutation {}

  record Sign(String title) implements Mutation {}

  record Write(UUID section, String text, boolean append, String title, String summary)
      implements Mutation {}

  record Copy(boolean asDraft) implements Mutation {
    public Copy() {
      this(false);
    }
  }

  record Change(
      UUID operation,
      UUID actor,
      String name,
      UUID source,
      long version,
      Book draft,
      Mutation action) {
    public Change {
      Objects.requireNonNull(operation);
      Objects.requireNonNull(actor);
      Objects.requireNonNull(action);
    }

    public Book apply(Book current) {
      if (current.version() != version) throw new Failure("BOOK_VERSION_CONFLICT");
      if (current.owner() != null) {
        if (!current.owner().equals(actor)) throw new Failure("BOOK_ACCESS_LOST");
        if (action instanceof Sign || action instanceof Copy) throw new Failure("BOOK_READONLY");
      }
      if (action instanceof Copy copy) {
        if (source == null) throw new Failure("BOOK_NOT_MANAGED");
        return current.copy(copy.asDraft);
      }
      if (current.signature() != null) throw new Failure("BOOK_READONLY");
      if (action instanceof Outline o) current = OutlineEditor.apply(current, o);
      if (action instanceof Write w)
        current = current.write(w.section, w.text, w.append, w.title, w.summary);
      String title = current.title();
      Signature sig = null;
      if (action instanceof Rename r) title = r.title;
      if (action instanceof Sign sign) {
        if (sign.title != null) title = sign.title;
        sig =
            new Signature(
                actor, name, Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
      }
      return new Book(
          source == null ? UUID.randomUUID() : source,
          version + 1,
          title,
          sig,
          current.parts(),
          current.owner());
    }
  }

  record Result(UUID id, long version, boolean replay, Book book) {}

  Book read(UUID id, long expected);

  Result save(Change change);

  Result receipt(UUID operation, UUID actor);
}
