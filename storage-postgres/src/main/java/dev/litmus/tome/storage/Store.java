package dev.litmus.tome.storage;

import static dev.litmus.tome.core.Book.*;

import com.zaxxer.hikari.*;
import dev.litmus.tome.core.*;
import java.sql.*;
import java.util.*;

public final class Store implements BookService, AutoCloseable {
  public record Config(
      String url, String username, String password, String schema, int pool, int queue) {
    public Config {
      if (!schema.matches("[a-z][a-z0-9_]{0,62}")
          || schema.startsWith("pg_")
          || pool < 1
          || pool > 32
          || queue < 1
          || queue > 4096
          || !url.startsWith("jdbc:postgresql:")) throw new IllegalArgumentException();
    }

    @Override
    public String toString() {
      return "Tome configuration";
    }
  }

  private final HikariDataSource pool;
  private final UUID binding;

  public boolean healthy() {
    return transaction(false, db -> true);
  }

  public Store(Config cfg, UUID world) {
    binding = world;
    var h = new HikariConfig();
    h.setJdbcUrl(cfg.url);
    h.setUsername(cfg.username);
    h.setPassword(cfg.password);
    h.setMaximumPoolSize(cfg.pool);
    h.setSchema(cfg.schema);
    h.setConnectionTimeout(5000);
    h.addDataSourceProperty("socketTimeout", "30");
    h.setInitializationFailTimeout(-1);
    pool = new HikariDataSource(h);
    try (var db = pool.getConnection();
        var st = db.createStatement()) {
      db.setAutoCommit(false);
      st.execute("select pg_advisory_xact_lock(783921582)");
      st.execute("create schema if not exists \"" + cfg.schema + "\"");
      st.execute("set local search_path to \"" + cfg.schema + "\"");
      try (var rs = st.executeQuery("select to_regclass('tome_meta') is null")) {
        rs.next();
        if (rs.getBoolean(1)) {
          try (var stream = Store.class.getResourceAsStream("/V1.sql");
              var migration = db.createStatement()) {
            migration.execute(
                new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
          }
          update(db, "insert into tome_meta values(1,?)", world);
        }
      }
      int schemaVersion;
      try (var rs = st.executeQuery("select schema_version,world_uuid from tome_meta")) {
        if (!rs.next()
            || !Set.of(1, 2).contains(schemaVersion = rs.getInt(1))
            || !world.equals(rs.getObject(2))
            || rs.next()) throw new Failure("BOOK_STORAGE_UNAVAILABLE");
      }
      if (schemaVersion == 1) {
        st.execute(
            "create unique index notebook_owner on books(owner_id) where"
                + " carrier_type='personal_notebook'");
        st.execute("update tome_meta set schema_version=2");
      }
      db.commit();
    } catch (Exception ex) {
      close();
      throw new Failure("BOOK_STORAGE_UNAVAILABLE");
    }
  }

  public void close() {
    pool.close();
  }

  private static void bind(PreparedStatement query, Object... args) throws SQLException {
    for (int i = 0; i < args.length; i++) query.setObject(i + 1, args[i]);
  }

  private static void update(Connection db, String sql, Object... args) throws SQLException {
    try (var q = db.prepareStatement(sql)) {
      bind(q, args);
      q.executeUpdate();
    }
  }

  private interface Transaction<T> {
    T run(Connection db) throws SQLException;
  }

  private <T> T transaction(boolean write, Transaction<T> work) {
    boolean committing = false;
    try (var db = pool.getConnection()) {
      if (!write) {
        db.setReadOnly(true);
        db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
      }
      db.setAutoCommit(false);
      try (var q = db.prepareStatement("select world_uuid from tome_meta where schema_version=2");
          var row = q.executeQuery()) {
        if (!row.next() || !binding.equals(row.getObject(1)))
          throw new Failure("BOOK_STORAGE_UNAVAILABLE");
      }
      T value = work.run(db);
      committing = write;
      db.commit();
      return value;
    } catch (SQLException e) {
      throw new Failure(committing ? "OUTCOME_UNKNOWN" : "BOOK_STORAGE_UNAVAILABLE");
    }
  }

  public Result receipt(UUID op, UUID actor) {
    return receipt(op, actor, null);
  }

  public Result notebookReceipt(UUID op, UUID actor) {
    return receipt(op, actor, actor);
  }

  private Result receipt(UUID op, UUID actor, UUID owner) {
    return transaction(
        true,
        db -> {
          try (var q = db.prepareStatement("select pg_advisory_xact_lock(?)")) {
            bind(q, op.getLeastSignificantBits());
            q.execute();
          }
          return receipt(db, op, actor, owner);
        });
  }

  private Result receipt(Connection db, UUID op, UUID actor, UUID owner) throws SQLException {
    try (var q =
        db.prepareStatement(
            "select actor,book_id,resulting_version,owner_id,carrier_type from operation_receipts"
                + " join books using(book_id) where operation_id=?")) {
      bind(q, op);
      try (var r = q.executeQuery()) {
        if (!r.next()) return null;
        if (!actor.equals(r.getObject(1))
            || !Objects.equals(owner, r.getObject(4))
            || !(owner == null ? "item_book" : "personal_notebook").equals(r.getString(5)))
          throw new Failure("BOOK_ACCESS_LOST");
        return new Result((UUID) r.getObject(2), r.getLong(3), true, null);
      }
    }
  }

  public Book notebook(UUID owner) {
    Objects.requireNonNull(owner);
    return transaction(
        true,
        db -> {
          try (var lock = db.prepareStatement("select pg_advisory_xact_lock(?)")) {
            bind(lock, owner.getMostSignificantBits());
            lock.execute();
          }
          try (var q =
              db.prepareStatement(
                  "select book_id from books where carrier_type='personal_notebook' and owner_id=?"
                      + " for update")) {
            bind(q, owner);
            try (var r = q.executeQuery()) {
              if (r.next()) return load(db, (UUID) r.getObject(1), 0, true, owner);
            }
          }
          var draft = new Book(null, 0, "Notebook", null, Book.draft().parts(), owner);
          var create =
              new Change(UUID.randomUUID(), owner, "", null, 0, draft, new Rename(draft.title()));
          var book = create.apply(draft);
          persist(db, create, book);
          return book;
        });
  }

  public Book readNotebook(UUID owner, UUID id, long expected) {
    Objects.requireNonNull(owner);
    return transaction(false, db -> load(db, id, expected, false, owner));
  }

  public Result saveNotebook(Change change) {
    if (change.source() == null) throw new Failure("BOOK_ACCESS_LOST");
    return save(change, change.actor());
  }

  public Result save(Change change) {
    if (change.draft() != null && change.draft().owner() != null)
      throw new Failure("BOOK_ACCESS_LOST");
    return save(change, null);
  }

  private Result save(Change change, UUID owner) {
    return transaction(
        true,
        db -> {
          try (var q = db.prepareStatement("select pg_advisory_xact_lock(?)")) {
            bind(q, change.operation().getLeastSignificantBits());
            q.execute();
          }
          var old = receipt(db, change.operation(), change.actor(), owner);
          if (old != null) {
            if (owner != null && !old.id().equals(change.source()))
              throw new Failure("BOOK_ACCESS_LOST");
            return old;
          }
          var base =
              change.source() == null
                  ? change.draft()
                  : load(db, change.source(), change.version(), true, owner);
          var next = change.apply(base);
          persist(db, change, next);
          update(
              db,
              "insert into operation_receipts(operation_id,actor,book_id,resulting_version,outcome)"
                  + " values(?,?,?,?,'SUCCEEDED')",
              change.operation(),
              change.actor(),
              next.id(),
              next.version());
          return new Result(next.id(), next.version(), false, next);
        });
  }

  public Book read(UUID id, long expected) {
    return transaction(false, db -> load(db, id, expected, false, null));
  }

  private Book load(Connection db, UUID id, long expected, boolean lock, UUID owner)
      throws SQLException {
    try (var q =
        db.prepareStatement(
            "select version,title,signed_by_id,author_name,signed_at,state from books where"
                + " book_id=? and carrier_type=? and owner_id is not distinct from ?"
                + (lock ? " for update" : ""))) {
      bind(q, id, owner == null ? "item_book" : "personal_notebook", owner);
      try (var r = q.executeQuery()) {
        if (!r.next()) throw new Failure("BOOK_NOT_FOUND");
        long version = r.getLong(1);
        if (expected != 0 && expected != version) throw new Failure("BOOK_VERSION_CONFLICT");
        Signature sig =
            "signed".equals(r.getString(6))
                ? new Signature(
                    (UUID) r.getObject(3), r.getString(4), r.getTimestamp(5).toInstant())
                : null;
        return new Book(id, version, r.getString(2), sig, tree(db, id), owner);
      }
    }
  }

  private List<Part> tree(Connection db, UUID id) throws SQLException {
    var sections = new HashMap<UUID, List<Section>>();
    var chapters = new HashMap<UUID, List<Chapter>>();
    var parts = new ArrayList<Part>();
    try (var q =
        db.prepareStatement(
            "select chapter_id,section_id,title,summary,content from book_sections where book_id=?"
                + " order by seq")) {
      bind(q, id);
      try (var r = q.executeQuery()) {
        while (r.next())
          sections
              .computeIfAbsent((UUID) r.getObject(1), k -> new ArrayList<>())
              .add(
                  new Section(
                      (UUID) r.getObject(2), r.getString(3), r.getString(4), r.getString(5)));
      }
    }
    try (var q =
        db.prepareStatement(
            "select part_id,chapter_id,title,summary from book_chapters where book_id=? order by"
                + " seq")) {
      bind(q, id);
      try (var r = q.executeQuery()) {
        while (r.next())
          chapters
              .computeIfAbsent((UUID) r.getObject(1), k -> new ArrayList<>())
              .add(
                  new Chapter(
                      (UUID) r.getObject(2),
                      r.getString(3),
                      r.getString(4),
                      sections.getOrDefault(r.getObject(2), List.of())));
      }
    }
    try (var q =
        db.prepareStatement("select part_id,title from book_parts where book_id=? order by seq")) {
      bind(q, id);
      try (var r = q.executeQuery()) {
        while (r.next())
          parts.add(
              new Part(
                  (UUID) r.getObject(1),
                  r.getString(2),
                  chapters.getOrDefault(r.getObject(1), List.of())));
      }
    }
    return parts;
  }

  private void persist(Connection db, Change change, Book b) throws SQLException {
    boolean copy = change.action() instanceof Copy;
    boolean create = change.source() == null || copy;
    if (create)
      update(
          db,
          "insert into"
              + " books(carrier_type,owner_id,book_id,creation_operation_id,title,state,created_by_id,copied_from_book_id,copied_from_version,version)"
              + " values(?,?,?,?,?,'editable',?,?,?,?)",
          b.owner() == null ? "item_book" : "personal_notebook",
          b.owner(),
          b.id(),
          change.operation(),
          b.title(),
          change.actor(),
          copy ? change.source() : null,
          copy ? change.version() : null,
          b.version());
    int chapters = 0, sections = 0;
    for (var p : b.parts()) {
      chapters += p.chapters().size();
      for (var c : p.chapters()) sections += c.sections().size();
    }
    var sig = b.signature();
    update(
        db,
        """
update books set title=?,state=?,author_name=?,signed_by_type=?,signed_by_id=?,signed_at=?,editor_id=?,
part_count=?,chapter_count=?,section_count=?,total_chars=?,version=?,updated_at=now() where book_id=?
""",
        b.title(),
        sig == null ? "editable" : "signed",
        sig == null ? null : sig.name(),
        sig == null ? null : "player",
        sig == null ? null : sig.actor(),
        sig == null ? null : Timestamp.from(sig.time()),
        change.actor(),
        b.parts().size(),
        chapters,
        sections,
        b.count(),
        b.version(),
        b.id());
    var timestamps = new HashMap<UUID, Timestamp>();
    // Rebuild only this locked tree to avoid transient sibling sequence collisions.
    if (!create && change.action() instanceof Outline) {
      try (var q =
          db.prepareStatement("select section_id,updated_at from book_sections where book_id=?")) {
        bind(q, b.id());
        try (var rows = q.executeQuery()) {
          while (rows.next()) timestamps.put((UUID) rows.getObject(1), rows.getTimestamp(2));
        }
      }
      var edit = (Outline) change.action();
      if (edit.op().equals("UPDATE_NODE")) timestamps.remove(edit.node());
      update(db, "delete from book_parts where book_id=?", b.id());
      create = true;
    }
    if (!create) {
      if (change.action() instanceof Write w) {
        var s = b.section(w.section());
        update(
            db,
            "update book_sections set title=?,summary=?,content=?,updated_at=now() where book_id=?"
                + " and section_id=?",
            s.title(),
            s.summary(),
            s.text(),
            b.id(),
            s.id());
      }
      return;
    }
    try (var parts = db.prepareStatement("insert into book_parts values(?,?,?,?)");
        var ch = db.prepareStatement("insert into book_chapters values(?,?,?,?,?,?)");
        var sec =
            db.prepareStatement(
                "insert into book_sections values(?,?,?,?,?,?,?,coalesce(?,now()))")) {
      int i = 0;
      for (var p : b.parts()) {
        bind(parts, p.id(), b.id(), i++, p.title());
        parts.addBatch();
        int j = 0;
        for (var c : p.chapters()) {
          bind(ch, c.id(), b.id(), p.id(), j++, c.title(), c.summary());
          ch.addBatch();
          int k = 0;
          for (var s : c.sections()) {
            bind(
                sec,
                s.id(),
                b.id(),
                c.id(),
                k++,
                s.title(),
                s.summary(),
                s.text(),
                timestamps.get(s.id()));
            sec.addBatch();
          }
        }
      }
      parts.executeBatch();
      ch.executeBatch();
      sec.executeBatch();
    }
  }
}
