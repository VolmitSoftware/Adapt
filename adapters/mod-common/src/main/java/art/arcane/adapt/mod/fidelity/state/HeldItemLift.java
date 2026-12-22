package art.arcane.adapt.mod.fidelity.state;

import art.arcane.adapt.mod.mixin.fidelity.ItemSwapAccess;
import net.minecraft.world.entity.player.Player;

/**
 * A left click that hits nothing restarts the item swap timer, and the first-person hand sinks out of view and climbs
 * back over the item's attack delay. Only the hand height reads that timer, so filling it lifts the item straight back
 * without touching the attack charge.
 */
public final class HeldItemLift {
    private HeldItemLift() {
    }

    public static void raise(Player player) {
        ItemSwapAccess swap = (ItemSwapAccess) player;
        int full = (int) Math.ceil(player.getCurrentItemAttackStrengthDelay());
        if (swap.adapt$itemSwapTicker() < full) {
            swap.adapt$setItemSwapTicker(full);
        }
    }
}
