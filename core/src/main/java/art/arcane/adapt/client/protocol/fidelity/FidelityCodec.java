package art.arcane.adapt.client.protocol.fidelity;

import art.arcane.adapt.client.protocol.ClientProtocolException;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Limits and the big-endian reader and writer both fidelity channels share. */
public final class FidelityCodec {
  /** Largest {@code adapt:fx} frame either side accepts. */
  public static final int MAX_FX_BYTES = 262144;
  /** Largest clientbound {@code adapt:motion} frame. */
  public static final int MAX_MOTION_S2C_BYTES = 262144;
  /** Largest serverbound {@code adapt:motion} frame. */
  public static final int MAX_MOTION_C2S_BYTES = 1024;
  /** {@code adapt:fx} bytes one player may receive per server tick before lower priorities drop. */
  public static final int FX_BYTES_PER_TICK = 24576;
  /** Serverbound {@code adapt:motion} frames one player may send per second. */
  public static final int MAX_MOTION_FRAMES_PER_SECOND = 120;
  public static final int MAX_ID_BYTES = 256;
  public static final int MAX_TEXT_BYTES = 1024;
  public static final int MAX_ARGS_BYTES = 4096;
  public static final int MAX_POSITIONS = 8192;
  public static final int MAX_SCALARS = 64;

  private static final int DATA_NONE = 0;
  private static final int DATA_DUST = 1;
  private static final int DATA_TRANSITION = 2;
  private static final int DATA_BLOCK = 3;
  private static final int DATA_COLOR = 4;
  private static final int DATA_POWER = 5;

  private FidelityCodec() {
  }

  /** Whether {@code particle} travels in a frame; item particles carry a live stack and stay vanilla packets. */
  public static boolean encodable(ParticleSpec particle) {
    return particle != null && !(particle.data() instanceof ParticleData.Item);
  }

  /** A block state named by its vanilla string, as a decoded frame carries it. */
  public record WireBlockState(String asString) implements BlockStateRef {
    public WireBlockState {
      if (asString == null || asString.isEmpty()) {
        throw new IllegalArgumentException("Empty block state");
      }
    }

    @Override
    public Id type() {
      int bracket = asString.indexOf('[');
      return Id.parse(bracket < 0 ? asString : asString.substring(0, bracket));
    }

    @Override
    public boolean isAir() {
      Id type = type();
      return type.equals(Id.minecraft("air")) || type.equals(Id.minecraft("cave_air"))
          || type.equals(Id.minecraft("void_air"));
    }

    @Override
    public boolean isSolid() {
      return !isAir();
    }

    @Override
    public String property(String name) {
      return properties().get(name);
    }

    @Override
    public Map<String, String> properties() {
      int bracket = asString.indexOf('[');
      if (bracket < 0 || !asString.endsWith("]")) {
        return Collections.emptyMap();
      }
      Map<String, String> properties = new TreeMap<>();
      for (String pair : asString.substring(bracket + 1, asString.length() - 1).split(",")) {
        int equals = pair.indexOf('=');
        if (equals > 0) {
          properties.put(pair.substring(0, equals), pair.substring(equals + 1));
        }
      }
      return Collections.unmodifiableMap(properties);
    }

    @Override
    public BlockStateRef with(String name, String value) {
      return this;
    }

    @Override
    public int age() {
      return -1;
    }

    @Override
    public int maxAge() {
      return -1;
    }

    @Override
    public Id placementItem() {
      return Id.minecraft("air");
    }

    @Override
    public Id breakSound() {
      return Id.minecraft("block.stone.break");
    }

    @Override
    public boolean isPreferredTool(ItemRef tool) {
      return false;
    }

    @Override
    public boolean isCorrectTool(ItemRef tool) {
      return false;
    }

    @Override
    public Object unwrap() {
      return null;
    }
  }

  static final class Writer {
    private byte[] buffer = new byte[64];
    private int size;
    private final int maxBytes;

    Writer(int maxBytes) {
      this.maxBytes = maxBytes;
    }

    void u8(int value) {
      if (value < 0 || value > 0xFF) {
        throw new IllegalArgumentException("byte out of range: " + value);
      }
      ensure(1);
      buffer[size++] = (byte) value;
    }

    void bool(boolean value) {
      u8(value ? 1 : 0);
    }

    void varInt(int value) {
      if (value < 0) {
        throw new IllegalArgumentException("negative count: " + value);
      }
      int remaining = value;
      while ((remaining & ~0x7F) != 0) {
        u8((remaining & 0x7F) | 0x80);
        remaining >>>= 7;
      }
      u8(remaining);
    }

