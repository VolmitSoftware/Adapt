package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The typed parameters of a cue: numbers, flags, vectors, colours, ids, text and entity references under short names.
 * Immutable. The binary form writes entries in name order, so equal bags encode to equal bytes.
 */
@ApiStatus.Experimental
public final class FxArgs {
  /** At most this many entries, and names and text of at most this many characters. */
  public static final int MAX_ENTRIES = 32;
  public static final int MAX_TEXT = 64;
  public static final FxArgs EMPTY = new FxArgs(Collections.emptyMap());

  private static final int TAG_DOUBLE = 1;
  private static final int TAG_INT = 2;
  private static final int TAG_FLAG = 3;
  private static final int TAG_VEC3 = 4;
  private static final int TAG_RGB = 5;
  private static final int TAG_ID = 6;
  private static final int TAG_ENTITY = 7;
  private static final int TAG_TEXT = 8;

  private final Map<String, Object> values;

  private FxArgs(Map<String, Object> values) {
    this.values = values;
  }

  public static Builder builder() {
    return new Builder();
  }

  /** A builder holding every argument of {@code base}; later puts replace them by name. */
  public static Builder builder(FxArgs base) {
    Builder builder = new Builder();
    if (base == null) {
      return builder.refuse("base", "no value, dropped");
    }
    builder.values.putAll(base.values);
    return builder;
  }

  public Set<String> names() {
    return values.keySet();
  }

  public boolean has(String name) {
    return values.containsKey(name);
  }

  public double number(String name, double fallback) {
    Object value = values.get(name);
    if (value instanceof Double) {
      return (Double) value;
    }
    return value instanceof Integer ? (Integer) value : fallback;
  }

  public int integer(String name, int fallback) {
    Object value = values.get(name);
    return value instanceof Integer ? (Integer) value : fallback;
  }

  public boolean flag(String name) {
    return Boolean.TRUE.equals(values.get(name));
  }

  public Vec3 vector(String name, Vec3 fallback) {
    Object value = values.get(name);
    return value instanceof Vec3 ? (Vec3) value : fallback;
  }

  public Rgb color(String name, Rgb fallback) {
    Object value = values.get(name);
    return value instanceof Rgb ? (Rgb) value : fallback;
  }

  public Id id(String name, Id fallback) {
    Object value = values.get(name);
    return value instanceof Id ? (Id) value : fallback;
  }

  /** The unique id of the entity stored under {@code name}, or {@code fallback}. */
  public UUID entity(String name, UUID fallback) {
    Object value = values.get(name);
    return value instanceof UUID ? (UUID) value : fallback;
  }

  public String text(String name, String fallback) {
    Object value = values.get(name);
    return value instanceof String ? (String) value : fallback;
  }

