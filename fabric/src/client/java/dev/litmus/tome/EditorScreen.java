package dev.litmus.tome;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.litmus.tome.EditorModel.Row;
import dev.litmus.tome.api.TomeApi.*;
import dev.litmus.tome.net.Wire.Action;
import java.util.*;
import java.util.function.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

final class EditorScreen extends Screen {
  final EditorModel model;
  private final Set<UUID> collapsed = new HashSet<>();
  private UUID selected;
  private int scroll, split;
  private boolean started;
  private MultiLineEditBox body;
  private Button save, copyButton;

  private int blankSlot() {
    return dev.litmus.tome.server.CopyTarget.find(minecraft.player.getInventory());
  }

  private void offer() {
    int slot = blankSlot();
    model.send(Action.OFFER, null, null, slot, "", "", "", r -> copyDialog(r.operation(), slot));
  }

  private void updateCopy() {
    boolean managed = model.info.book() != null;
    boolean available = managed && blankSlot() >= 0;
    copyButton.active = available && !model.busy();
    copyButton.setTooltip(
        available
            ? null
            : Tooltip.create(
                label(!managed ? "Save the book first" : "Requires a blank book and quill")));
  }

  private Runnable modal;
  private String heading;
  private EditBox name, summary;

  private static Component label(String s) {
    return Component.literal(s);
  }

  EditorScreen(UUID token, long version, boolean lectern, boolean notebook, String title) {
    super(label(title));
    model = new EditorModel(token, version, lectern, notebook, this::layout);
  }

  @Override
  public boolean isPauseScreen() {
    return false;
  }

  protected void init() {
    if (!started) {
      started = true;
      model.start();
    } else layout();
  }

  private Button button(String text, int x, int y, int w, boolean enabled, Runnable run) {
    var b =
        addRenderableWidget(
            Button.builder(label(text), ignore -> run.run()).bounds(x, y, w, 18).build());
    b.active = enabled;
    return b;
  }

  private void layout() {
    clearWidgets();
    setFocused(null);
    body = null;
    save = null;
    copyButton = null;
    if (modal != null) {
      modal.run();
      return;
    }
    split = Math.min(210, width / 3);
    var d = model.draft;
    boolean ready = !model.busy() && !model.lost;
    boolean editable = ready && model.editable();
    if (model.row(selected) == null) selected = d.id;
    var row = model.row(selected);
    button("Close", width - 48, 7, 41, !model.busy(), this::onClose);
    if (ready && model.tree.isEmpty() && !model.notice.isEmpty())
      button("Retry", width - 110, height - 39, 65, true, model::start);
    if (model.lectern)
      button(
          "Take Book",
          width - 119,
          7,
          68,
          ready,
          () -> {
            signal(Tome.TAKE);
            onClose();
          });
    if (model.editable()) {
      if (model.itemActions())
        button("Sign", width - 187, 7, 38, editable, () -> guard(() -> editTitle(Action.SIGN)));
      save = button("Save", width - 91, 7, 40, editable && d.dirty(), () -> model.save(() -> {}));
      button("Rename", width - 146, 7, 52, editable, () -> guard(() -> editTitle(Action.RENAME)));
    }
    if (model.lost && d.dirty())
      button(
          "Copy text",
          width - 117,
          7,
          66,
          true,
          () -> minecraft.keyboardHandler.setClipboard(d.body));
    if (model.itemActions() && !model.lost && model.info != null) {
      copyButton = button("Copy", width - 230, 7, 40, false, () -> guard(this::offer));
      updateCopy();
    }
    drawTree(ready);
    int y = height - 59;
    if (model.editable()) {
      button("+ Part", 9, y, 45, editable, () -> guard(() -> create(null, 0)));
      button(
          "+ Chapter",
          56,
          y,
          60,
          editable && row != null,
          () -> guard(() -> create(ancestor(row, 0), 1)));
      button(
          "+ Section",
          118,
          y,
          60,
          editable && row != null && row.depth() >= 1,
          () -> guard(() -> create(ancestor(row, 1), 2)));
      boolean active = editable && row != null;
      button("Edit", 180, y, 33, active, () -> guard(() -> metadata(row)));
      button("^", 215, y, 17, active && row.index() > 0, () -> guard(() -> reorder(row, -1)));
      button(
          "v",
          234,
          y,
          17,
          active && row.index() + 1 < count(row.parent()),
          () -> guard(() -> reorder(row, 1)));
      button("Move", 253, y, 32, active && row.depth() > 0, () -> guard(() -> move(row, 0)));
      button(
          "Del",
          287,
          y,
          25,
          active,
          () ->
              guard(
                  () ->
                      confirm(
                          "Delete " + row.entry().title() + "?",
                          () ->
                              model.outline(
                                  new Edit(NodeOp.DELETE_NODE, row.id(), null, 0, "", "")))));
    }
    if (d.id != null) {
      body =
          addRenderableWidget(
              new MultiLineEditBox(
                  font,
                  split + 8,
                  48,
                  width - split - 18,
                  height - 115,
                  label("Start writing…"),
                  label("Section")));
      body.setValue(d.body);
      body.active = editable;
      body.setValueListener(
          text -> {
            if (!model.busy() && model.editable()) {
              d.edit(text);
              if (save != null) save.active = d.dirty();
            }
          });
    }
  }

