package art.arcane.adapt.mod.mixin;

import art.arcane.adapt.mod.fidelity.motion.MoveTolerance;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Skips the "moved too quickly" check while a kernel tick the server accepted is in flight. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MotionMoveTolerance {
    @Shadow
    public ServerPlayer player;

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;isSingleplayerOwner()Z"))
    private boolean adapt$tolerateKernelMove(ServerGamePacketListenerImpl listener, Operation<Boolean> original) {
        return original.call(listener) || MoveTolerance.allows(player.getUUID());
    }
}
