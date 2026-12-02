package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/** The world as a flight sees it: the first thing on a segment. */
@FunctionalInterface
public interface Collider {
    /** The nearest contact from {@code from} to {@code to}, skipping the entity ids in {@code skip}; null when clear. */
    @Nullable Contact sweep(Vec3 from, Vec3 to, boolean entities, Set<Integer> skip);

    /** Whether the point is inside water. */
    default boolean inWater(Vec3 at) {
        return false;
    }

    /** The block at a contact's position, for bounce filters; null when unknown. */
    default @Nullable BlockRef block(BlockPos at) {
        return null;
    }
}