  private void copyDialog(UUID offer, int slot) {
    popup(
        "Copy to " + (slot == 40 ? "offhand" : "inventory slot " + (slot + 1)),
        () -> {
          button("Preserve", width / 2 - 132, height / 2, 74, true, () -> copy(offer, 0));
          button("Copy as draft", width / 2 - 55, height / 2, 103, true, () -> copy(offer, 1));
          button("Cancel", width / 2 + 51, height / 2, 78, true, this::cancel);
        });
  }

  private void copy(UUID offer, int mode) {
    modal = null;
    model.send(Action.COPY, offer, null, mode, "", "", "", r -> model.notice = "Copied");
  }

  private Row ancestor(Row row, int depth) {
    while (row.depth() > depth) row = model.row(row.parent());
    return row;
  }

  private int count(UUID parent) {
    return (int) model.tree.stream().filter(r -> Objects.equals(r.parent(), parent)).count();
  }

  private boolean visible(Row row) {
    while (row.parent() != null) {
      if (collapsed.contains(row.parent())) return false;
      row = model.row(row.parent());
    }
    return true;
  }

  private void drawTree(boolean ready) {
    var rows = model.tree.stream().filter(this::visible).toList();
    int slots = (height - 115) / 19;
    scroll = Math.max(0, Math.min(scroll, rows.size() - slots));
    for (int i = scroll; i < Math.min(rows.size(), scroll + slots); i++) {
      var r = rows.get(i);
      int indent = r.depth() * 6;
      String icon = r.depth() == 2 ? "" : collapsed.contains(r.id()) ? "+ " : "- ";
      String text = icon + font.plainSubstrByWidth(r.entry().title(), split - indent - 36);
      var b =
          button(
              (r.id().equals(selected) ? "> " : "") + text,
              9 + indent,
              48 + (i - scroll) * 19,
              split - 12 - indent,
              ready,
              () -> {
                if (r.depth() < 2) {
                  selected = r.id();
                  if (!collapsed.add(r.id())) collapsed.remove(r.id());
                  layout();
                } else if (!r.id().equals(model.draft.id))
                  guard(
                      () -> {
                        model.read(r.id(), () -> selected = r.id());
                      });
                else {
                  selected = r.id();
                  layout();
                }
              });
      b.setTooltip(Tooltip.create(label(r.entry().title() + "\n" + r.entry().summary())));
    }
  }

  @Override
  public boolean mouseScrolled(double x, double y, double amount) {
    if (modal == null && x < split) {
      scroll -= Math.signum(amount);
      layout();
      return true;
    }
    return super.mouseScrolled(x, y, amount);
  }

  private void create(Row parent, int depth) {
    UUID id = parent == null ? null : parent.id();
    form(
        "New " + List.of("part", "chapter", "section").get(depth),
        "",
        depth == 0 ? null : "",
        (t, s) -> {
          collapsed.remove(id);
          model.outline(new Edit(NodeOp.CREATE_NODE, null, id, count(id), t, s));
        });
  }

  private void metadata(Row r) {
    form(
        "Edit heading",
        r.entry().title(),
        r.depth() == 0 ? null : r.entry().summary(),
        (t, s) -> model.outline(new Edit(NodeOp.UPDATE_NODE, r.id(), null, 0, t, s)));
  }

  private void editTitle(Action action) {
    form(
        action == Action.SIGN ? "Sign permanently" : "Rename book",
        model.info.title(),
        null,
        (t, s) -> model.title(action, t));
  }

  private void reorder(Row row, int delta) {
    model.outline(
        new Edit(NodeOp.REORDER_SIBLINGS, row.id(), row.parent(), row.index() + delta, "", ""));
  }

  private void move(Row r, int offset) {
    var choices =
        model.tree.stream()
            .filter(n -> n.depth() == r.depth() - 1 && !n.id().equals(r.parent()))
            .toList();
    popup(
        choices.isEmpty() ? "Create another parent first" : "Move to…",
        () -> {
          for (int i = offset; i < Math.min(offset + 5, choices.size()); i++) {
            var dest = choices.get(i);
            button(
                font.plainSubstrByWidth(dest.entry().title(), 210),
                width / 2 - 112,
                height / 2 - 54 + (i - offset) * 20,
                224,
                true,
                () -> {
                  modal = null;
                  collapsed.remove(dest.id());
                  model.outline(
                      new Edit(NodeOp.MOVE_NODE, r.id(), dest.id(), count(dest.id()), "", ""));
                });
          }
          button("<", width / 2 - 105, height / 2 + 52, 30, offset > 0, () -> move(r, offset - 5));
          button("Cancel", width / 2 - 40, height / 2 + 52, 80, true, this::cancel);
          button(
              ">",
              width / 2 + 75,
              height / 2 + 52,
              30,
              offset + 5 < choices.size(),
              () -> move(r, offset + 5));
        });
  }

