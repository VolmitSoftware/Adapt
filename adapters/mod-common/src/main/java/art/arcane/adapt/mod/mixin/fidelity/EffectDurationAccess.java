package art.arcane.adapt.mod.mixin.fidelity;

import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Writes the remaining ticks of an effect in place. */
@Mixin(MobEffectInstance.class)
public interface EffectDurationAccess {
    @Accessor("duration")
    void adapt$setDuration(int duration);
}
