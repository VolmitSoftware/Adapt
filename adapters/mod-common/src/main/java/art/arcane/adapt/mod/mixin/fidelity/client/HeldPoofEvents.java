package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.hold.HoldClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips the death puff of a creature the local player holds in first person, where it would fill the view. */
@Mixin(LivingEntity.class)
public abstract class HeldPoofEvents {
    @Inject(method = "makePoofParticles", at = @At("HEAD"), cancellable = true, require = 0)
    private void adapt$heldPoof(CallbackInfo callback) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (entity.level().isClientSide() && Minecraft.getInstance().options.getCameraType().isFirstPerson()
                && HoldClient.heldByLocal(entity.getId())) {
            callback.cancel();
        }
    }
}
