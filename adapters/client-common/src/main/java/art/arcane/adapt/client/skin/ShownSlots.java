package art.arcane.adapt.client.skin;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Places a skinned container's client slots on the window its skin shows: slots in rows the skin leaves off go
 * inactive, so they draw nothing and take no hover or click, and the player's rows move up under the last row kept.
 * A {@link SkinStage} places them freely instead ({@link #place}). Only the client's copies move; slot indices, and so
 * every click the server gets, stay the container's own.
 */
final class ShownSlots {
    private final AbstractContainerMenu menu;
    private final SkinPlan.Window container;
    private final List<Slot> original;

    ShownSlots(AbstractContainerMenu menu, SkinPlan.Window container) {
        this.menu = Objects.requireNonNull(menu, "menu");
        this.container = Objects.requireNonNull(container, "container");
        this.original = List.copyOf(new ArrayList<>(menu.slots));
    }

    void show(SkinPlan.Window shown) {
        int lift = container.inventoryY() - shown.inventoryY();
        for (int index = 0; index < original.size(); index++) {
            Slot slot = original.get(index);
            Slot placed = slot;
            if (index < container.size()) {
                if (index >= shown.size()) {
                    placed = inactive(slot);
                }
            } else if (lift != 0) {
                placed = new Slot(slot.container, slot.getContainerSlot(), slot.x, slot.y - lift, slot.getSection());
            }
            placed.index = slot.index;
            menu.slots.set(index, placed);
        }
    }

    /**
     * Places the slots where {@code stage} puts them: each container slot at its spot, or inactive without one, and the
     * player's inventory and hotbar moved as one block to the stage's inventory corner.
     */
    void place(StageLayout stage) {
        int moveX = stage.inventoryX() - SkinPlan.CHEST_X;
        int moveY = stage.inventoryY() - container.inventoryY();
        for (int index = 0; index < original.size(); index++) {
            Slot slot = original.get(index);
            Slot placed;
            if (index < container.size()) {
                StageLayout.Spot spot = stage.slots().get(index);
                placed = spot == null ? inactive(slot) : new Slot(slot.container, slot.getContainerSlot(), spot.x(), spot.y(), slot.getSection());
            } else {
                placed = new Slot(slot.container, slot.getContainerSlot(), slot.x + moveX, slot.y + moveY, slot.getSection());
            }
            placed.index = slot.index;
            menu.slots.set(index, placed);
        }
    }

    private static Slot inactive(Slot slot) {
        return new Slot(slot.container, slot.getContainerSlot(), slot.x, slot.y, slot.getSection()) {
            @Override
            public boolean isActive() {
                return false;
            }
        };
    }
}
