package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.player.ClientStateClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Swings the off hand for left-click attacks while the off-hand window is open; the attack itself is vanilla. */
@Mixin(Minecraft.class)
public abstract class OffhandAttackEvents {
    @ModifyArg(method = "startAttack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;swing(Lnet/minecraft/world/InteractionHand;)V"),
            index = 0, require = 0)
    private InteractionHand adapt$attackHand(InteractionHand hand) {
        return ClientStateClient.attackHand(hand);
    }
}
