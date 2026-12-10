package art.arcane.adapt.api.projectile;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * How a thrown item or block flies. {@code style} is a declared entity style; {@code gravity} and {@code drag} are per
 * tick; {@code pierce} is how many creatures it passes through. A thrown block with {@code placeOnLand} lands as a
 * block where it can; a thrown block never turns into an item. {@code keeps} is the real item the flight stands for, such as a
 * thrown trident or a dug clod: unless the flight is caught by {@code onReturn} or removed by its owner, it drops where
 * the flight comes down, expires or is cut short, so it is never lost.
 */
@ApiStatus.Experimental
public record ThrownSpec(Id style, double spin, double gravity, double drag, int pierce, double damage,
                         Return returns, int returnTicks, boolean placeOnLand, int lifetimeTicks,
                         @Nullable Consumer<ThrownHit> onHit, @Nullable Consumer<Thrown> onReturn,
                         @Nullable ItemRef keeps) {
  public enum Return {
    NEVER, ON_HIT, ON_LAND, AFTER_TICKS
  }

  public ThrownSpec {
    Objects.requireNonNull(style, "style");
    Objects.requireNonNull(returns, "returns");
  }

  public static Builder builder(Id style) {
    return new Builder(style);
  }

  public static final class Builder {
    private final Id style;
    private double spin = 20.0D;
    private double gravity = 0.03D;
    private double drag = 0.01D;
    private int pierce;
    private double damage;
    private Return returns = Return.NEVER;
    private int returnTicks;
    private boolean placeOnLand;
    private int lifetimeTicks = 200;
    private Consumer<ThrownHit> onHit;
    private Consumer<Thrown> onReturn;
    private ItemRef keeps;

    private Builder(Id style) {
      this.style = Objects.requireNonNull(style, "style");
    }

    public Builder spin(double degreesPerTick) {
      this.spin = degreesPerTick;
      return this;
    }

    public Builder gravity(double value) {
      this.gravity = value;
      return this;
    }

    public Builder drag(double value) {
      this.drag = value;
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

    public Builder returns(Return when, int ticks) {
      this.returns = Objects.requireNonNull(when, "when");
      this.returnTicks = ticks;
      return this;
    }

    public Builder placeOnLand() {
      this.placeOnLand = true;
      return this;
    }

    public Builder lifetimeTicks(int value) {
      this.lifetimeTicks = value;
      return this;
    }

    public Builder onHit(Consumer<ThrownHit> value) {
      this.onHit = value;
      return this;
    }

    public Builder onReturn(Consumer<Thrown> value) {
      this.onReturn = value;
      return this;
    }

    public Builder keeps(ItemRef item) {
      this.keeps = item;
      return this;
    }

    public ThrownSpec build() {
      return new ThrownSpec(style, spin, gravity, drag, pierce, damage, returns, returnTicks, placeOnLand,
          lifetimeTicks, onHit, onReturn, keeps);
    }
  }
}
