package art.arcane.adapt.api.decoy;

import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * How a decoy looks and acts. {@code style} is a declared decoy entity style. {@code wander} is the radius in blocks
 * it strolls within, 0 to stand still. {@code mimicEquipment} copies the owner's armor and hands. Mobs within
 * {@code lureRadius} that {@code lures} accepts walk to it and strike it; a radius of 0 lures none.
 * {@code hitsToBreak} 0 makes it unbreakable. {@code lifetimeTicks} 0 means until removed. {@code pose} is the
 * vanilla pose it holds; a {@code CLINGING} decoy lies flat against the wall facing {@code wallNormal}.
 * {@code tint} colours the whole body, such as a shadow's dark tint.
 */
@ApiStatus.Experimental
public record DecoySpec(Id style, int lifetimeTicks, double wander, boolean mimicEquipment, double lureRadius,
                        Predicate<MobRef> lures, int hitsToBreak, @Nullable Consumer<DecoyHit> onHit,
                        @Nullable Consumer<Decoy> onEnd, Pose pose, @Nullable Vec3 wallNormal, @Nullable Rgb tint) {
  /** Vanilla poses a decoy can hold. {@code SCARECROW} stands with both arms out, as a zombie holds them. */
  public enum Pose {
    STANDING, CROUCHING, FALLEN, SCARECROW, CLINGING
  }

  public DecoySpec {
    Objects.requireNonNull(style, "style");
    Objects.requireNonNull(lures, "lures");
    Objects.requireNonNull(pose, "pose");
  }

  public static Builder builder(Id style) {
    return new Builder(style);
  }

  public static final class Builder {
    private final Id style;
    private int lifetimeTicks = 200;
    private double wander;
    private boolean mimicEquipment;
    private double lureRadius;
    private Predicate<MobRef> lures = (MobRef mob) -> false;
    private int hitsToBreak = 1;
    private Consumer<DecoyHit> onHit;
    private Consumer<Decoy> onEnd;
    private Pose pose = Pose.STANDING;
    private Vec3 wallNormal;
    private Rgb tint;

    private Builder(Id style) {
      this.style = Objects.requireNonNull(style, "style");
    }

    public Builder lifetimeTicks(int value) {
      this.lifetimeTicks = value;
      return this;
    }

    public Builder wander(double radius) {
      this.wander = radius;
      return this;
    }

    public Builder mimicEquipment() {
      this.mimicEquipment = true;
      return this;
    }

    /** Lures the mobs within {@code radius} that {@code lures} accepts, checked again each time the decoy looks around. */
    public Builder lureRadius(double radius, Predicate<MobRef> lures) {
      this.lureRadius = radius;
      this.lures = Objects.requireNonNull(lures, "lures");
      return this;
    }

    public Builder hitsToBreak(int value) {
      this.hitsToBreak = value;
      return this;
    }

    public Builder onHit(Consumer<DecoyHit> value) {
      this.onHit = value;
      return this;
    }

    public Builder onEnd(Consumer<Decoy> value) {
      this.onEnd = value;
      return this;
    }

    public Builder pose(Pose value) {
      this.pose = Objects.requireNonNull(value, "value");
      return this;
    }

    /** Clings flat to the wall whose face points along {@code normal}. */
    public Builder clinging(Vec3 normal) {
      this.pose = Pose.CLINGING;
      this.wallNormal = Objects.requireNonNull(normal, "normal");
      return this;
    }

    public Builder tint(Rgb value) {
      this.tint = value;
      return this;
    }

    public DecoySpec build() {
      return new DecoySpec(style, lifetimeTicks, wander, mimicEquipment, lureRadius, lures, hitsToBreak, onHit, onEnd, pose,
          wallNormal, tint);
    }
  }
}
