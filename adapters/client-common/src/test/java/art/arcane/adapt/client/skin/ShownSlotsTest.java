package art.arcane.adapt.client.skin;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShownSlotsTest {
    private static final int CHEST = 54;
    private static final int PLAYER = 36;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void rowsTheSkinLeavesOffGoInactiveAndThePlayersRowsMoveUpUnderTheLastRowKept() {
        Menu menu = new Menu();
        ShownSlots slots = new ShownSlots(menu, SkinPlan.Window.chest(6));
        Slot kept = menu.slots.get(17);
        int lift = SkinPlan.Window.chest(6).inventoryY() - SkinPlan.Window.chest(2).inventoryY();

        slots.show(SkinPlan.Window.chest(2));

        assertSame(kept, menu.slots.get(17));
        assertFalse(menu.slots.get(18).isActive());
        assertFalse(menu.slots.get(CHEST - 1).isActive());
        Slot hotbar = menu.slots.get(CHEST + PLAYER - 1);
        assertTrue(hotbar.isActive());
        assertEquals(menu.original(CHEST + PLAYER - 1).y - lift, hotbar.y);
        for (int index = 0; index < CHEST + PLAYER; index++) {
            assertEquals(index, menu.slots.get(index).index);
            assertEquals(menu.original(index).getContainerSlot(), menu.slots.get(index).getContainerSlot());
        }
    }

    @Test
    void showingTheWholeWindowAgainPutsBackEverySlotTheContainerOpenedWith() {
        Menu menu = new Menu();
        ShownSlots slots = new ShownSlots(menu, SkinPlan.Window.chest(6));
        slots.show(SkinPlan.Window.chest(1));

        slots.show(SkinPlan.Window.chest(6));

        for (int index = 0; index < CHEST + PLAYER; index++) {
            assertSame(menu.original(index), menu.slots.get(index));
        }
    }

    @Test
    void aStagePutsEachContainerSlotAtItsSpotHidesTheRestAndMovesThePlayersSlotsAsOneBlock() {
        Menu menu = new Menu();
        ShownSlots slots = new ShownSlots(menu, SkinPlan.Window.chest(6));
        StageLayout stage = new StageLayout(296, 240, Map.of(3, new StageLayout.Spot(42, 37)), 68, 130);
        int moveY = 130 - SkinPlan.Window.chest(6).inventoryY();

        slots.place(stage);

        Slot placed = menu.slots.get(3);
        assertEquals(42, placed.x);
        assertEquals(37, placed.y);
        assertTrue(placed.isActive());
        assertFalse(menu.slots.get(0).isActive());
        assertFalse(menu.slots.get(CHEST - 1).isActive());
        Slot first = menu.slots.get(CHEST);
        assertEquals(68, first.x);
        assertEquals(130, first.y);
        Slot last = menu.slots.get(CHEST + PLAYER - 1);
        assertEquals(68 + (8 * 18), last.x);
        assertEquals(menu.original(CHEST + PLAYER - 1).y + moveY, last.y);
        for (int index = 0; index < CHEST + PLAYER; index++) {
            assertEquals(index, menu.slots.get(index).index);
            assertEquals(menu.original(index).getContainerSlot(), menu.slots.get(index).getContainerSlot());
        }
    }

    @Test
    void aRetitleMustMatchTheVisibleActiveMenusIdAndType() {
        Menu visible = new Menu(MenuType.GENERIC_9x3, 4);
        assertTrue(SkinScreens.sameContainer(visible, visible, MenuType.GENERIC_9x3, 4));
        assertFalse(SkinScreens.sameContainer(visible, visible, MenuType.SHULKER_BOX, 4));
        assertFalse(SkinScreens.sameContainer(visible, visible, MenuType.GENERIC_9x3, 5));
        Menu reused = new Menu(MenuType.GENERIC_9x3, 4);
        assertFalse(SkinScreens.sameContainer(visible, reused, MenuType.GENERIC_9x3, 4));
    }

    private static final class Menu extends AbstractContainerMenu {
        private final Slot[] original = new Slot[CHEST + PLAYER];

        Menu() {
            this(null, 1);
        }

        Menu(MenuType<?> type, int id) {
            super(type, id);
            Container container = new Empty();
            for (int index = 0; index < CHEST; index++) {
                original[index] = addSlot(new Slot(container, index, 8 + (index % 9) * 18, 18 + (index / 9) * 18, Slot.Section.CONTAINER));
            }
            int inventoryY = SkinPlan.Window.chest(6).inventoryY();
            for (int index = 0; index < PLAYER; index++) {
                original[CHEST + index] = addSlot(new Slot(container, CHEST + index, 8 + (index % 9) * 18, inventoryY + (index / 9) * 18, Slot.Section.INVENTORY));
            }
        }

        Slot original(int index) {
            return original[index];
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }
    }

    private static final class Empty implements Container {
        @Override
        public int getContainerSize() {
            return CHEST + PLAYER;
        }

        @Override
        public boolean isEmpty() {
            return true;
        }

        @Override
        public ItemStack getItem(int slot) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ItemStack removeItem(int slot, int count) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setChanged() {
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public void clearContent() {
        }
    }
}
