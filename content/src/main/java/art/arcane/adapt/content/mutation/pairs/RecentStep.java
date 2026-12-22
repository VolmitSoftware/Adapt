package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * The ground step a player last took, read from their move events. The server velocity of a walking player holds none
 * of their walk, and a tick that brought no move packet reads as no movement, so a step stays current for a few ticks.
 */
public final class RecentStep {
  /** How long a step stays current: three ticks, past the empty ticks between batched move packets. */
  public static final long HOLD_MILLIS = 150L;

  private final Map<UUID, Step> steps;

  /** {@code steps} comes from the owner's player state. */
  public RecentStep(Map<UUID, Step> steps) {
    this.steps = steps;
  }

  /** Call from a {@link PlayerMoveEvent} handler: keeps the move's horizontal step when it moved the player at all. */
  public void record(PlayerMoveEvent e) {
    Loc from = e.from();
    Loc to = e.to();
    if (to == null || from.world() != to.world()) {
      return;
    }
    Vec3 step = new Vec3(to.x() - from.x(), 0D, to.z() - from.z());
    if (step.lengthSquared() > 0D) {
      steps.put(e.player().uuid(), new Step(step, System.currentTimeMillis()));
    }
  }

  /** The player's last horizontal step, in blocks per move, or zero once it is older than {@link #HOLD_MILLIS}. */
  public Vec3 step(PlayerRef player) {
    Step step = steps.get(player.uuid());
    return step == null || System.currentTimeMillis() - step.at() > HOLD_MILLIS ? Vec3.ZERO : step.step();
  }

  /**
   * The player stood on the ground at their last move: the edge that ends an airtime. Riding, flying and gliding never
   * count as standing.
   */
  public static boolean grounded(PlayerRef player) {
    return player.isOnGround() && player.vehicle() == null && !player.isFlying() && !player.isGliding();
  }

  /** A horizontal step and when it was taken. */
  public record Step(Vec3 step, long at) {
  }
}
