package art.arcane.adapt.mod.platform.item;

import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ArmorStats;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The armor slot and armor values this Minecraft version's items report, as the armor rules read them. */
class ModArmorTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void armorReportsItsSlotAndItsArmorAndToughnessThere() {
        ItemStack chestplate = new ItemStack(Items.DIAMOND_CHESTPLATE);

        assertEquals(EquipmentSlot.CHEST, ModArmor.slot(chestplate));
        assertEquals(new ArmorStats(8D, 2D), ModArmor.stats(chestplate, EquipmentSlot.CHEST));
        assertEquals(EquipmentSlot.HEAD, ModArmor.slot(new ItemStack(Items.TURTLE_HELMET)));
        assertEquals(new ArmorStats(1D, 0D), ModArmor.stats(new ItemStack(Items.LEATHER_BOOTS), EquipmentSlot.FEET));
    }

    @Test
    void armorAddsNothingOutsideItsOwnSlot() {
        assertEquals(ArmorStats.NONE, ModArmor.stats(new ItemStack(Items.DIAMOND_CHESTPLATE), EquipmentSlot.HEAD));
        assertEquals(ArmorStats.NONE, ModArmor.stats(new ItemStack(Items.IRON_BOOTS), EquipmentSlot.MAIN_HAND));
    }

    @Test
    void wearablesThatAreNotArmorReportASlotButNoArmor() {
        assertEquals(EquipmentSlot.CHEST, ModArmor.slot(new ItemStack(Items.ELYTRA)));
        assertFalse(ModArmor.stats(new ItemStack(Items.ELYTRA), EquipmentSlot.CHEST).grantsArmor());
        assertEquals(EquipmentSlot.HEAD, ModArmor.slot(new ItemStack(Items.CARVED_PUMPKIN)));
        assertFalse(ModArmor.stats(new ItemStack(Items.CARVED_PUMPKIN), EquipmentSlot.HEAD).grantsArmor());
        assertEquals(EquipmentSlot.HEAD, ModArmor.slot(new ItemStack(Items.ZOMBIE_HEAD)));
    }

    @Test
    void itemsWornNowhereHaveNoArmorSlot() {
        assertNull(ModArmor.slot(new ItemStack(Items.STICK)));
        assertNull(ModArmor.slot(new ItemStack(Items.SHIELD)));
        assertNull(ModArmor.slot(ItemStack.EMPTY));
        assertEquals(ArmorStats.NONE, ModArmor.stats(ItemStack.EMPTY, EquipmentSlot.CHEST));
    }
}
