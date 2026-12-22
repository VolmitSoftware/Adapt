package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.PlayerHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Mending repairing an item from an experience orb. Cancelled: the item is not repaired. */
@Mixin(ExperienceOrb.class)
public abstract class ItemMendEvents {
    @WrapOperation(method = "repairPlayerItems", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;setDamageValue(I)V"))
    private void adapt$mending(ItemStack item, int damage, Operation<Void> original, @Local(argsOnly = true) ServerPlayer player) {
        int repair = PlayerHooks.mending(player, item, item.getDamageValue() - damage);
        if (repair >= 0) {
            original.call(item, Math.max(0, item.getDamageValue() - repair));
        }
    }
}
