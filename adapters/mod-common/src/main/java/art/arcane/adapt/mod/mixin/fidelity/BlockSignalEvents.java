package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.ModRedstonePort;
import art.arcane.adapt.mod.fidelity.world.ModDestroySpeedPort;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Redstone pulses read as signals of the pulsed block, and destroy-speed hooks change how fast a block cracks. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockSignalEvents {
    @Inject(method = "getSignal", at = @At("RETURN"), cancellable = true)
    private void adapt$pulseSignal(BlockGetter level, BlockPos pos, Direction direction,
                                   CallbackInfoReturnable<Integer> callback) {
        int pulse = ModRedstonePort.signal(level, pos);
        if (pulse > callback.getReturnValueI()) {
            callback.setReturnValue(pulse);
        }
    }

    @Inject(method = "getDirectSignal", at = @At("RETURN"), cancellable = true)
    private void adapt$pulseDirectSignal(BlockGetter level, BlockPos pos, Direction direction,
                                         CallbackInfoReturnable<Integer> callback) {
        int pulse = ModRedstonePort.signal(level, pos);
        if (pulse > callback.getReturnValueI()) {
            callback.setReturnValue(pulse);
        }
    }

    @Inject(method = "getDestroyProgress", at = @At("RETURN"), cancellable = true)
    private void adapt$destroySpeed(Player player, BlockGetter level, BlockPos pos,
                                    CallbackInfoReturnable<Float> callback) {
        if (ModDestroySpeedPort.idle()) {
            return;
        }
        float changed = ModDestroySpeedPort.progress(player, level, pos, callback.getReturnValueF());
        if (changed != callback.getReturnValueF()) {
            callback.setReturnValue(changed);
        }
    }
}
