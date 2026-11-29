package art.arcane.adapt.mod.platform.item;

import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.platform.item.ArmorStats;
import com.google.common.collect.Multimap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;

/**
 * Armor slot and armor values of a stack: the entity equipment slot rule, which Forge routes through the item's own
 * equipment slot hook, and the stack's attribute modifiers with the loader's item hooks.
 */
final class ModArmor {
    private ModArmor() {
    }

    static art.arcane.adapt.platform.entity.@Nullable EquipmentSlot slot(ItemStack stack) {
        return stack.isEmpty() ? null : armorSlot(LivingEntity.getEquipmentSlotForItem(stack));
    }

    static ArmorStats stats(ItemStack stack, art.arcane.adapt.platform.entity.EquipmentSlot slot) {
        if (stack.isEmpty() || !slot.isArmor()) {
            return ArmorStats.NONE;
        }
        Multimap<Attribute, AttributeModifier> modifiers = stack.getAttributeModifiers(ModConversions.slot(slot));
        return new ArmorStats(flat(modifiers.get(Attributes.ARMOR)), flat(modifiers.get(Attributes.ARMOR_TOUGHNESS)));
    }

    private static double flat(Collection<AttributeModifier> modifiers) {
        double total = 0D;
        for (AttributeModifier modifier : modifiers) {
            if (modifier.getOperation() == AttributeModifier.Operation.ADDITION) {
                total += modifier.getAmount();
            }
        }
        return total;
    }

    private static art.arcane.adapt.platform.entity.@Nullable EquipmentSlot armorSlot(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> art.arcane.adapt.platform.entity.EquipmentSlot.HEAD;
            case CHEST -> art.arcane.adapt.platform.entity.EquipmentSlot.CHEST;
            case LEGS -> art.arcane.adapt.platform.entity.EquipmentSlot.LEGS;
            case FEET -> art.arcane.adapt.platform.entity.EquipmentSlot.FEET;
            default -> null;
        };
    }
}
