package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.entity.SpawnHooks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Slime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Slimes and magma cubes split while being removed here, so the smaller ones spawn as a conversion of the parent. */
@Mixin(Slime.class)
public abstract class SlimeSplitEvents {
    @Inject(method = "remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", at = @At("HEAD"))
    private void adapt$splitting(Entity.RemovalReason reason, CallbackInfo callback) {
        SpawnHooks.converting((Mob) (Object) this);
    }

    @Inject(method = "remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", at = @At("RETURN"))
    private void adapt$split(Entity.RemovalReason reason, CallbackInfo callback) {
        SpawnHooks.converted();
    }
}
