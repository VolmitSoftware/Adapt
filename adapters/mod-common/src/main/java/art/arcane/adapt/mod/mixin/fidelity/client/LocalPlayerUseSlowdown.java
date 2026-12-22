package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.motion.MotionClient;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Keeps the granted share of the local player's movement speed while it uses an item, and with the stride's sprint
 * keeps the sprint. 26.x reads the use speed and the sprint rule from two methods; 1.21.1 scales the input by a 0.2
 * constant in aiStep and never stops a running sprint for an item use. Each target exists on one of them only.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerUseSlowdown {
    @ModifyReturnValue(method = "itemUseSpeedMultiplier", at = @At("RETURN"), require = 0)
    private float adapt$keptUseSpeed(float vanilla) {
        return MotionClient.useSpeed(vanilla);
    }

    @ModifyReturnValue(method = "isSlowDueToUsingItem", at = @At("RETURN"), require = 0)
    private boolean adapt$keptUseSprint(boolean slowed) {
        return slowed && !MotionClient.keepsSprintOnUse();
    }

    @ModifyConstant(method = "aiStep", constant = @Constant(floatValue = 0.2F), require = 0)
    private float adapt$keptUseImpulse(float vanilla) {
        return MotionClient.useSpeed(vanilla);
    }
}
