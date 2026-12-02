package art.arcane.adapt.api.hold;

import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * The rules of a hold. The holder shows the vanilla item-use arm pose. {@code handOffset} is relative to the hand,
 * {@code holderSlow} is the share of movement speed lost, and {@code maxTicks} 0 means until released.
 */
@ApiStatus.Experimental
public record HoldSpec(Vec3 handOffset, double maxMass, BreakFree breakFree, double holderSlow, boolean targetMayAct,
                       int maxTicks, @Nullable Consumer<HoldEnd> onEnd, @Nullable Consumer<HoldImpact> onImpact) {
  public enum BreakFree {
    NEVER,
    /** A held player taps jump. */
    JUMP_TAPS,
    /** The hold time shrinks with the target's mass. */
    BY_MASS
  }

  public HoldSpec {
    Objects.requireNonNull(handOffset, "handOffset");
    Objects.requireNonNull(breakFree, "breakFree");
  }

  public static Builder builder(double maxMass) {
    return new Builder(maxMass);
  }

  public static final class Builder {
    private final double maxMass;
    private Vec3 handOffset = Vec3.ZERO;
    private BreakFree breakFree = BreakFree.BY_MASS;
    private double holderSlow;
    private boolean targetMayAct;
    private int maxTicks;
    private Consumer<HoldEnd> onEnd;
    private Consumer<HoldImpact> onImpact;

    private Builder(double maxMass) {
      this.maxMass = maxMass;
    }

    public Builder handOffset(Vec3 value) {
      this.handOffset = Objects.requireNonNull(value, "value");
      return this;
    }

    public Builder breakFree(BreakFree value) {
      this.breakFree = Objects.requireNonNull(value, "value");
      return this;
    }

    public Builder holderSlow(double value) {
      this.holderSlow = value;
      return this;
    }

    public Builder targetMayAct() {
      this.targetMayAct = true;
      return this;
    }

    public Builder maxTicks(int value) {
      this.maxTicks = value;
      return this;
    }

    public Builder onEnd(Consumer<HoldEnd> value) {
      this.onEnd = value;
      return this;
    }

    public Builder onImpact(Consumer<HoldImpact> value) {
      this.onImpact = value;
      return this;
    }

    public HoldSpec build() {
      return new HoldSpec(handOffset, maxMass, breakFree, holderSlow, targetMayAct, maxTicks, onEnd, onImpact);
    }
  }
}
