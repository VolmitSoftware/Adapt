package art.arcane.adapt.mod.mixin.gapblock;

import art.arcane.adapt.mod.event.block.BlockHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.SpreadingSnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The first write in a random tick is decay under cover. The second spreads to a neighbour. */
@Mixin(SpreadingSnowyDirtBlock.class)
public abstract class SnowyGroundEvents {
    @WrapOperation(method = "randomTick", at = @At(value = "INVOKE", ordinal = 0,
        target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean adapt$fade(ServerLevel level, BlockPos pos, BlockState state, Operation<Boolean> original) {
        return BlockHooks.fade(level, pos, state) && original.call(level, pos, state);
    }
}
