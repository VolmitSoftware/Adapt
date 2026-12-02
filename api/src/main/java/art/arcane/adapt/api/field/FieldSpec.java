package art.arcane.adapt.api.field;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * An area with real effects on what is inside. {@code style} is a declared entity style; {@code tickScale} other than
 * 1 scales the ticks of entities inside where the platform can, and 0 freezes them. {@code lifetimeTicks} 0 means
 * until closed. A field that {@code displacesFluid} holds water and lava out of its space while it stands and lets
 * them back when it closes.
 */
@ApiStatus.Experimental
public record FieldSpec(Id style, Shape shape, double radius, double height, int lifetimeTicks,
                        @Nullable PlayerRef owner, boolean blocksSight, boolean stopsProjectiles, double tickScale,
                        FxArgs args, @Nullable BiConsumer<Field, EntityRef> onEnter,
                        @Nullable BiConsumer<Field, EntityRef> onLeave, @Nullable BiConsumer<Field, EntityRef> onTick,
                        boolean displacesFluid) {
  public enum Shape {
    DOME, SPHERE, CYLINDER, BOX
  }

  public FieldSpec {
    Objects.requireNonNull(style, "style");
    Objects.requireNonNull(shape, "shape");
    Objects.requireNonNull(args, "args");
  }

  public static Builder builder(Id style, double radius) {
    return new Builder(style, radius);
  }

  public static final class Builder {
    private final Id style;
    private final double radius;
    private Shape shape = Shape.DOME;
    private double height;
    private int lifetimeTicks;
    private PlayerRef owner;
    private boolean blocksSight;
    private boolean stopsProjectiles;
    private double tickScale = 1.0D;
    private FxArgs args = FxArgs.EMPTY;
    private BiConsumer<Field, EntityRef> onEnter;
    private BiConsumer<Field, EntityRef> onLeave;
    private BiConsumer<Field, EntityRef> onTick;
    private boolean displacesFluid;

    private Builder(Id style, double radius) {
      this.style = Objects.requireNonNull(style, "style");
      this.radius = radius;
      this.height = radius;
    }

    public Builder shape(Shape value, double shapeHeight) {
      this.shape = Objects.requireNonNull(value, "value");
      this.height = shapeHeight;
      return this;
    }

    public Builder lifetimeTicks(int value) {
      this.lifetimeTicks = value;
      return this;
    }

    public Builder owner(PlayerRef value) {
      this.owner = value;
      return this;
    }

    public Builder blocksSight() {
      this.blocksSight = true;
      return this;
    }

    public Builder stopsProjectiles() {
      this.stopsProjectiles = true;
      return this;
    }

    public Builder tickScale(double value) {
      this.tickScale = value;
      return this;
    }

    public Builder args(FxArgs value) {
      this.args = Objects.requireNonNull(value, "value");
      return this;
    }

    public Builder onEnter(BiConsumer<Field, EntityRef> value) {
      this.onEnter = value;
      return this;
    }

    public Builder onLeave(BiConsumer<Field, EntityRef> value) {
      this.onLeave = value;
      return this;
    }

    public Builder onTick(BiConsumer<Field, EntityRef> value) {
      this.onTick = value;
      return this;
    }

    public Builder displacesFluid() {
      this.displacesFluid = true;
      return this;
    }

    public FieldSpec build() {
      return new FieldSpec(style, shape, radius, height, lifetimeTicks, owner, blocksSight, stopsProjectiles,
          tickScale, args, onEnter, onLeave, onTick, displacesFluid);
    }
  }
}