  private void popup(String title, Runnable draw) {
    heading = title;
    modal = draw;
    layout();
  }

  private void cancel() {
    modal = null;
    layout();
  }

  private EditBox field(int y, String text, int max) {
    var box = addRenderableWidget(new EditBox(font, width / 2 - 115, y, 230, 18, label("Text")));
    box.setMaxLength(max);
    box.setValue(text);
    return box;
  }

  private void form(
      String title, String initial, String detail, BiConsumer<String, String> submit) {
    name = null;
    summary = null;
    popup(
        title,
        () -> {
          name = field(height / 2 - 43, name == null ? initial : name.getValue(), 128);
          setInitialFocus(name);
          summary =
              detail == null
                  ? null
                  : field(height / 2 - 5, summary == null ? detail : summary.getValue(), 320);
          if (summary != null) summary.setHint(label("Summary"));
          button(
              "Apply",
              width / 2 - 100,
              height / 2 + 30,
              95,
              true,
              () -> {
                if (name.getValue().isBlank()
                    || name.getValue().codePointCount(0, name.getValue().length()) > 64) {
                  heading = "Title must be 1–64 characters";
                  return;
                }
                String s = summary == null ? "" : summary.getValue();
                if (s.codePointCount(0, s.length()) > 160) {
                  heading = "Summary exceeds 160 characters";
                  return;
                }
                modal = null;
                submit.accept(name.getValue(), s);
              });
          button("Cancel", width / 2 + 5, height / 2 + 30, 95, true, this::cancel);
        });
  }

  private void confirm(String question, Runnable yes) {
    popup(
        question,
        () -> {
          button(
              "Confirm",
              width / 2 - 91,
              height / 2,
              88,
              true,
              () -> {
                modal = null;
                yes.run();
              });
          button("Cancel", width / 2 + 3, height / 2, 88, true, this::cancel);
        });
  }

  private void guard(Runnable next) {
    if (!model.draft.dirty()) {
      next.run();
      return;
    }
    popup(
        "Unsaved section",
        () -> {
          button(
              "Save & continue",
              width / 2 - 135,
              height / 2,
              108,
              model.editable(),
              () -> {
                modal = null;
                model.save(next);
              });
          button(
              "Discard",
              width / 2 - 22,
              height / 2,
              74,
              true,
              () -> {
                model.draft.discard();
                modal = null;
                next.run();
              });
          button("Cancel", width / 2 + 57, height / 2, 78, true, this::cancel);
        });
  }

  public void onClose() {
    if (modal != null) cancel();
    else if (!model.busy()) guard(super::onClose);
  }

  private void signal(net.minecraft.resources.ResourceLocation channel) {
    var b = PacketByteBufs.create();
    b.writeUUID(model.token);
    ClientPlayNetworking.send(channel, b);
  }

  public void removed() {
    if (minecraft.getConnection() != null) signal(Tome.CLOSE);
  }

  void accessLost() {
    modal = null;
    model.failed("BOOK_ACCESS_LOST");
    if (!model.draft.dirty()) super.onClose();
  }

  public boolean keyPressed(int key, int scan, int mods) {
    if (key == GLFW.GLFW_KEY_S && hasControlDown() && modal == null && model.draft.dirty()) {
      model.save(() -> {});
      return true;
    }
    return super.keyPressed(key, scan, mods);
  }

  public void tick() {
    if (body != null) body.tick();
    if (copyButton != null) updateCopy();
  }

  private void text(PoseStack pose, String s, int x, int y, int w, int color) {
    drawString(pose, font, font.plainSubstrByWidth(s, w), x, y, color);
  }

  public void render(PoseStack pose, int x, int y, float delta) {
    renderBackground(pose);
    fill(pose, 4, 3, width - 4, height - 4, 0xf3172027);
    if (modal != null) text(pose, heading, width / 2 - 115, height / 2 - 76, 230, 0xffd998);
    else {
      var d = model.draft;
      var info = model.info;
      text(
          pose,
          info == null ? title.getString() : info.title(),
          11,
          12,
          width - (model.itemActions() ? 245 : 160),
          0xffdd97);
      text(
          pose,
          info == null
              ? "Loading…"
              : model.notebook ? "NOTEBOOK" : info.state().toUpperCase(Locale.ROOT),
          11,
          33,
          split - 10,
          0x9ad6c1);
      var section = model.row(d.id);
      text(
          pose,
          section == null ? "Select a section" : section.entry().title() + (d.dirty() ? " *" : ""),
          split + 8,
          33,
          width - split - 15,
          0xffffff);
      text(pose, model.busy() ? "Working…" : model.notice, 11, height - 32, width - 22, 0xffda95);
      int count = model.count();
      text(
          pose,
          (model.notebook ? "Notes " : "Book ")
              + count
              + " / "
              + model.limit()
              + "    Section "
              + d.size()
              + " / 5000",
          11,
          height - 17,
          width - 22,
          count > model.limit() || d.size() > 5000 ? 0xff7766 : 0xaecacf);
    }
    super.render(pose, x, y, delta);
  }
}
