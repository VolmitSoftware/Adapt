package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.ModBreakSoundPort;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps a silenced breaker's block-break event from other players and sends them its particles instead. */
@Mixin(ServerLevel.class)
public abstract class BreakSoundEvents {
    @Inject(method = "levelEvent", at = @At("HEAD"), cancellable = true)
    private void adapt$silentBreak(Player source, int type, BlockPos pos, int data, CallbackInfo callback) {
        if (type == ModBreakSoundPort.BREAK_EVENT && source instanceof ServerPlayer player
            && ModBreakSoundPort.silenced(player.getUUID())) {
            callback.cancel();
            ModBreakSoundPort.particles((ServerLevel) (Object) this, pos, data);
        }
    }
}
