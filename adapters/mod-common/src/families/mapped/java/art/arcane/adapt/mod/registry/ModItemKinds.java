package art.arcane.adapt.mod.registry;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ShieldItem;
import org.jetbrains.annotations.Nullable;

/** Registered items that keep their base's equipment use: a shield blocks, a chestplate is worn. */
final class ModItemKinds {
    private static final Id SHIELD = Id.minecraft("shield");
    private static final Id NETHERITE_CHESTPLATE = Id.minecraft("netherite_chestplate");
    private static final int SHIELD_DURABILITY = 336;
    private static final int NETHERITE_CHESTPLATE_DURABILITY = 592;

    private ModItemKinds() {
    }

    /** The item for {@code definition} when its base is equipment, built on {@code properties}; null otherwise. */
    static @Nullable Item equipment(CustomItem.Definition<?> definition, Item.Properties properties) {
        Id base = definition.baseItem();
        int durability = definition.maxDamage();
        if (SHIELD.equals(base)) {
            return new ShieldItem(properties.durability(durability > 0 ? durability : SHIELD_DURABILITY));
        }
        if (NETHERITE_CHESTPLATE.equals(base)) {
            properties.durability(durability > 0 ? durability : NETHERITE_CHESTPLATE_DURABILITY).fireResistant();
            return new ArmorItem(ArmorMaterials.NETHERITE, ArmorItem.Type.CHESTPLATE, properties);
        }
        return null;
    }
}
