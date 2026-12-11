package art.arcane.adapt.mod.event;

import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import net.minecraft.world.inventory.FurnaceFuelSlot;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import org.junit.jupiter.api.Test;

import static art.arcane.adapt.platform.event.inventory.SlotKind.CONTAINER;
import static art.arcane.adapt.platform.event.inventory.SlotKind.CRAFTING;
import static art.arcane.adapt.platform.event.inventory.SlotKind.FUEL;
import static art.arcane.adapt.platform.event.inventory.SlotKind.RESULT;
import static art.arcane.adapt.platform.event.inventory.InventoryClickEvent.BundleTransfer.NONE;
import static art.arcane.adapt.platform.event.inventory.InventoryClickEvent.BundleTransfer.TO_CURSOR;
import static art.arcane.adapt.platform.event.inventory.InventoryClickEvent.BundleTransfer.TO_SLOT;
import static art.arcane.adapt.mod.event.ModEventMaps.StackContents.BUNDLE;
import static art.arcane.adapt.mod.event.ModEventMaps.StackContents.EMPTY;
import static art.arcane.adapt.mod.event.ModEventMaps.StackContents.OTHER;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every top slot of every vanilla menu gets the kind Paper's InventoryView.getSlotType reports for the same raw slot.
 * The top layouts are the same on 1.20.1, 1.21.1 and 26.x. A slot without a container stands for any slot over the
 * menu's own container; the output slots vanilla builds as anonymous classes are such slots too.
 */
class ModEventMapsTest {
    @Test
    void bundleContentsMoveInTheDirectionUsedByTheVanillaClick() {
        int occupiedButton = HookCompat.bundleOccupiedButton();
        assertEquals(TO_SLOT, ModEventMaps.bundleTransfer(EMPTY, BUNDLE, 1));
        assertEquals(TO_CURSOR, ModEventMaps.bundleTransfer(BUNDLE, EMPTY, 1));
        assertEquals(TO_SLOT, ModEventMaps.bundleTransfer(BUNDLE, OTHER, occupiedButton));
        assertEquals(TO_CURSOR, ModEventMaps.bundleTransfer(OTHER, BUNDLE, occupiedButton));
        assertEquals(TO_CURSOR, ModEventMaps.bundleTransfer(BUNDLE, BUNDLE, occupiedButton));
        assertEquals(NONE, ModEventMaps.bundleTransfer(OTHER, EMPTY, 1));
    }

    @Test
    void aVillagersTradeOutputIsTheResultAndBothCostsAreCrafting() {
        assertTop(InventoryKind.MERCHANT, CRAFTING, CRAFTING, RESULT);
        assertEquals(RESULT, ModEventMaps.slotKind(InventoryKind.MERCHANT, at(new MerchantResultSlot(null, null, null, 2, 136, 37), 2)));
    }

    @Test
    void theStonecutterOutputIsTheResult() {
        assertTop(InventoryKind.STONECUTTER, CRAFTING, RESULT);
    }

    @Test
    void theCartographyOutputIsTheResult() {
        assertTop(InventoryKind.CARTOGRAPHY, CRAFTING, CRAFTING, RESULT);
    }

    @Test
    void theLoomOutputFollowsBannerDyeAndPattern() {
        assertTop(InventoryKind.LOOM, CRAFTING, CRAFTING, CRAFTING, RESULT);
    }

    @Test
    void theGrindstoneOutputIsTheResult() {
        assertTop(InventoryKind.GRINDSTONE, CRAFTING, CRAFTING, RESULT);
    }

    @Test
    void theAnvilOutputIsTheResult() {
        assertTop(InventoryKind.ANVIL, CRAFTING, CRAFTING, RESULT);
    }

    @Test
    void theSmithingOutputFollowsTemplateBaseAndAddition() {
        assertTop(InventoryKind.SMITHING, CRAFTING, CRAFTING, CRAFTING, RESULT);
    }

    @Test
    void everyFurnaceHasInputFuelAndResult() {
        for (InventoryKind furnace : new InventoryKind[] {InventoryKind.FURNACE, InventoryKind.SMOKER, InventoryKind.BLAST_FURNACE}) {
            assertTop(furnace, CRAFTING, FUEL, RESULT);
            assertEquals(FUEL, ModEventMaps.slotKind(furnace, at(new FurnaceFuelSlot(null, null, 1, 56, 53), 1)), furnace.name());
            assertEquals(RESULT, ModEventMaps.slotKind(furnace, at(new FurnaceResultSlot(null, null, 2, 116, 35), 2)), furnace.name());
        }
    }

    @Test
    void theBrewingIngredientIsFuelAndTheBlazePowderSlotIsCrafting() {
        assertTop(InventoryKind.BREWING, CRAFTING, CRAFTING, CRAFTING, FUEL, CRAFTING);
    }

    @Test
    void enchantingAndBeaconSlotsAreCrafting() {
        assertTop(InventoryKind.ENCHANTING, CRAFTING, CRAFTING);
        assertTop(InventoryKind.BEACON, CRAFTING);
    }

    @Test
    void craftingGridsPutTheResultFirst() {
        for (InventoryKind grid : new InventoryKind[] {InventoryKind.CRAFTING, InventoryKind.WORKBENCH}) {
            assertEquals(RESULT, ModEventMaps.slotKind(grid, at(new ResultSlot(null, null, null, 0, 124, 35), 0)), grid.name());
            int cells = grid == InventoryKind.CRAFTING ? 4 : 9;
            for (int index = 1; index <= cells; index++) {
                assertEquals(CRAFTING, ModEventMaps.slotKind(grid, top(index)), grid + " slot " + index);
            }
        }
    }

    @Test
    void theCrafterGridIsContainer() {
        assertTop(InventoryKind.OTHER, CONTAINER, CONTAINER, CONTAINER, CONTAINER, CONTAINER, CONTAINER, CONTAINER, CONTAINER, CONTAINER);
    }

    @Test
    void storageSlotsAreContainers() {
        for (InventoryKind storage : new InventoryKind[] {InventoryKind.CHEST, InventoryKind.ENDER_CHEST, InventoryKind.BARREL,
            InventoryKind.SHULKER_BOX, InventoryKind.HOPPER, InventoryKind.DISPENSER}) {
            for (int index = 0; index < 27; index++) {
                assertEquals(CONTAINER, ModEventMaps.slotKind(storage, top(index)), storage + " slot " + index);
            }
        }
    }

    private static void assertTop(InventoryKind view, SlotKind... expected) {
        for (int index = 0; index < expected.length; index++) {
            assertEquals(expected[index], ModEventMaps.slotKind(view, top(index)), view + " slot " + index);
        }
    }

    private static Slot top(int index) {
        return at(new Slot(null, index, 0, 0, Slot.Section.CONTAINER), index);
    }

    private static Slot at(Slot slot, int index) {
        slot.index = index;
        return slot;
    }
}
