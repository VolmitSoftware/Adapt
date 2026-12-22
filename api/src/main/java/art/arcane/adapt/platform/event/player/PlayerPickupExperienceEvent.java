package art.arcane.adapt.platform.event.player;

import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A player is about to absorb an experience orb. Cancelling leaves the orb in the world. */
@ApiStatus.AvailableSince("1.0.0")
public final class PlayerPickupExperienceEvent extends PlayerEvent {
  private final ExperienceOrbRef orb;

  public PlayerPickupExperienceEvent(PlayerRef player, ExperienceOrbRef orb) {
    super(player);
    this.orb = Objects.requireNonNull(orb, "orb");
  }

  /** The orb. */
  public ExperienceOrbRef orb() {
    return orb;
  }
}
