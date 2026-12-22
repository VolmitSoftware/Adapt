package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.entity.EntityLifeHooks;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.event.entity.EntityLoadCrossbowEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A crossbow finishing its draw. Cancelled: nothing loads. A projectile set by a handler is loaded instead
 * of ammunition and nothing is taken from the inventory.
 */
@Mixin(CrossbowItem.class)
public abstract class CrossbowLoadEvents {
    @Shadow
    private static void addChargedProjectile(ItemStack crossbow, ItemStack projectile) {
    }

    @Inject(method = "tryLoadProjectiles", at = @At("HEAD"), cancellable = true)
    private static void adapt$loading(LivingEntity shooter, ItemStack crossbow, CallbackInfoReturnable<Boolean> callback) {
        EntityLoadCrossbowEvent event = EntityLifeHooks.crossbowLoading(shooter, crossbow);
        if (event == null) {
            return;
        }
        if (event.isCancelled()) {
            callback.setReturnValue(false);
        } else if (event.projectile() != null) {
            addChargedProjectile(crossbow, ModRefs.item(event.projectile()).copy());
            callback.setReturnValue(true);
        }
    }
}
