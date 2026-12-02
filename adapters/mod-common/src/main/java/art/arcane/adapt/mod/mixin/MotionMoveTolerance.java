package art.arcane.adapt.mod.mixin;

import art.arcane.adapt.mod.fidelity.motion.MoveTolerance;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Skips the "moved too quickly" check while a kernel tick the server accepted is in flight. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MotionMoveTolerance {
    @Shadow
    public ServerPlayer player;

    @Inject(method = "shouldCheckPlayerMovement", at = @At("HEAD"), cancellable = true)
    private void adapt$tolerateKernelMove(boolean fallFlying, CallbackInfoReturnable<Boolean> callback) {
        if (MoveTolerance.allows(player.getUUID())) {
            callback.setReturnValue(false);
        }
    }
}
