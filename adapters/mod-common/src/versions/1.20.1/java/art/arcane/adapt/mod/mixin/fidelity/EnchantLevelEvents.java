package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.ModEnchantLevelPort;
import art.arcane.adapt.mod.platform.ModConversions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets enchantment level hooks change the level read from a stack. */
@Mixin(EnchantmentHelper.class)
public abstract class EnchantLevelEvents {
    @Inject(method = "getItemEnchantmentLevel", at = @At("RETURN"), cancellable = true)
    private static void adapt$level(Enchantment enchantment, ItemStack stack,
                                    CallbackInfoReturnable<Integer> callback) {
        if (ModEnchantLevelPort.idle()) {
            return;
        }
        int level = ModEnchantLevelPort.level(stack,
            ModConversions.enchantmentId(BuiltInRegistries.ENCHANTMENT.wrapAsHolder(enchantment)), callback.getReturnValueI());
        if (level != callback.getReturnValueI()) {
            callback.setReturnValue(level);
        }
    }
}
