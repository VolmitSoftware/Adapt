package art.arcane.adapt.platform.event.player;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A player is about to travel through a nether or end portal. Cancelling keeps the player on this side. Mutable: to,
 * cancelled.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class PlayerPortalEvent extends PlayerEvent {
  private final Loc from;
  private Loc to;

  public PlayerPortalEvent(PlayerRef player, Loc from, @Nullable Loc to) {
    super(player);
    this.from = Objects.requireNonNull(from, "from");
    this.to = to;
  }

  /** Where the player enters the portal. */
  public Loc from() {
    return from;
  }

  /** Where the player arrives, or null when the platform resolves it after the event. */
  public @Nullable Loc to() {
    return to;
  }

  /** Sends the player somewhere else; any world. */
  public void setTo(Loc to) {
    this.to = Objects.requireNonNull(to, "to");
  }
}
