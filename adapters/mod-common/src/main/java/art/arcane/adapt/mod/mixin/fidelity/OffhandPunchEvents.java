package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.state.PlayerStates;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** A punch swings the off hand for everyone watching while the player's off-hand window is open. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class OffhandPunchEvents {
    @Shadow
    public ServerPlayer player;

    @ModifyArg(method = "handlePunch", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;swing(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/component/SwingAnimation;Z)Z"),
            index = 0, require = 0)
    private InteractionHand adapt$punchHand(InteractionHand hand) {
        return PlayerStates.offhandAttacks(player) ? InteractionHand.OFF_HAND : hand;
    }
}
