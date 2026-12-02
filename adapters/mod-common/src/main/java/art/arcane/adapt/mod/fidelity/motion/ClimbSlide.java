package art.arcane.adapt.mod.fidelity.motion;

import net.minecraft.world.entity.LivingEntity;

import java.util.UUID;

/**
 * The climbable fall cap a kernel lifted for the local player this tick. The motion client clears it at the start of
 * each tick before its kernels run, and the player's physics later in the same tick reads it.
 */
public final class ClimbSlide {
    private static volatile UUID holder;
    private static volatile double limit;

    private ClimbSlide() {
    }

    public static void clear() {
        holder = null;
        limit = 0.0D;
    }

    public static void allow(UUID entity, double maxFall) {
        if (entity == null || !(maxFall > 0.0D) || Double.isInfinite(maxFall)) {
            return;
        }
        limit = Math.max(maxFall, entity.equals(holder) ? limit : 0.0D);
        holder = entity;
    }

    /** The fall speed {@code entity} may reach on a climbable this tick, or 0 for vanilla's cap. */
    public static double limit(LivingEntity entity) {
        UUID allowed = holder;
        return allowed != null && entity.level().isClientSide() && allowed.equals(entity.getUUID()) ? limit : 0.0D;
    }
}
