package art.arcane.adapt.content.adaptation.agility.motion;

import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Sets the velocity of a player an ability pushes on their own account. Where kernels run, the client applies it
 * through the push kernel so the move is never corrected back; elsewhere it is a plain velocity change.
 */
public final class MotionPush {
  private static final Id OWNER = Id.adapt("agility/push");
  private static final MotionGrant KERNEL = MotionGrant.of(AgilityMotionIds.KERNEL_PUSH);

  private MotionPush() {
  }

  /** Replaces the player's velocity with {@code velocity}. */
  public static void velocity(PlayerRef player, Vec3 velocity) {
    if (!send(player, velocity, false)) {
      player.setVelocity(velocity);
    }
  }

  /** Adds {@code push} to the player's velocity. */
  public static void add(PlayerRef player, Vec3 push) {
    if (!send(player, push, true)) {
      player.setVelocity(player.velocity().add(push));
    }
  }

  /**
   * Moves the player by {@code offset} at once on their own client, so a short teleport needs no server snap; false
   * where kernels do not run, and the caller teleports as before.
   */
  public static boolean blink(PlayerRef player, Vec3 offset) {
    return relay(player, offset, Map.of("blink", 1.0D));
  }

  /**
   * Sets the player's velocity with collision dropped for {@code ticks}, so the move passes through blocks on the
   * client; false where kernels do not run.
   */
  public static boolean phase(PlayerRef player, Vec3 velocity, int ticks) {
    return relay(player, velocity, Map.of("phase", (double) ticks));
  }

  private static boolean send(PlayerRef player, Vec3 velocity, boolean add) {
    return relay(player, velocity, Map.of("add", add ? 1.0D : 0.0D));
  }

  private static boolean relay(PlayerRef player, Vec3 vector, Map<String, Double> mode) {
    if (!MotionGrant.live()) {
      return false;
    }
    Map<String, Double> scalars = new HashMap<>(mode);
    scalars.put("x", vector.x());
    scalars.put("y", vector.y());
    scalars.put("z", vector.z());
    KERNEL.sync(player, OWNER, new MotionTuning(1, scalars));
    KERNEL.charge(player, 1, 0);
    return true;
  }
}
