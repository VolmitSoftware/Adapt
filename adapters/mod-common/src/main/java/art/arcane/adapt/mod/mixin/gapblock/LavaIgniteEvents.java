package art.arcane.adapt.mod.mixin.gapblock;

import art.arcane.adapt.mod.event.block.IgniteHooks;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lava setting fire to nearby blocks. The call goes through Level before 26.1 and ServerLevel after. */
@Mixin(LavaFluid.class)
public abstract class LavaIgniteEvents {
    @WrapOperation(method = "randomTick", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean adapt$lighting(ServerLevel level, BlockPos pos, BlockState state, Operation<Boolean> original) {
        return !IgniteHooks.igniting(level, pos, BlockIgniteEvent.Cause.LAVA, null) && original.call(level, pos, state);
    }

    @WrapOperation(method = "randomTick", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean adapt$lightingLevel(Level level, BlockPos pos, BlockState state, Operation<Boolean> original) {
        return !IgniteHooks.igniting(level, pos, BlockIgniteEvent.Cause.LAVA, null) && original.call(level, pos, state);
    }
}
