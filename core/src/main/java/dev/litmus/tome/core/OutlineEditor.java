package dev.litmus.tome.core;

import static dev.litmus.tome.core.Book.*;

import dev.litmus.tome.core.BookService.Outline;
import java.util.*;

/** A private mutable working tree. Only the validated immutable result escapes. */
final class OutlineEditor {
  private static final class Node {
    final UUID id;
    final int depth;
    final String body;
    String title, summary;
    final List<Node> children = new ArrayList<>();

    Node(UUID id, int depth, String title, String summary, String body) {
      this.id = id;
      this.depth = depth;
      this.title = title;
      this.summary = summary;
      this.body = body;
    }

    Node add(UUID id, String title, String summary, String body) {
      Node child = new Node(id, depth + 1, title, summary, body);
      children.add(child);
      return child;
    }

    Part part() {
      return new Part(id, title, children.stream().map(Node::chapter).toList());
    }

    Chapter chapter() {
      return new Chapter(
          id,
          title,
          summary,
          children.stream().map(n -> new Section(n.id, n.title, n.summary, n.body)).toList());
    }

    Node find(UUID key) {
      if (Objects.equals(id, key)) return this;
      for (var n : children) {
        var hit = n.find(key);
        if (hit != null) return hit;
      }
      return null;
    }

    boolean remove(Node node) {
      if (children.remove(node)) return true;
      for (var n : children) if (n.remove(node)) return true;
      return false;
    }
  }

  static Book apply(Book b, Outline op) {
    var root = new Node(null, 0, "", "", "");
    for (var p : b.parts()) {
      var part = root.add(p.id(), p.title(), "", "");
      for (var c : p.chapters()) {
        var ch = part.add(c.id(), c.title(), c.summary(), "");
        for (var s : c.sections()) ch.add(s.id(), s.title(), s.summary(), s.text());
      }
    }
    var node = root.find(op.node());
    var parent = root.find(op.parent());
    boolean create = "CREATE_NODE".equals(op.op());
    if (!create && (node == null || node == root)) throw new Failure("BOOK_NOT_FOUND");
    switch (op.op()) {
      case "DELETE_NODE" -> {
        if (!node.children.isEmpty()) throw new Failure("BOOK_NODE_NOT_EMPTY");
        root.remove(node);
      }
      case "UPDATE_NODE" -> {
        if (op.title() != null) node.title = op.title();
        if (op.summary() != null) node.summary = op.summary();
      }
      case "CREATE_NODE", "MOVE_NODE", "REORDER_SIBLINGS" -> {
        if (parent == null || parent.depth >= 3) throw new Failure("BOOK_NOT_FOUND");
        if (create)
          node =
              new Node(
                  UUID.randomUUID(),
                  parent.depth + 1,
                  Objects.requireNonNullElse(op.title(), ""),
                  Objects.requireNonNullElse(op.summary(), ""),
                  "");
        else {
          if (node.depth != parent.depth + 1
              || ("REORDER_SIBLINGS".equals(op.op()) && !parent.children.contains(node)))
            throw new Failure("BOOK_NOT_FOUND");
          root.remove(node);
        }
        if (op.index() < 0 || op.index() > parent.children.size())
          throw new Failure("BOOK_NOT_FOUND");
        parent.children.add(op.index(), node);
      }
      default -> throw new Failure("BOOK_NOT_FOUND");
    }
    if (node.depth == 1 && !node.summary.isEmpty()) throw new Failure("BOOK_CAPACITY_EXCEEDED");
    return new Book(
        b.id(),
        b.version(),
        b.title(),
        b.signature(),
        root.children.stream().map(Node::part).toList(),
        b.owner());
  }
}
