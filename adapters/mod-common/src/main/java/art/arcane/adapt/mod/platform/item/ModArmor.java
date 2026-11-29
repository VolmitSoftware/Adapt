package art.arcane.adapt.mod.platform.item;

import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.platform.item.ArmorStats;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import org.jetbrains.annotations.Nullable;

/** Armor slot and armor values of a stack: the equippable component and the stack's attribute modifiers. */
final class ModArmor {
    private ModArmor() {
    }

    static art.arcane.adapt.platform.entity.@Nullable EquipmentSlot slot(ItemStack stack) {
        Equippable equippable = stack.isEmpty() ? null : stack.get(DataComponents.EQUIPPABLE);
        return equippable == null ? null : armorSlot(equippable.slot());
    }

    static ArmorStats stats(ItemStack stack, art.arcane.adapt.platform.entity.EquipmentSlot slot) {
        if (stack.isEmpty() || !slot.isArmor()) {
            return ArmorStats.NONE;
        }
        double[] totals = new double[2];
        stack.forEachModifier(ModConversions.slot(slot), (Holder<Attribute> attribute, AttributeModifier modifier) -> {
            if (modifier.operation() != AttributeModifier.Operation.ADD_VALUE) {
                return;
            }
            if (attribute.value() == Attributes.ARMOR.value()) {
                totals[0] += modifier.amount();
            } else if (attribute.value() == Attributes.ARMOR_TOUGHNESS.value()) {
                totals[1] += modifier.amount();
            }
        });
        return new ArmorStats(totals[0], totals[1]);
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
