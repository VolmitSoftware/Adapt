package art.arcane.adapt.mod.mixin.gapblock;

import art.arcane.adapt.mod.event.block.IgniteHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fire spreading to a neighbour: an ignite with cause SPREAD, then a block spread. 26.4 spreads through
 * setBlockAndUpdate, earlier versions through setBlock; the fire's own age update is filtered by position.
 */
@Mixin(FireBlock.class)
public abstract class BlockSpreadEvents {
    @WrapOperation(method = "tick", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean adapt$spreading(ServerLevel level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original,
                                    @Local(argsOnly = true) BlockPos source) {
        return !IgniteHooks.fireSpreading(level, pos, source, state) && original.call(level, pos, state, flags);
    }

    @WrapOperation(method = "tick", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean adapt$spreadingUpdate(ServerLevel level, BlockPos pos, BlockState state, Operation<Boolean> original,
                                          @Local(argsOnly = true) BlockPos source) {
        return !IgniteHooks.fireSpreading(level, pos, source, state) && original.call(level, pos, state);
    }
}
