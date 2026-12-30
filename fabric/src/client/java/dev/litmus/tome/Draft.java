package dev.litmus.tome;

import java.util.*;

final class Draft {
  record Pending(UUID id, String body) {}

  UUID id;
  String body = "", saved = "";
  boolean saving;

  void load(UUID key, String value) {
    if (saving || dirty()) throw new IllegalStateException();
    id = key;
    saved = body = value;
  }

  boolean dirty() {
    return !body.equals(saved);
  }

  int size() {
    return body.codePointCount(0, body.length());
  }

  boolean fits() {
    return size() <= 5000 && java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(body);
  }

  void edit(String value) {
    if (saving) throw new IllegalStateException();
    body = value;
  }

  void discard() {
    edit(saved);
  }

  Pending begin() {
    if (saving || id == null || !fits()) throw new IllegalStateException();
    saving = true;
    return new Pending(id, body);
  }

  void finish(boolean accepted) {
    if (!saving) throw new IllegalStateException();
    if (accepted) saved = body;
    saving = false;
  }
}
