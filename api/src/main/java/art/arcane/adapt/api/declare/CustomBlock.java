package art.arcane.adapt.api.declare;

import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.platform.data.DataCodec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A block of Adapt's own with a vanilla stand-in. Where the platform reports {@code REGISTERED_CONTENT} the
 * definition places and recognises the registered block. Elsewhere it only names the fallback: {@link Definition#place}
 * and the data calls report false or empty, and content keeps its existing placement code.
 */
@ApiStatus.Experimental
public final class CustomBlock {
  /** No data. */
  public enum Plain {
    INSTANCE
  }

  private CustomBlock() {
  }

  public static Builder<Plain> builder(Id id, Id fallbackBlock) {
    return new Builder<>(id, fallbackBlock, null, Plain.INSTANCE);
  }

  public static <D> Builder<D> builder(Id id, Id fallbackBlock, DataCodec<D> codec, D defaultData) {
    return new Builder<>(id, fallbackBlock, Objects.requireNonNull(codec, "codec"),
        Objects.requireNonNull(defaultData, "defaultData"));
  }

  public static final class Definition<D> {
    private final Id id;
    private final Id fallbackBlock;
    private final DataCodec<D> codec;
    private final D defaultData;
    private final boolean temporary;
    private final boolean unbreakableByOthers;
    private final boolean faceAttached;
    private final boolean collides;
    private final boolean occludes;
    private final boolean hasItem;
    private final int light;
    private final Map<String, Integer> states;

    private Definition(Builder<D> builder) {
      this.id = builder.id;
      this.fallbackBlock = builder.fallbackBlock;
      this.codec = builder.codec;
      this.defaultData = builder.defaultData;
      this.temporary = builder.temporary;
      this.unbreakableByOthers = builder.unbreakableByOthers;
      this.faceAttached = builder.faceAttached;
      this.collides = builder.collides;
      this.occludes = builder.occludes;
      this.hasItem = builder.hasItem;
      this.light = builder.light;
      this.states = Collections.unmodifiableMap(new LinkedHashMap<>(builder.states));
    }

    public Id id() {
      return id;
    }

    public Id fallbackBlock() {
      return fallbackBlock;
    }

    /** The codec of the block entity data; empty for a block without any. */
    public Optional<DataCodec<D>> codec() {
      return Optional.ofNullable(codec);
    }

    public D defaultData() {
      return defaultData;
    }

    /** No item form and no drops, immovable by pistons, blast-proof, removed by its own scheduled tick. */
    public boolean temporary() {
      return temporary;
    }

    public boolean unbreakableByOthers() {
      return unbreakableByOthers;
    }

    public boolean faceAttached() {
      return faceAttached;
    }

    public boolean collides() {
      return collides;
    }

    /** False when the model is smaller than the cell, so neighbours keep the faces it would hide. */
    public boolean occludes() {
      return occludes;
    }

    public boolean hasItem() {
      return hasItem;
    }

    public int light() {
      return light;
    }

    /** Integer block state properties by name, each with its value count. */
    public Map<String, Integer> states() {
      return states;
    }

    /** Places the registered block for {@code lifetimeTicks}, or until removed when 0. False where unsupported. */
    public boolean place(BlockRef block, int lifetimeTicks) {
      return DeclaredContent.current().placeBlock(this, block, lifetimeTicks);
    }

    public boolean is(@Nullable BlockRef block) {
      return block != null && DeclaredContent.current().isBlock(this, block);
    }

    public boolean setState(BlockRef block, String property, int value) {
      return DeclaredContent.current().setBlockState(this, block, property, value);
    }

    public Optional<D> read(@Nullable BlockRef block) {
      return block == null ? Optional.empty() : DeclaredContent.current().readBlock(this, block);
    }

    public boolean write(BlockRef block, D data) {
      return DeclaredContent.current().writeBlock(this, block, data);
    }

    public boolean remove(BlockRef block) {
      return DeclaredContent.current().removeBlock(this, block);
    }

    @Override
    public String toString() {
      return "CustomBlock[" + id + "]";
    }
  }

  public static final class Builder<D> {
    private final Id id;
    private final Id fallbackBlock;
    private final DataCodec<D> codec;
    private final D defaultData;
    private final Map<String, Integer> states = new LinkedHashMap<>();
    private boolean temporary;
    private boolean unbreakableByOthers;
    private boolean faceAttached;
    private boolean collides = true;
    private boolean occludes = true;
    private boolean hasItem = true;
    private int light;

    private Builder(Id id, Id fallbackBlock, DataCodec<D> codec, D defaultData) {
      this.id = Objects.requireNonNull(id, "id");
      this.fallbackBlock = Objects.requireNonNull(fallbackBlock, "fallbackBlock");
      this.codec = codec;
      this.defaultData = defaultData;
    }

    public Builder<D> temporary() {
      this.temporary = true;
      this.hasItem = false;
      return this;
    }

    public Builder<D> unbreakableByOthers() {
      this.unbreakableByOthers = true;
      return this;
    }

    public Builder<D> faceAttached() {
      this.faceAttached = true;
      return this;
    }

    public Builder<D> noCollision() {
      this.collides = false;
      return this;
    }

    public Builder<D> seeThrough() {
      this.occludes = false;
      return this;
    }

    public Builder<D> noItem() {
      this.hasItem = false;
      return this;
    }

    public Builder<D> light(int level) {
      if (level < 0 || level > 15) {
        throw new IllegalArgumentException("light must be 0 to 15");
      }
      this.light = level;
      return this;
    }

    public Builder<D> state(String property, int values) {
      if (values < 2) {
        throw new IllegalArgumentException("A state property needs at least 2 values: " + property);
      }
      states.put(Objects.requireNonNull(property, "property"), values);
      return this;
    }

    public Definition<D> build() {
      return new Definition<>(this);
    }
  }
}
