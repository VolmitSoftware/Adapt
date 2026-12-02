package art.arcane.adapt.fabric.client.mixin;

import art.arcane.adapt.fabric.RegisteredShields;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * On 1.20.1 a mob's axe hit disables only the vanilla shield; this lets it disable Adapt's shields too. 1.21.1 routes
 * mob hits through {@code Player.disableShield}, so these targets are absent there.
 */
@Mixin(Mob.class)
public abstract class RegisteredShieldMobMixin {
    @WrapOperation(method = "maybeDisableShield", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;is(Lnet/minecraft/world/item/Item;)Z", ordinal = 0))
    private boolean adapt$adaptShieldDisables(ItemStack stack, Item shield, Operation<Boolean> original) {
        return original.call(stack, shield) || RegisteredShields.adapt(stack);
    }

    @WrapOperation(method = "maybeDisableShield", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemCooldowns;addCooldown(Lnet/minecraft/world/item/Item;I)V"))
    private void adapt$coolAdaptShield(ItemCooldowns cooldowns, Item shield, int ticks, Operation<Void> original,
                                       @Local(argsOnly = true, ordinal = 1) ItemStack blocking) {
        original.call(cooldowns, shield, ticks);
        if (RegisteredShields.adapt(blocking)) {
            original.call(cooldowns, blocking.getItem(), ticks);
        }
    }
}
