package art.arcane.adapt.client.skin;

import java.util.Map;

/**
 * Where a {@link SkinStage} puts a skinned container's slots, in container pixels: each spot is the top-left of a slot's
 * 16x16 item. A container slot without a spot is hidden. The player's inventory keeps its 9 by 3 grid and hotbar with its
 * first item at ({@code inventoryX}, {@code inventoryY}).
 */
public record StageLayout(int width, int height, Map<Integer, Spot> slots, int inventoryX, int inventoryY) {
    public StageLayout {
        slots = Map.copyOf(slots);
    }

    public record Spot(int x, int y) {
    }

    /** Top of the hotbar items under the inventory. */
    public int hotbarY() {
        return inventoryY + (3 * SkinPlan.CELL) + 4;
    }
}
