package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

/**
 * How items fly: {@code count} real item models take {@code travelTicks} along an arc of height {@code arc}, land
 * where {@code end} says and turn as {@code orientation} says. A non-null {@code viewer} limits the flight to that one
 * player; otherwise everyone in range sees it.
 */
@ApiStatus.Experimental
public record FlyInSpec(int count, int travelTicks, double arc, @Nullable Id arriveSound, FlightEnd end,
                        Orientation orientation, @Nullable UUID viewer) {
  public static final FlyInSpec SINGLE = new FlyInSpec(1, 8, 0.6D, null);
  /** A slow, high lift that drifts down into the hand, as something rising out of water. */
  public static final FlyInSpec FLOAT = new FlyInSpec(1, 12, 1.0D, null);

  /**
   * Where a flight to an entity lands. A flight to a world spot lands on the spot: whole for every end but
   * {@link #POINT}, which shrinks into it.
   */
  public enum FlightEnd {
    /** The main-hand side at hotbar height: feet + 0.9, 0.35 to the side, 0.3 forward; shrinks into the hand. */
    HAND,
    /** The same point on the off-hand side. */
    OFF_HAND,
    /** In front of the target's head, below its eyes, as food into a mouth; shrinks into it. */
    MOUTH,
    /** The target point itself, such as a rift tear; shrinks into it. */
    POINT
  }

  /** How the item model turns in flight. */
  public enum Orientation {
    /** Turns about the vertical, 18 degrees a tick. */
    SPIN,
    /** Points the tip of the item sprite, its top-right corner, along the path, as an arrow flies. */
    NOSE_FIRST
  }

  public FlyInSpec {
    Objects.requireNonNull(end, "end");
    Objects.requireNonNull(orientation, "orientation");
  }

  public FlyInSpec(int count, int travelTicks, double arc, @Nullable Id arriveSound) {
    this(count, travelTicks, arc, arriveSound, FlightEnd.HAND, Orientation.SPIN, null);
  }

  public FlyInSpec onlyFor(PlayerRef player) {
    return new FlyInSpec(count, travelTicks, arc, arriveSound, end, orientation, player.uuid());
  }

  public FlyInSpec endingAt(FlightEnd landing) {
    return new FlyInSpec(count, travelTicks, arc, arriveSound, landing, orientation, viewer);
  }

  public FlyInSpec turning(Orientation turn) {
    return new FlyInSpec(count, travelTicks, arc, arriveSound, end, turn, viewer);
  }
}
