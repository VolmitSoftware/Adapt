package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.ModEnchantLevelPort;
import art.arcane.adapt.mod.platform.ModConversions;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Applies enchantment level hooks where effects walk a stack's enchantments directly. A hook can raise or lower a
 * present enchantment here but not remove it: the walk visits it at level 1 at least.
 */
@Mixin(EnchantmentHelper.class)
public abstract class EnchantIterationEvents {
    @ModifyArg(method = "runIterationOnItem(Lnet/minecraft/world/item/ItemStack;"
        + "Lnet/minecraft/world/item/enchantment/EnchantmentHelper$EnchantmentVisitor;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper$EnchantmentVisitor;"
                + "accept(Lnet/minecraft/core/Holder;I)V"), index = 1)
    private static int adapt$itemLevel(Holder<Enchantment> enchantment, int level,
                                       @Local(argsOnly = true) ItemStack piece) {
        return hooked(piece, enchantment, level);
    }

    @ModifyArg(method = "runIterationOnItem(Lnet/minecraft/world/item/ItemStack;"
        + "Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/entity/LivingEntity;"
        + "Lnet/minecraft/world/item/enchantment/EnchantmentHelper$EnchantmentInSlotVisitor;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper$EnchantmentInSlotVisitor;"
                + "accept(Lnet/minecraft/core/Holder;ILnet/minecraft/world/item/enchantment/EnchantedItemInUse;)V"),
        index = 1)
    private static int adapt$slotLevel(Holder<Enchantment> enchantment, int level, EnchantedItemInUse item) {
        return hooked(item.itemStack(), enchantment, level);
    }

    private static int hooked(ItemStack stack, Holder<Enchantment> enchantment, int level) {
        if (ModEnchantLevelPort.idle()) {
            return level;
        }
        return Math.max(1, ModEnchantLevelPort.level(stack, ModConversions.enchantmentId(enchantment), level));
    }
}
