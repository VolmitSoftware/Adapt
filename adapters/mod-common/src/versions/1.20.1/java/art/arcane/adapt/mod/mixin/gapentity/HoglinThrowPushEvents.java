package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.entity.HoglinThrows;
import art.arcane.adapt.mod.event.entity.KnockbackHooks;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The push a marked hoglin or zoglin toss gives its target, posted as an attack push by the beast. */
@Mixin(Entity.class)
public abstract class HoglinThrowPushEvents {
    @Inject(method = "push(DDD)V", at = @At("HEAD"), cancellable = true)
    private void adapt$hoglinThrow(double x, double y, double z, CallbackInfo callback) {
        Entity self = (Entity) (Object) this;
        Entity beast = HoglinThrows.claim(self);
        if (beast == null) {
            return;
        }
        Vec3 impulse = KnockbackHooks.push(self, beast, EntityKnockbackEvent.Cause.ENTITY_ATTACK, new Vec3(x, y, z));
        callback.cancel();
        if (impulse != null) {
            self.push(impulse.x, impulse.y, impulse.z);
        }
    }
}
