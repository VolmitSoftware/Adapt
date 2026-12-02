package art.arcane.adapt.mod.registry;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/** Registered items that keep their base's equipment use: a shield blocks, a chestplate is worn. */
final class ModItemKinds {
    private static final Id SHIELD = Id.minecraft("shield");
    private static final Id NETHERITE_CHESTPLATE = Id.minecraft("netherite_chestplate");
    private static final int SHIELD_DURABILITY = 336;

    private ModItemKinds() {
    }

    /** The item for {@code definition} when its base is equipment, built on {@code properties}; null otherwise. */
    static @Nullable Item equipment(CustomItem.Definition<?> definition, Item.Properties properties) {
        Id base = definition.baseItem();
        int durability = definition.maxDamage();
        if (SHIELD.equals(base)) {
            properties.durability(durability > 0 ? durability : SHIELD_DURABILITY)
                    .component(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY)
                    .repairable(ItemTags.WOODEN_TOOL_MATERIALS)
                    .equippableUnswappable(EquipmentSlot.OFFHAND)
                    .delayedComponent(DataComponents.BLOCKS_ATTACKS, context -> new BlocksAttacks(0.25F, 1.0F,
                            List.of(new BlocksAttacks.DamageReduction(90.0F, Optional.empty(), 0.0F, 1.0F)),
                            new BlocksAttacks.ItemDamageFunction(3.0F, 1.0F, 1.0F),
                            Optional.of(context.getOrThrow(DamageTypeTags.BYPASSES_SHIELD)),
                            Optional.of(SoundEvents.SHIELD_BLOCK), Optional.of(SoundEvents.SHIELD_BREAK)))
                    .component(DataComponents.BREAK_SOUND, SoundEvents.SHIELD_BREAK);
            return new ShieldItem(properties);
        }
        if (NETHERITE_CHESTPLATE.equals(base)) {
            properties.humanoidArmor(ArmorMaterials.NETHERITE, ArmorType.CHESTPLATE).fireResistant();
            if (durability > 0) {
                properties.durability(durability);
            }
            return new Item(properties);
        }
        return null;
    }
}
