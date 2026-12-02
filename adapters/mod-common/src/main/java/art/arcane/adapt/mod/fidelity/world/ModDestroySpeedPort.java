package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.DestroySpeedPort;
import art.arcane.adapt.mod.platform.ModRefs;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Destroy-speed hooks on the server's break progress. The breaking client predicts its own crack speed, so a slowed
 * block cracks at the server's pace once the server answers.
 */
public final class ModDestroySpeedPort implements DestroySpeedPort {
    private static final List<SpeedHook> HOOKS = new CopyOnWriteArrayList<>();

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Subscription onDestroySpeed(SpeedHook hook) {
        if (hook == null) {
            return Subscription.NONE;
        }
        HOOKS.add(hook);
        return () -> HOOKS.remove(hook);
    }

    public static boolean idle() {
        return HOOKS.isEmpty();
    }

    /** The break progress per tick after every hook; called from the block state hook. */
    public static float progress(Player player, BlockGetter level, BlockPos pos, float progress) {
        if (!(player instanceof ServerPlayer breaker) || !(level instanceof ServerLevel world)) {
            return progress;
        }
        float speed = progress;
        for (SpeedHook hook : HOOKS) {
            speed = hook.speed(ModRefs.player(breaker), ModRefs.block(world, pos), speed);
        }
        return Float.isFinite(speed) ? Math.max(0.0F, speed) : progress;
    }
}