    void i32(int value) {
      ensure(4);
      buffer[size++] = (byte) (value >>> 24);
      buffer[size++] = (byte) (value >>> 16);
      buffer[size++] = (byte) (value >>> 8);
      buffer[size++] = (byte) value;
    }

    void i64(long value) {
      i32((int) (value >>> 32));
      i32((int) value);
    }

    void f32(float value) {
      if (!Float.isFinite(value)) {
        throw new IllegalArgumentException("non-finite number: " + value);
      }
      i32(Float.floatToIntBits(value));
    }

    void f64(double value) {
      if (!Double.isFinite(value)) {
        throw new IllegalArgumentException("non-finite number: " + value);
      }
      i64(Double.doubleToLongBits(value));
    }

    void string(String value, int maxStringBytes) {
      bytes(value.getBytes(StandardCharsets.UTF_8), maxStringBytes);
    }

    void bytes(byte[] value, int maxValueBytes) {
      if (value.length > maxValueBytes) {
        throw new IllegalArgumentException("field of " + value.length + " bytes exceeds " + maxValueBytes);
      }
      varInt(value.length);
      ensure(value.length);
      System.arraycopy(value, 0, buffer, size, value.length);
      size += value.length;
    }

    void id(Id value) {
      string(value.toString(), MAX_ID_BYTES);
    }

    void optionalId(Id value) {
      bool(value != null);
      if (value != null) {
        id(value);
      }
    }

    void optionalString(String value, int maxStringBytes) {
      bool(value != null);
      if (value != null) {
        string(value, maxStringBytes);
      }
    }

    void vec3(Vec3 value) {
      f64(value.x());
      f64(value.y());
      f64(value.z());
    }

    void blockPos(BlockPos value) {
      i32(value.x());
      i32(value.y());
      i32(value.z());
    }

    void positions(List<BlockPos> values) {
      if (values.size() > MAX_POSITIONS) {
        throw new IllegalArgumentException("list of " + values.size() + " exceeds " + MAX_POSITIONS);
      }
      varInt(values.size());
      for (BlockPos value : values) {
        blockPos(value);
      }
    }

    void particle(ParticleSpec spec) {
      id(spec.type());
      ParticleData data = spec.data();
      if (data instanceof ParticleData.Dust) {
        ParticleData.Dust dust = (ParticleData.Dust) data;
        u8(DATA_DUST);
        i32(dust.color().packed());
        f32(dust.size());
      } else if (data instanceof ParticleData.DustTransition) {
        ParticleData.DustTransition transition = (ParticleData.DustTransition) data;
        u8(DATA_TRANSITION);
        i32(transition.from().packed());
        i32(transition.to().packed());
        f32(transition.size());
      } else if (data instanceof ParticleData.Block) {
        u8(DATA_BLOCK);
        string(((ParticleData.Block) data).state().asString(), MAX_TEXT_BYTES);
      } else if (data instanceof ParticleData.Color) {
        u8(DATA_COLOR);
        i32(((ParticleData.Color) data).color().packed());
      } else if (data instanceof ParticleData.Power) {
        u8(DATA_POWER);
        f32(((ParticleData.Power) data).value());
      } else if (data instanceof ParticleData.None) {
        u8(DATA_NONE);
      } else {
        throw new IllegalArgumentException("Particle data does not travel in a frame: " + data);
      }
    }

    byte[] finish() {
      if (size > maxBytes) {
        throw new IllegalArgumentException("frame of " + size + " bytes exceeds " + maxBytes);
      }
      return Arrays.copyOf(buffer, size);
    }

    private void ensure(int extra) {
      if (size + extra > maxBytes) {
        throw new IllegalArgumentException("frame exceeds " + maxBytes + " bytes");
      }
      if (size + extra > buffer.length) {
        buffer = Arrays.copyOf(buffer, Math.min(maxBytes, Math.max(buffer.length * 2, size + extra)));
      }
    }
  }

  static final class Reader {
    private final byte[] data;
    private int position;

    Reader(byte[] data, int maxBytes) throws ClientProtocolException {
      if (data == null || data.length == 0) {
        throw new ClientProtocolException("empty frame");
      }
      if (data.length > maxBytes) {
        throw new ClientProtocolException("frame of " + data.length + " bytes exceeds " + maxBytes);
      }
      this.data = data;
    }

    int u8() throws ClientProtocolException {
      require(1);
      return data[position++] & 0xFF;
    }

