package art.arcane.adapt.mod.fidelity.mob;

import art.arcane.adapt.api.mob.NavigationPort;
import art.arcane.adapt.mod.fidelity.FidelityCompat;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.MobRef;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Extra path nodes for single mobs: climbable blocks become vertical nodes in the walk evaluator, and fences and walls
 * lose their path penalty while the mob gets a jump high enough to clear them when it walks into one.
 */
public final class ModNavigationPort implements NavigationPort {
    static final double FENCE_JUMP = 0.5D;
    private static final Set<Mob> CLIMBERS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Mob, Float> JUMPERS = new WeakHashMap<>();

    public ModNavigationPort() {
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer server) -> {
            CLIMBERS.clear();
            JUMPERS.clear();
        });
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean climbNodes(MobRef mob, boolean on) {
        Mob handle = mob(mob);
        if (handle == null) {
            return false;
        }
        if (on) {
            CLIMBERS.add(handle);
        } else {
            CLIMBERS.remove(handle);
        }
        return true;
    }

    @Override
    public boolean jumpNodes(MobRef mob, boolean on) {
        Mob handle = mob(mob);
        if (handle == null) {
            return false;
        }
        if (on && !JUMPERS.containsKey(handle)) {
            JUMPERS.put(handle, FidelityCompat.fenceMalus(handle));
            FidelityCompat.fenceMalus(handle, 0.0F);
        } else if (!on) {
            Float kept = JUMPERS.remove(handle);
            if (kept != null) {
                FidelityCompat.fenceMalus(handle, kept);
            }
        }
        return true;
    }

    /** Whether the walk evaluator adds climb nodes for this mob; called from path searches. */
    public static boolean climbs(Mob mob) {
        return !CLIMBERS.isEmpty() && mob != null && CLIMBERS.contains(mob);
    }

    /** Whether a mob of this height can stand in the column at {@code pos} while climbing it. */
    public static boolean climbable(BlockGetter level, BlockPos pos, double height) {
        boolean climbs = false;
        int rows = Math.max(1, (int) Math.ceil(height));
        for (int row = 0; row < rows; row++) {
            BlockPos at = pos.above(row);
            BlockState state = level.getBlockState(at);
            boolean ladder = state.is(BlockTags.CLIMBABLE);
            if (!ladder && !state.getCollisionShape(level, at).isEmpty()) {
                return false;
            }
            climbs |= ladder;
        }
        return climbs || level.getBlockState(pos.below()).is(BlockTags.CLIMBABLE);
    }

    private void tick(MinecraftServer server) {
        if (JUMPERS.isEmpty()) {
            return;
        }
        for (Mob mob : new ArrayList<>(JUMPERS.keySet())) {
            if (mob.isRemoved()) {
                JUMPERS.remove(mob);
                continue;
            }
            if (!mob.onGround() || !mob.horizontalCollision) {
                continue;
            }
            Path path = mob.getNavigation().getPath();
            if (path == null || path.isDone()) {
                continue;
            }
            if (fenceAhead(mob, path.getNextNodePos())) {
                Vec3 motion = mob.getDeltaMovement();
                mob.setDeltaMovement(motion.x, FENCE_JUMP, motion.z);
            }
        }
    }

    private static boolean fenceAhead(Mob mob, BlockPos next) {
        BlockPos feet = mob.blockPosition();
        for (BlockPos at : new BlockPos[] {next, next.below(), feet.relative(mob.getDirection())}) {
            BlockState state = mob.level().getBlockState(at);
            if (state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS) || state.is(BlockTags.FENCE_GATES)) {
                return true;
            }
        }
        return false;
    }

    private static Mob mob(MobRef mob) {
        Entity handle = mob == null ? null : ModRefs.entity(mob);
        return handle instanceof Mob living && !living.isRemoved() ? living : null;
    }
}
