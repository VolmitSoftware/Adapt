package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * How sprites fly: {@code count} sprites take {@code travelTicks} along an arc of height {@code arc}. A non-null
 * {@code viewer} limits the flight to that one player; otherwise everyone in range sees it.
 */
@ApiStatus.Experimental
public record FlyInSpec(int count, int travelTicks, double arc, @Nullable Id arriveSound, @Nullable UUID viewer) {
  public static final FlyInSpec SINGLE = new FlyInSpec(1, 8, 0.6D, null);

  public FlyInSpec(int count, int travelTicks, double arc, @Nullable Id arriveSound) {
    this(count, travelTicks, arc, arriveSound, null);
  }

  public FlyInSpec onlyFor(PlayerRef player) {
    return new FlyInSpec(count, travelTicks, arc, arriveSound, player.uuid());
  }
}
