package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.state.PlayerStates;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The attack cooldown under a player's swing speed window. */
@Mixin(Player.class)
public abstract class AttackPaceEvents {
    @Inject(method = "getCurrentItemAttackStrengthDelay", at = @At("RETURN"), cancellable = true, require = 0)
    private void adapt$paceAttack(CallbackInfoReturnable<Float> callback) {
        float delay = callback.getReturnValueF();
        float paced = PlayerStates.attackDelay((Player) (Object) this, delay);
        if (paced != delay) {
            callback.setReturnValue(paced);
        }
    }
}
