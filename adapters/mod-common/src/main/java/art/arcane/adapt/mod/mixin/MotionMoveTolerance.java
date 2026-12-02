package art.arcane.adapt.mod.mixin;

import art.arcane.adapt.mod.fidelity.motion.MoveTolerance;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Skips the "moved too quickly" check for a move no longer than an accepted kernel act allows. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MotionMoveTolerance {
    /** Per thread, because the handler also runs once on the network thread before it is rescheduled. */
    @Unique
    private static final ThreadLocal<double[]> adapt$requested = ThreadLocal.withInitial(() -> new double[3]);

    @Shadow
    public ServerPlayer player;
    @Shadow
    private double firstGoodX;
    @Shadow
    private double firstGoodY;
    @Shadow
    private double firstGoodZ;

    @Inject(method = "handleMovePlayer", at = @At("HEAD"))
    private void adapt$noteRequestedMove(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        double[] requested = adapt$requested.get();
        requested[0] = packet.getX(player.getX());
        requested[1] = packet.getY(player.getY());
        requested[2] = packet.getZ(player.getZ());
    }

    @Inject(method = "shouldCheckPlayerMovement", at = @At("HEAD"), cancellable = true)
    private void adapt$tolerateKernelMove(boolean fallFlying, CallbackInfoReturnable<Boolean> callback) {
        double[] requested = adapt$requested.get();
        double dx = requested[0] - firstGoodX;
        double dy = requested[1] - firstGoodY;
        double dz = requested[2] - firstGoodZ;
        if (MoveTolerance.allows(player.getUUID(), System.identityHashCode(player),
                System.identityHashCode(player.level()), player.tickCount, Math.sqrt(dx * dx + dy * dy + dz * dz))) {
            callback.setReturnValue(false);
        }
    }
}
