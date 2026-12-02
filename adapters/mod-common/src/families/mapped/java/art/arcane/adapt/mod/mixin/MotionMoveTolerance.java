package art.arcane.adapt.mod.mixin;

import art.arcane.adapt.mod.fidelity.motion.MoveTolerance;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Skips the "moved too quickly" check for a move no longer than an accepted kernel act allows. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MotionMoveTolerance {
    @Shadow
    public ServerPlayer player;
    @Shadow
    private double firstGoodX;
    @Shadow
    private double firstGoodY;
    @Shadow
    private double firstGoodZ;

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;isSingleplayerOwner()Z"))
    private boolean adapt$tolerateKernelMove(ServerGamePacketListenerImpl listener, Operation<Boolean> original,
                                             @Local(argsOnly = true) ServerboundMovePlayerPacket packet) {
        if (original.call(listener)) {
            return true;
        }
        double dx = packet.getX(player.getX()) - firstGoodX;
        double dy = packet.getY(player.getY()) - firstGoodY;
        double dz = packet.getZ(player.getZ()) - firstGoodZ;
        return MoveTolerance.allows(player.getUUID(), System.identityHashCode(player),
            System.identityHashCode(player.level()), player.tickCount, Math.sqrt(dx * dx + dy * dy + dz * dz));
    }
}
