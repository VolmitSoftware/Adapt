package art.arcane.adapt.api.projectile;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** A collision of a bolt; {@code bounce} counts the bounces before it, and {@code last} marks the one that ends it. */
@ApiStatus.Experimental
public record BoltHit(Bolt bolt, @Nullable EntityRef entity, @Nullable BlockRef block, Loc at, Vec3 velocity,
                      int bounce, boolean last) {
}
