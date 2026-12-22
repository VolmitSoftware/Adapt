package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.entity.KnockbackHooks;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.hoglin.HoglinBase;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The toss a hoglin or zoglin gives its target, hit or blocked, posted as an attack push by the beast. */
@Mixin(HoglinBase.class)
public interface HoglinThrowEvents {
    @WrapOperation(method = "throwTarget", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;push(DDD)V"))
    private static void adapt$throwTarget(LivingEntity target, double x, double y, double z, Operation<Void> original,
                                          @Local(argsOnly = true, ordinal = 0) LivingEntity body) {
        if (!KnockbackHooks.active()) {
            original.call(target, x, y, z);
            return;
        }
        Vec3 impulse = KnockbackHooks.push(target, body, EntityKnockbackEvent.Cause.ENTITY_ATTACK, new Vec3(x, y, z));
        if (impulse != null) {
            original.call(target, impulse.x, impulse.y, impulse.z);
        }
    }
}
