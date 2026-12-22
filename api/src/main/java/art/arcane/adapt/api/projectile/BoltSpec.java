package art.arcane.adapt.api.projectile;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * How a bolt flies. {@code style} is a declared entity style; {@code trail} is a particle id or null; a bolt with
 * {@code pins} sticks its target to the block behind it. {@code waterSkips} is how many times it skips off a water
 * surface at a shallow angle. {@code waterDrag} replaces the in-water drag per tick, below 0 for the vanilla arrow
 * drag. {@code bounceOn} limits {@code bounces} to the blocks it accepts, null for any block. {@code keepLook} keeps
 * an adopted arrow's potion colour and model. {@code inheritMotion} adds that share of the shooter's (or its
 * vehicle's) velocity to the launch. {@code shows} is the item a bolt is drawn as, null for the style's own look.
 */
@ApiStatus.Experimental
public record BoltSpec(Id style, double gravity, double drag, int bounces, int pierce, double damage, boolean pins,
                       int lifetimeTicks, @Nullable Id trail, @Nullable Consumer<BoltHit> onHit, int waterSkips,
                       double waterDrag, @Nullable Predicate<BlockRef> bounceOn, boolean keepLook,
                       double inheritMotion, @Nullable Id shows) {
  public BoltSpec {
    Objects.requireNonNull(style, "style");
  }

  public static Builder builder(Id style) {
    return new Builder(style);
  }

  public static final class Builder {
    private final Id style;
    private double gravity = 0.05D;
    private double drag = 0.01D;
    private int bounces;
    private int pierce;
    private double damage;
    private boolean pins;
    private int lifetimeTicks = 200;
    private Id trail;
    private Consumer<BoltHit> onHit;
    private int waterSkips;
    private double waterDrag = -1.0D;
    private Predicate<BlockRef> bounceOn;
    private boolean keepLook;
    private double inheritMotion;
    private Id shows;

    private Builder(Id style) {
      this.style = Objects.requireNonNull(style, "style");
    }

    public Builder gravity(double value) {
      this.gravity = value;
      return this;
    }

    public Builder drag(double value) {
      this.drag = value;
      return this;
    }

    public Builder bounces(int value) {
      this.bounces = value;
      return this;
    }

    public Builder pierce(int creatures) {
      this.pierce = creatures;
      return this;
    }

    public Builder damage(double value) {
      this.damage = value;
      return this;
    }

    public Builder pins() {
      this.pins = true;
      return this;
    }

    public Builder lifetimeTicks(int value) {
      this.lifetimeTicks = value;
      return this;
    }

    public Builder trail(Id particle) {
      this.trail = particle;
      return this;
    }

    public Builder onHit(Consumer<BoltHit> value) {
      this.onHit = value;
      return this;
    }

    public Builder skipsOnWater(int skips) {
      this.waterSkips = skips;
      return this;
    }

    public Builder waterDrag(double value) {
      this.waterDrag = value;
      return this;
    }

    public Builder bounceOn(Predicate<BlockRef> blocks) {
      this.bounceOn = blocks;
      return this;
    }

    public Builder keepsLook() {
      this.keepLook = true;
      return this;
    }

    public Builder inheritsMotion(double share) {
      this.inheritMotion = share;
      return this;
    }

    /** Draws the bolt as {@code item} in flight in place of its style's arrow. */
    public Builder shows(Id item) {
      this.shows = item;
      return this;
    }

    public BoltSpec build() {
      return new BoltSpec(style, gravity, drag, bounces, pierce, damage, pins, lifetimeTicks, trail, onHit, waterSkips,
          waterDrag, bounceOn, keepLook, inheritMotion, shows);
    }
  }
}