    boolean bool() throws ClientProtocolException {
      int value = u8();
      if (value > 1) {
        throw new ClientProtocolException("bad boolean " + value);
      }
      return value == 1;
    }

    int varInt() throws ClientProtocolException {
      int value = 0;
      for (int shift = 0; shift < 35; shift += 7) {
        int next = u8();
        value |= (next & 0x7F) << shift;
        if ((next & 0x80) == 0) {
          if (value < 0) {
            throw new ClientProtocolException("negative count");
          }
          return value;
        }
      }
      throw new ClientProtocolException("varint too long");
    }

    int i32() throws ClientProtocolException {
      require(4);
      int value = ((data[position] & 0xFF) << 24) | ((data[position + 1] & 0xFF) << 16)
          | ((data[position + 2] & 0xFF) << 8) | (data[position + 3] & 0xFF);
      position += 4;
      return value;
    }

    long i64() throws ClientProtocolException {
      long high = i32() & 0xFFFFFFFFL;
      long low = i32() & 0xFFFFFFFFL;
      return (high << 32) | low;
    }

    float f32() throws ClientProtocolException {
      float value = Float.intBitsToFloat(i32());
      if (!Float.isFinite(value)) {
        throw new ClientProtocolException("non-finite number");
      }
      return value;
    }

    double f64() throws ClientProtocolException {
      double value = Double.longBitsToDouble(i64());
      if (!Double.isFinite(value)) {
        throw new ClientProtocolException("non-finite number");
      }
      return value;
    }

    byte[] bytes(int maxValueBytes) throws ClientProtocolException {
      int length = varInt();
      if (length > maxValueBytes) {
        throw new ClientProtocolException("field of " + length + " bytes exceeds " + maxValueBytes);
      }
      require(length);
      byte[] value = Arrays.copyOfRange(data, position, position + length);
      position += length;
      return value;
    }

    String string(int maxStringBytes) throws ClientProtocolException {
      return new String(bytes(maxStringBytes), StandardCharsets.UTF_8);
    }

    Id id() throws ClientProtocolException {
      String text = string(MAX_ID_BYTES);
      Id parsed = Id.tryParse(text);
      if (parsed == null) {
        throw new ClientProtocolException("bad id " + text);
      }
      return parsed;
    }

    Id optionalId() throws ClientProtocolException {
      return bool() ? id() : null;
    }

    String optionalString(int maxStringBytes) throws ClientProtocolException {
      return bool() ? string(maxStringBytes) : null;
    }

    Vec3 vec3() throws ClientProtocolException {
      return new Vec3(f64(), f64(), f64());
    }

    BlockPos blockPos() throws ClientProtocolException {
      return new BlockPos(i32(), i32(), i32());
    }

    List<BlockPos> positions() throws ClientProtocolException {
      int count = varInt();
      if (count > MAX_POSITIONS) {
        throw new ClientProtocolException("list of " + count + " exceeds " + MAX_POSITIONS);
      }
      List<BlockPos> values = new ArrayList<>(count);
      for (int index = 0; index < count; index++) {
        values.add(blockPos());
      }
      return List.copyOf(values);
    }

    ParticleSpec particle() throws ClientProtocolException {
      Id type = id();
      int tag = u8();
      switch (tag) {
        case DATA_NONE:
          return new ParticleSpec(type, ParticleData.NONE);
        case DATA_DUST:
          return new ParticleSpec(type, new ParticleData.Dust(Rgb.of(i32()), f32()));
        case DATA_TRANSITION:
          return new ParticleSpec(type, new ParticleData.DustTransition(Rgb.of(i32()), Rgb.of(i32()), f32()));
        case DATA_BLOCK:
          try {
            return new ParticleSpec(type, new ParticleData.Block(new WireBlockState(string(MAX_TEXT_BYTES))));
          } catch (IllegalArgumentException exception) {
            throw new ClientProtocolException("bad block state", exception);
          }
        case DATA_COLOR:
          return new ParticleSpec(type, new ParticleData.Color(Rgb.of(i32())));
        case DATA_POWER:
          return new ParticleSpec(type, new ParticleData.Power(f32()));
        default:
          throw new ClientProtocolException("unknown particle data " + tag);
      }
    }

    void end() throws ClientProtocolException {
      if (position != data.length) {
        throw new ClientProtocolException((data.length - position) + " trailing bytes");
      }
    }

    private void require(int count) throws ClientProtocolException {
      if (count < 0 || position + count > data.length) {
        throw new ClientProtocolException("frame ends early");
      }
    }
  }
}
