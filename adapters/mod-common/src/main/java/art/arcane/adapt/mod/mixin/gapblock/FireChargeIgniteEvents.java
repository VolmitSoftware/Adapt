package art.arcane.adapt.mod.mixin.gapblock;

import art.arcane.adapt.mod.event.block.IgniteHooks;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A fire charge used on a block. Cancelled: the block is left as it was. */
@Mixin(FireChargeItem.class)
public abstract class FireChargeIgniteEvents {
    @WrapOperation(method = "useOn", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean adapt$lighting(Level level, BlockPos pos, BlockState state, Operation<Boolean> original,
                                   @Local(argsOnly = true) UseOnContext context) {
        return !IgniteHooks.igniting(level, pos, BlockIgniteEvent.Cause.FIREBALL, context.getPlayer()) && original.call(level, pos, state);
    }
}
