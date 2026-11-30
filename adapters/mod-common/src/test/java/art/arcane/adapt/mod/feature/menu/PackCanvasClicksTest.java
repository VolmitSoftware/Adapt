package art.arcane.adapt.mod.feature.menu;

import art.arcane.adapt.platform.menu.ClickKind;
import net.minecraft.world.inventory.ContainerInput;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackCanvasClicksTest {
    private static final int SIX_ROWS = 54 + PackCanvasMenu.LOWER_SLOTS;

    @Test
    void everyCanvasSlotMapsClickKinds() {
        for (int slot : new int[] {0, 53, 54, 80, 89}) {
            assertEquals(ClickKind.LEFT, AdaptChestMenu.kind(slot, SIX_ROWS, 0, ContainerInput.PICKUP));
            assertEquals(ClickKind.RIGHT, AdaptChestMenu.kind(slot, SIX_ROWS, 1, ContainerInput.PICKUP));
            assertEquals(ClickKind.SHIFT_LEFT, AdaptChestMenu.kind(slot, SIX_ROWS, 0, ContainerInput.QUICK_MOVE));
            assertEquals(ClickKind.SHIFT_RIGHT, AdaptChestMenu.kind(slot, SIX_ROWS, 1, ContainerInput.QUICK_MOVE));
            assertEquals(ClickKind.NUMBER_KEY, AdaptChestMenu.kind(slot, SIX_ROWS, 4, ContainerInput.SWAP));
            assertEquals(ClickKind.SWAP_OFFHAND, AdaptChestMenu.kind(slot, SIX_ROWS, 40, ContainerInput.SWAP));
            assertEquals(ClickKind.DROP, AdaptChestMenu.kind(slot, SIX_ROWS, 0, ContainerInput.THROW));
            assertEquals(ClickKind.CONTROL_DROP, AdaptChestMenu.kind(slot, SIX_ROWS, 1, ContainerInput.THROW));
            assertEquals(ClickKind.DOUBLE_CLICK, AdaptChestMenu.kind(slot, SIX_ROWS, 0, ContainerInput.PICKUP_ALL));
            assertEquals(ClickKind.MIDDLE, AdaptChestMenu.kind(slot, SIX_ROWS, 2, ContainerInput.CLONE));
        }
    }

    @Test
    void outsideAndDragsMapToNothing() {
        assertNull(AdaptChestMenu.kind(90, SIX_ROWS, 0, ContainerInput.PICKUP));
        assertNull(AdaptChestMenu.kind(-999, SIX_ROWS, 0, ContainerInput.THROW));
        assertNull(AdaptChestMenu.kind(60, SIX_ROWS, 1, ContainerInput.QUICK_CRAFT));
        assertNull(AdaptChestMenu.kind(60, SIX_ROWS, 2, ContainerInput.PICKUP));
    }

    @Test
    void chestWindowsRouteOnlyTheirOwnSlots() {
        assertEquals(ClickKind.LEFT, AdaptChestMenu.kind(26, 27, 0, ContainerInput.PICKUP));
        assertNull(AdaptChestMenu.kind(27, 27, 0, ContainerInput.PICKUP));
    }

    @Test
    void freePlayerInventoryLetsPlainClicksThroughBelowTheChest() {
        int total = 27 + PackCanvasMenu.LOWER_SLOTS;
        assertTrue(AdaptChestMenu.allowsPlayerInventoryClick(27, 27, total, 0, ContainerInput.PICKUP));
        assertTrue(AdaptChestMenu.allowsPlayerInventoryClick(62, 27, total, 1, ContainerInput.PICKUP));
        assertFalse(AdaptChestMenu.allowsPlayerInventoryClick(26, 27, total, 0, ContainerInput.PICKUP));
        assertFalse(AdaptChestMenu.allowsPlayerInventoryClick(30, 27, total, 0, ContainerInput.QUICK_MOVE));
        assertFalse(AdaptChestMenu.allowsPlayerInventoryClick(30, 27, total, 0, ContainerInput.SWAP));
        assertFalse(AdaptChestMenu.allowsPlayerInventoryClick(total, 27, total, 0, ContainerInput.PICKUP));
    }

    @Test
    void shiftClicksInThePlayersRowsMapToInventorySlots() {
        int total = 27 + 36;
        assertEquals(9, AdaptChestMenu.shiftedInventorySlot(27, 27, total, ContainerInput.QUICK_MOVE));
        assertEquals(35, AdaptChestMenu.shiftedInventorySlot(53, 27, total, ContainerInput.QUICK_MOVE));
        assertEquals(0, AdaptChestMenu.shiftedInventorySlot(54, 27, total, ContainerInput.QUICK_MOVE));
        assertEquals(8, AdaptChestMenu.shiftedInventorySlot(62, 27, total, ContainerInput.QUICK_MOVE));
        assertEquals(-1, AdaptChestMenu.shiftedInventorySlot(26, 27, total, ContainerInput.QUICK_MOVE));
        assertEquals(-1, AdaptChestMenu.shiftedInventorySlot(30, 27, total, ContainerInput.PICKUP));
        assertEquals(-1, AdaptChestMenu.shiftedInventorySlot(total, 27, total, ContainerInput.QUICK_MOVE));
    }
}
