package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.BuoyancyPort;
import art.arcane.adapt.mod.platform.Compat;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Entities floating on water or lava: each tick in the fluid lifts them toward the surface and damps their drift, and
 * one floating on lava is fire immune while it floats.
 */
public final class ModBuoyancyPort implements BuoyancyPort {
    static final double LIFT = 0.06D;
    static final double MAX_RISE = 0.12D;
    static final double DRAG = 0.9D;
    static final double SURFACE = 0.1D;
    private static final Id WATER = Id.minecraft("water");
    private static final Id LAVA = Id.minecraft("lava");
    private static final Map<Entity, Float> FLOATING = new ConcurrentHashMap<>();
    private static final Map<Entity, Long> UNTIL = new ConcurrentHashMap<>();
    private static final float ON_WATER = 0.0F;
    private static final float ON_LAVA = 1.0F;
    private static volatile long now;

    public ModBuoyancyPort() {
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer server) -> {
            FLOATING.clear();
            UNTIL.clear();
        });
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean buoyant(EntityRef entity, Id fluid, int ticks) {
        Entity handle = entity == null ? null : ModRefs.entity(entity);
        if (handle == null || handle.isRemoved() || (!WATER.equals(fluid) && !LAVA.equals(fluid))) {
            return false;
        }
        FLOATING.put(handle, LAVA.equals(fluid) ? ON_LAVA : ON_WATER);
        UNTIL.put(handle, ticks > 0 ? now + ticks : Long.MAX_VALUE);
        return true;
    }

    @Override
    public void clear(EntityRef entity) {
        Entity handle = entity == null ? null : ModRefs.entity(entity);
        if (handle != null) {
            FLOATING.remove(handle);
            UNTIL.remove(handle);
        }
    }

    /** Whether the entity floats on lava now and must not burn; called from the fire immunity check. */
    public static boolean lavaProof(Entity entity) {
        if (FLOATING.isEmpty()) {
            return false;
        }
        Float fluid = FLOATING.get(entity);
        return fluid != null && fluid == ON_LAVA;
    }

    private void tick(MinecraftServer server) {
        now++;
        if (FLOATING.isEmpty()) {
            return;
        }
        for (Map.Entry<Entity, Float> entry : new ArrayList<>(FLOATING.entrySet())) {
            Entity entity = entry.getKey();
            Long until = UNTIL.get(entity);
            if (entity.isRemoved() || until == null || until <= now) {
                FLOATING.remove(entity);
                UNTIL.remove(entity);
                continue;
            }
            boolean lava = entry.getValue() == ON_LAVA;
            lift(entity, lava ? FluidTags.LAVA : FluidTags.WATER);
            if (lava && entity.isOnFire()) {
                entity.clearFire();
            }
        }
    }

    private static void lift(Entity entity, TagKey<Fluid> fluid) {
        double depth = entity.getFluidHeight(fluid);
        if (depth <= 0.0D) {
            return;
        }
        Vec3 motion = entity.getDeltaMovement();
        double rising = Math.max(motion.y, 0.0D);
        double rise = depth > SURFACE ? Math.min(MAX_RISE, rising * DRAG + LIFT) : rising;
        entity.setDeltaMovement(motion.x * DRAG, rise, motion.z * DRAG);
        Compat.markVelocityChanged(entity);
    }
}
