package dev.litmus.tome.api;

import dev.litmus.tome.runtime.TomeServerRuntime;
import java.util.*;
import java.util.function.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Per-server command port. Invoke on the server thread. Replies may be immediate. */
public interface TomeApi {
  static TomeApi get(MinecraftServer server) {
    return TomeServerRuntime.get(server).api;
  }

  sealed interface Source permits Personal, ContainerSlot, Lectern, Notebook {}

  /** Private notebook of the authenticated player in this world. */
  record Notebook() implements Source {}

  record Personal(int slot) implements Source {}

  record ContainerSlot(int menuId, int slot) implements Source {}

  record Lectern(BlockPos position) implements Source {
    public Lectern {
      position = position.immutable();
    }
  }

  record Header(UUID bookId, String title, String author, String state) {}

  record Entry(UUID id, String title, String summary, int charCount) {}

  record Directory(long version, List<Entry> items, int page, int totalPages, boolean hasMore) {}

  record Opened(UUID session, Header header, long version, int totalChars, Directory parts) {}

  record Text(
      long version, String content, int offset, int nextOffset, int totalChars, boolean hasMore) {}

  record Outcome(UUID bookId, long version, boolean replay) {}

  record Reply<T>(T value, String error) {}

  enum NodeOp {
    CREATE_NODE,
    UPDATE_NODE,
    MOVE_NODE,
    REORDER_SIBLINGS,
    DELETE_NODE
  }

  record Edit(NodeOp op, UUID node, UUID parent, int index, String title, String summary) {}

  void manageOutline(
      ServerPlayer p,
      UUID token,
      long version,
      UUID operation,
      Edit edit,
      Consumer<Reply<Outcome>> done);

  enum Mode {
    REPLACE,
    APPEND
  }

  enum CopyMode {
    PRESERVE,
    AS_DRAFT
  }

  Set<String> capabilities();

  Header readHeader(ItemStack stack);

  AutoCloseable onAccessLost(BiConsumer<ServerPlayer, UUID> callback);

  void openBook(ServerPlayer p, Source source, Consumer<Reply<Opened>> done);

  void closeBook(ServerPlayer p, UUID session);

  void listDirectoryPage(
      ServerPlayer p,
      UUID session,
      long version,
      UUID parent,
      int page,
      int size,
      Consumer<Reply<Directory>> done);

  void enterPart(
      ServerPlayer p, UUID session, long version, UUID part, Consumer<Reply<Directory>> done);

  void enterChapter(
      ServerPlayer p, UUID session, long version, UUID chapter, Consumer<Reply<Directory>> done);

  void readSection(
      ServerPlayer p,
      UUID session,
      long version,
      UUID section,
      int offset,
      int limit,
      Consumer<Reply<Text>> done);

  void renameBook(
      ServerPlayer p,
      UUID session,
      long version,
      UUID operation,
      String title,
      Consumer<Reply<Outcome>> done);

  void signBook(
      ServerPlayer p,
      UUID session,
      long version,
      UUID operation,
      String title,
      Consumer<Reply<Outcome>> done);

  void writeSection(
      ServerPlayer p,
      UUID session,
      long version,
      UUID operation,
      UUID section,
      Mode mode,
      String text,
      String title,
      String summary,
      Consumer<Reply<Outcome>> done);

  void importLegacyBook(
      ServerPlayer player, int slot, UUID operation, Consumer<Reply<Outcome>> done);

  void copyBook(
      ServerPlayer p,
      UUID session,
      long version,
      UUID operation,
      int blankSlot,
      CopyMode mode,
      Consumer<Reply<Outcome>> done);

  void notebookReceipt(ServerPlayer p, UUID operation, Consumer<Reply<Outcome>> done);

  void receipt(ServerPlayer p, UUID operation, Consumer<Reply<Outcome>> done);
}
