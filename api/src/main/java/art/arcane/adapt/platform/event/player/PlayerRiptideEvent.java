package art.arcane.adapt.platform.event.player;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A player launched with a Riptide trident, whether vanilla or an ability started the spin. Read-only. */
@ApiStatus.AvailableSince("1.0.0")
public final class PlayerRiptideEvent extends AdaptEvent {
  private final PlayerRef player;
  private final ItemRef trident;
  private final Vec3 velocity;

  public PlayerRiptideEvent(PlayerRef player, ItemRef trident, Vec3 velocity) {
    this.player = Objects.requireNonNull(player, "player");
    this.trident = Objects.requireNonNull(trident, "trident");
    this.velocity = Objects.requireNonNull(velocity, "velocity");
  }

  /** The launching player. */
  public PlayerRef player() {
    return player;
  }

  /** The trident. */
  public ItemRef trident() {
    return trident;
  }

  /** Launch velocity in blocks per tick. */
  public Vec3 velocity() {
    return velocity;
  }
}
