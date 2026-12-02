package art.arcane.adapt.mod.mixin.fidelity;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Runs the vanilla effect update, which resends a player's effect to their client. */
@Mixin(LivingEntity.class)
public interface EffectUpdateAccess {
    @Invoker("onEffectUpdated")
    void adapt$onEffectUpdated(MobEffectInstance effect, boolean reapply, Entity source);
}
