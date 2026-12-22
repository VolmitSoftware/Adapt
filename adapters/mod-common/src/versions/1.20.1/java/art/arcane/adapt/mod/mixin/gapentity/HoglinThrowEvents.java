package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.entity.HoglinThrows;
import art.arcane.adapt.mod.event.entity.KnockbackHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Marks the toss a hoglin or zoglin gives its target, hit or blocked; HoglinThrowPushEvents posts it. */
@Mixin({Hoglin.class, Zoglin.class})
public abstract class HoglinThrowEvents {
    @WrapOperation(method = "doHurtTarget", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/monster/hoglin/HoglinBase;hurtAndThrowTarget(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean adapt$hurtAndThrow(LivingEntity beast, LivingEntity target, Operation<Boolean> original) {
        if (!KnockbackHooks.active()) {
            return original.call(beast, target);
        }
        HoglinThrows.open(beast, target);
        try {
            return original.call(beast, target);
        } finally {
            HoglinThrows.close();
        }
    }

    @WrapOperation(method = "blockedByShield", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/monster/hoglin/HoglinBase;throwTarget(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)V"))
    private void adapt$throwBlocker(LivingEntity beast, LivingEntity target, Operation<Void> original) {
        if (!KnockbackHooks.active()) {
            original.call(beast, target);
            return;
        }
        HoglinThrows.open(beast, target);
        try {
            original.call(beast, target);
        } finally {
            HoglinThrows.close();
        }
    }
}
