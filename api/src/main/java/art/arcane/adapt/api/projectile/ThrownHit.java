package art.arcane.adapt.api.projectile;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** A collision of a thrown thing: with {@code entity}, or with {@code block} when the entity is null. */
@ApiStatus.Experimental
public record ThrownHit(Thrown thrown, @Nullable EntityRef entity, @Nullable BlockRef block, Loc at, Vec3 velocity) {
}
