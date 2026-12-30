package dev.litmus.tome.net;

import static dev.litmus.tome.api.TomeApi.*;

import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public final class Wire {
  public static final ResourceLocation CHANNEL = new ResourceLocation("litmus_tome", "editor");

  public enum Action {
    INFO,
    LIST,
    READ,
    WRITE,
    RENAME,
    OUTLINE,
    SIGN,
    COPY,
    OFFER
  }

  public record Info(UUID book, String title, String state, int count) {}

  private static FriendlyByteBuf start(UUID token, UUID op) {
    var b = new FriendlyByteBuf(Unpooled.buffer());
    b.writeUUID(token);
    b.writeUUID(op);
    return b;
  }

  private static void id(FriendlyByteBuf b, UUID value) {
    b.writeBoolean(value != null);
    if (value != null) b.writeUUID(value);
  }

  private static UUID id(FriendlyByteBuf b) {
    return b.readBoolean() ? b.readUUID() : null;
  }

  private static FriendlyByteBuf bounded(FriendlyByteBuf b) {
    if (b.readableBytes() >= 32768) throw new IllegalArgumentException("payload too large");
    return b;
  }

  private static <T> T finish(FriendlyByteBuf b, T value) {
    if (b.isReadable()) throw new IllegalArgumentException("trailing bytes");
    return value;
  }

  public record Request(
      UUID token,
      UUID operation,
      long version,
      Action action,
      UUID node,
      UUID parent,
      int index,
      String title,
      String summary,
      String value) {
    public FriendlyByteBuf encode() {
      var b = start(token, operation);
      b.writeLong(version);
      b.writeEnum(action);
      id(b, node);
      id(b, parent);
      b.writeInt(index);
      b.writeUtf(title, 128);
      b.writeUtf(summary, 320);
      b.writeUtf(value, 10000);
      return bounded(b);
    }
  }

  private static String strict(FriendlyByteBuf b, int limit) {
    int bytes = b.readVarInt();
    if (bytes < 0 || bytes > limit * 3 || bytes > b.readableBytes())
      throw new IllegalArgumentException("invalid byte length");
    try {
      var value =
          java.nio.charset.StandardCharsets.UTF_8
              .newDecoder()
              .decode(b.nioBuffer(b.readerIndex(), bytes));
      b.skipBytes(bytes);
      if (value.length() > limit) throw new IllegalArgumentException("invalid text length");
      return value.toString();
    } catch (java.nio.charset.CharacterCodingException e) {
      throw new IllegalArgumentException("invalid UTF-8", e);
    }
  }

  public static Request request(FriendlyByteBuf b) {
    bounded(b);
    return finish(
        b,
        new Request(
            b.readUUID(),
            b.readUUID(),
            b.readLong(),
            b.readEnum(Action.class),
            id(b),
            id(b),
            b.readInt(),
            strict(b, 128),
            strict(b, 320),
            strict(b, 10000)));
  }

  public record Response(
      UUID token,
      UUID operation,
      String error,
      Info info,
      Directory directory,
      Text text,
      Outcome outcome) {
    public FriendlyByteBuf encode() {
      var b = start(token, operation);
      b.writeUtf(error, 64);
      b.writeBoolean(info != null);
      if (info != null) {
        id(b, info.book());
        b.writeUtf(info.title(), 128);
        b.writeUtf(info.state(), 16);
        b.writeInt(info.count());
      }
      b.writeBoolean(directory != null);
      if (directory != null) {
        b.writeLong(directory.version());
        b.writeInt(directory.page());
        b.writeInt(directory.totalPages());
        b.writeBoolean(directory.hasMore());
        b.writeByte(directory.items().size());
        for (var e : directory.items()) {
          b.writeUUID(e.id());
          b.writeUtf(e.title(), 128);
          b.writeUtf(e.summary(), 320);
          b.writeInt(e.charCount());
        }
      }
      b.writeBoolean(text != null);
      if (text != null) {
        b.writeLong(text.version());
        b.writeUtf(text.content(), 2048);
        b.writeInt(text.offset());
        b.writeInt(text.nextOffset());
        b.writeInt(text.totalChars());
        b.writeBoolean(text.hasMore());
      }
      b.writeBoolean(outcome != null);
      if (outcome != null) {
        b.writeUUID(outcome.bookId());
        b.writeLong(outcome.version());
        b.writeBoolean(outcome.replay());
      }
      return bounded(b);
    }
  }

  public static Response response(FriendlyByteBuf b) {
    bounded(b);
    var token = b.readUUID();
    var operation = b.readUUID();
    var error = b.readUtf(64);
    var info = b.readBoolean() ? new Info(id(b), b.readUtf(128), b.readUtf(16), b.readInt()) : null;
    Directory dir = null;
    if (b.readBoolean()) {
      long version = b.readLong();
      int page = b.readInt(), total = b.readInt();
      boolean more = b.readBoolean();
      int n = b.readUnsignedByte();
      if (n > 10) throw new IllegalArgumentException("directory overflow");
      var entries = new ArrayList<Entry>();
      for (int i = 0; i < n; i++)
        entries.add(new Entry(b.readUUID(), b.readUtf(128), b.readUtf(320), b.readInt()));
      dir = new Directory(version, List.copyOf(entries), page, total, more);
    }
    var text =
        b.readBoolean()
            ? new Text(
                b.readLong(),
                b.readUtf(2048),
                b.readInt(),
                b.readInt(),
                b.readInt(),
                b.readBoolean())
            : null;
    var outcome = b.readBoolean() ? new Outcome(b.readUUID(), b.readLong(), b.readBoolean()) : null;
    return finish(b, new Response(token, operation, error, info, dir, text, outcome));
  }

  public static Response answer(Request r, Object data, String error) {
    return new Response(
        r.token,
        r.operation,
        error == null ? "" : error,
        data instanceof Info i ? i : null,
        data instanceof Directory d ? d : null,
        data instanceof Text t ? t : null,
        data instanceof Outcome o ? o : null);
  }
}