  public byte[] encode() {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeByte(values.size());
      for (Map.Entry<String, Object> entry : values.entrySet()) {
        out.writeUTF(entry.getKey());
        write(out, entry.getValue());
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return bytes.toByteArray();
  }

  /** Reads what {@link #encode()} wrote; throws {@link IllegalArgumentException} for anything else. */
  public static FxArgs decode(byte[] encoded) {
    Objects.requireNonNull(encoded, "encoded");
    Builder builder = new Builder();
    try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(encoded))) {
      int count = in.readUnsignedByte();
      if (count > MAX_ENTRIES) {
        throw new IllegalArgumentException("More than " + MAX_ENTRIES + " cue arguments");
      }
      for (int index = 0; index < count; index++) {
        String name = in.readUTF();
        if (name.isEmpty() || name.length() > MAX_TEXT) {
          throw new IllegalArgumentException("Bad cue argument name: " + name);
        }
        Object value = read(in);
        if (value instanceof String text && text.length() > MAX_TEXT) {
          throw new IllegalArgumentException("Cue text longer than " + MAX_TEXT + ": " + name);
        }
        builder.values.put(name, value);
      }
      if (in.available() != 0) {
        throw new IllegalArgumentException("Trailing bytes after cue arguments");
      }
    } catch (IOException e) {
      throw new IllegalArgumentException("Malformed cue arguments", e);
    }
    return builder.build();
  }

  private static void write(DataOutputStream out, Object value) throws IOException {
    if (value instanceof Double) {
      out.writeByte(TAG_DOUBLE);
      out.writeDouble((Double) value);
    } else if (value instanceof Integer) {
      out.writeByte(TAG_INT);
      out.writeInt((Integer) value);
    } else if (value instanceof Boolean) {
      out.writeByte(TAG_FLAG);
      out.writeBoolean((Boolean) value);
    } else if (value instanceof Vec3) {
      Vec3 vector = (Vec3) value;
      out.writeByte(TAG_VEC3);
      out.writeDouble(vector.x());
      out.writeDouble(vector.y());
      out.writeDouble(vector.z());
    } else if (value instanceof Rgb) {
      out.writeByte(TAG_RGB);
      out.writeInt(((Rgb) value).packed());
    } else if (value instanceof Id) {
      out.writeByte(TAG_ID);
      out.writeUTF(value.toString());
    } else if (value instanceof UUID) {
      UUID entity = (UUID) value;
      out.writeByte(TAG_ENTITY);
      out.writeLong(entity.getMostSignificantBits());
      out.writeLong(entity.getLeastSignificantBits());
    } else {
      out.writeByte(TAG_TEXT);
      out.writeUTF((String) value);
    }
  }

  private static Object read(DataInputStream in) throws IOException {
    int tag = in.readUnsignedByte();
    switch (tag) {
      case TAG_DOUBLE:
        return in.readDouble();
      case TAG_INT:
        return in.readInt();
      case TAG_FLAG:
        return in.readBoolean();
      case TAG_VEC3:
        return new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
      case TAG_RGB:
        return Rgb.of(in.readInt());
      case TAG_ID:
        return Id.parse(in.readUTF());
      case TAG_ENTITY:
        return new UUID(in.readLong(), in.readLong());
      case TAG_TEXT:
        return in.readUTF();
      default:
        throw new IllegalArgumentException("Unknown cue argument tag " + tag);
    }
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof FxArgs && values.equals(((FxArgs) other).values);
  }

  @Override
  public int hashCode() {
    return values.hashCode();
  }

  @Override
  public String toString() {
    return "FxArgs" + values;
  }

  /**
   * Builds the arguments. A put past the limits is a bug in the caller: with assertions on, as in tests, it fails;
   * on a server it is logged and the argument is dropped, or its text cut to {@link #MAX_TEXT}.
   */
  public static final class Builder {
    private final Map<String, Object> values = new TreeMap<>();

    private Builder() {
    }

    public Builder number(String name, double value) {
      return put(name, value);
    }

    public Builder integer(String name, int value) {
      return put(name, value);
    }

    public Builder flag(String name, boolean value) {
      return put(name, value);
    }

    public Builder vector(String name, Vec3 value) {
      return put(name, value);
    }

    public Builder color(String name, Rgb value) {
      return put(name, value);
    }

    public Builder id(String name, Id value) {
      return put(name, value);
    }

    public Builder entity(String name, UUID value) {
      return put(name, value);
    }

    public Builder text(String name, String value) {
      if (value == null || value.length() <= MAX_TEXT) {
        return put(name, value);
      }
      refuse(name, "text longer than " + MAX_TEXT + " characters, cut");
      int end = Character.isHighSurrogate(value.charAt(MAX_TEXT - 1)) ? MAX_TEXT - 1 : MAX_TEXT;
      return put(name, value.substring(0, end));
    }

    private Builder put(String name, Object value) {
      if (name == null || name.isEmpty() || name.length() > MAX_TEXT) {
        return refuse(name, "a name that is empty or longer than " + MAX_TEXT + " characters, dropped");
      }
      if (value == null) {
        return refuse(name, "no value, dropped");
      }
      if (values.size() >= MAX_ENTRIES && !values.containsKey(name)) {
        return refuse(name, "more than " + MAX_ENTRIES + " arguments, dropped");
      }
      values.put(name, value);
      return this;
    }

    private Builder refuse(String name, String problem) {
      String message = "Cue argument " + name + ": " + problem;
      assert false : message;
      Presentation.failed("argument " + name, new IllegalArgumentException(message));
      return this;
    }

    public FxArgs build() {
      return values.isEmpty() ? EMPTY : new FxArgs(Collections.unmodifiableMap(new TreeMap<>(values)));
    }
  }
}
