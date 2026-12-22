package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.entity.EntityLifeHooks;
import art.arcane.adapt.platform.event.entity.EntitySpellCastEvent;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.illager.SpellcasterIllager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Evokers and illusioners finishing a spell's warmup. The spell is read from the goal class because the
 * spell enum is not visible outside its illager. Cancelled: the cast and its sound are skipped.
 */
@Mixin(targets = "net.minecraft.world.entity.monster.illager.SpellcasterIllager$SpellcasterUseSpellGoal")
public abstract class SpellCastEvents extends Goal {
    @Shadow
    @Final
    SpellcasterIllager this$0;

    @Inject(method = "tick", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/monster/illager/SpellcasterIllager$SpellcasterUseSpellGoal;performSpellCasting()V"))
    private void adapt$casting(CallbackInfo callback) {
        Id spell = adapt$spell(getClass().getSimpleName());
        if (spell != null && EntityLifeHooks.spellCasting(this$0, spell)) {
            callback.cancel();
        }
    }

    private static Id adapt$spell(String goal) {
        if (goal.contains("Summon")) {
            return EntitySpellCastEvent.SUMMON_VEX;
        }
        if (goal.contains("Attack")) {
            return EntitySpellCastEvent.FANGS;
        }
        if (goal.contains("Wololo")) {
            return EntitySpellCastEvent.WOLOLO;
        }
        if (goal.contains("Mirror")) {
            return EntitySpellCastEvent.DISAPPEAR;
        }
        if (goal.contains("Blindness")) {
            return EntitySpellCastEvent.BLINDNESS;
        }
        return null;
    }
}
