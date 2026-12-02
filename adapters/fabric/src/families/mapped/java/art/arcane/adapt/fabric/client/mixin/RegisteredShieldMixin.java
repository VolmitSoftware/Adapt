package art.arcane.adapt.fabric.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import art.arcane.adapt.fabric.RegisteredShields;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla before 26.x wears out and axe-disables only the vanilla shield; Forge already patches both for every shield,
 * Fabric does not, so Adapt's registered shields would block for free and could be raised again after an axe hit.
 */
@Mixin(Player.class)
public abstract class RegisteredShieldMixin {
    @WrapOperation(method = "hurtCurrentlyUsedShield", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;is(Lnet/minecraft/world/item/Item;)Z", ordinal = 0))
    private boolean adapt$adaptShieldWears(ItemStack stack, Item shield, Operation<Boolean> original) {
        return original.call(stack, shield) || RegisteredShields.adapt(stack);
    }

    @WrapOperation(method = "disableShield", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemCooldowns;addCooldown(Lnet/minecraft/world/item/Item;I)V"))
    private void adapt$disableAdaptShield(ItemCooldowns cooldowns, Item shield, int ticks, Operation<Void> original) {
        original.call(cooldowns, shield, ticks);
        ItemStack held = ((Player) (Object) this).getUseItem();
        if (RegisteredShields.adapt(held)) {
            original.call(cooldowns, held.getItem(), ticks);
        }
    }
}
