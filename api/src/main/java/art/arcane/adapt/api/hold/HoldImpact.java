package art.arcane.adapt.api.hold;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * The first real collision of something thrown from a hold. {@code thrown} is null for a block. {@code normal} is the
 * outward face of the struck block, or zero when a creature was struck.
 */
@ApiStatus.Experimental
public record HoldImpact(Hold hold, @Nullable EntityRef thrown, Loc at, double speed, @Nullable EntityRef struck,
                         Vec3 normal) {
  public HoldImpact(Hold hold, @Nullable EntityRef thrown, Loc at, double speed, @Nullable EntityRef struck) {
    this(hold, thrown, at, speed, struck, Vec3.ZERO);
  }
}
