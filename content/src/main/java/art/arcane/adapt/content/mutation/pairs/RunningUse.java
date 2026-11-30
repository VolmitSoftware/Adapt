package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Whether an item use (a drink, a meal, a bow draw) began at a run. The client stops sprinting and slows to a walk
 * while it uses an item, so the sprint has to be read when the use starts, on the right click, not when it finishes.
 */
public final class RunningUse {
  /** Longest use counted, from the right click to its finish: a bow held fully drawn for a while still counts. */
  public static final long MOST_MILLIS = 4_000L;

  private final Map<UUID, Start> starts;

  /** {@code starts} comes from the owner's player state. */
  public RunningUse(Map<UUID, Start> starts) {
    this.starts = starts;
  }

  /** Call from a {@link PlayerInteractEvent} handler: marks a right click with a matching item made at a sprint. */
  public void mark(PlayerInteractEvent e, Predicate<PlayerInteractEvent> item) {
    InteractAction action = e.action();
    PlayerRef player = e.player();
    if (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK) {
      return;
    }
    if (player.isSprinting() && item.test(e)) {
      Vec3 moved = player.movement();
      starts.put(player.uuid(), new Start(System.currentTimeMillis(), Math.sqrt((moved.x() * moved.x()) + (moved.z() * moved.z()))));
    } else {
      starts.remove(player.uuid());
    }
  }

  /** The run the player's current use began at, spent by this call; null when it did not begin at a sprint. */
  public @Nullable Start take(PlayerRef player) {
    Start start = starts.remove(player.uuid());
    return start != null && System.currentTimeMillis() - start.at() <= MOST_MILLIS ? start : null;
  }

  /** When the use began and the player's ground speed then, in blocks per tick. */
  public record Start(long at, double speed) {
  }
}
