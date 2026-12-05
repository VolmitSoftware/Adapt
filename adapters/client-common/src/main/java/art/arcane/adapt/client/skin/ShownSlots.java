package art.arcane.adapt.client.skin;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Places a skinned container's client slots on the window its skin shows: slots in rows the skin leaves off go
 * inactive, so they draw nothing and take no hover or click, and the player's rows move up under the last row kept.
 * Only the client's copies move; slot indices, and so every click the server gets, stay the container's own.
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
                    placed = new Slot(slot.container, slot.getContainerSlot(), slot.x, slot.y) {
                        @Override
                        public boolean isActive() {
                            return false;
                        }
                    };
                }
            } else if (lift != 0) {
                placed = new Slot(slot.container, slot.getContainerSlot(), slot.x, slot.y - lift);
            }
            placed.index = slot.index;
            menu.slots.set(index, placed);
        }
    }
}
