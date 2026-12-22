package art.arcane.adapt.platform.event.player;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * Mending is about to repair a player's item from an experience orb. Cancelling skips the repair; the orb's experience
 * then goes to the player. Mutable: repair, cancelled.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class PlayerItemMendEvent extends PlayerEvent {
  private final ItemRef item;
  private int repair;

  public PlayerItemMendEvent(PlayerRef player, ItemRef item, int repair) {
    super(player);
    this.item = Objects.requireNonNull(item, "item");
    this.repair = repair;
  }

  /** The item being repaired. */
  public ItemRef item() {
    return item;
  }

  /** Durability points to restore. */
  public int repair() {
    return repair;
  }

  /** Changes the durability restored; negative values become 0. */
  public void setRepair(int repair) {
    this.repair = Math.max(0, repair);
  }
}
