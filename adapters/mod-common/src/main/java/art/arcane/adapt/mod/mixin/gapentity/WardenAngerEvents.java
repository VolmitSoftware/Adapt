package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.entity.EntityLifeHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.warden.AngerManagement;
import net.minecraft.world.entity.monster.warden.Warden;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** A warden's anger at a suspect rising. Cancelled: the anger stays where it was. */
@Mixin(Warden.class)
public abstract class WardenAngerEvents {
    @Unique
    private static final int ADAPT$MAX_ANGER = 150;

    @WrapOperation(method = "increaseAngerAt(Lnet/minecraft/world/entity/Entity;IZ)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/monster/warden/AngerManagement;increaseAnger(Lnet/minecraft/world/entity/Entity;I)I"))
    private int adapt$angering(AngerManagement anger, Entity target, int amount, Operation<Integer> original) {
        int before = anger.getActiveAnger(target);
        int after = Math.max(0, Math.min(before + amount, ADAPT$MAX_ANGER));
        int result = EntityLifeHooks.wardenAnger((Warden) (Object) this, target, before, after);
        if (result < 0) {
            return before;
        }
        return original.call(anger, target, result - before);
    }
}
