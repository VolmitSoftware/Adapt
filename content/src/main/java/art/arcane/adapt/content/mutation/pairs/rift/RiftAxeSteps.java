package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Where the Rift and Axes blinks set the player down: beside a creature, or under a stuck axe. */
final class RiftAxeSteps {
  private static final double GAP = 0.8D;
  private static final double[] RISES = {0D, -1D, 1D};
  private static final int RING_SPOTS = 4;

  private RiftAxeSteps() {
  }

  /**
   * A spot just in front of {@code creature} on the side facing {@code player}, turned to face it; a free spot in the
   * ring round it when that side is blocked; null when neither has room.
   */
  static @Nullable Loc beside(PlayerRef player, LivingRef creature) {
    Loc at = creature.location();
    Vec3 toward = player.location().position().subtract(at.position()).withY(0D);
    Vec3 side = toward.lengthSquared() < 1.0E-4D ? player.location().direction().withY(0D).multiply(-1D) : toward;
    if (side.lengthSquared() > 1.0E-4D) {
      Loc spot = at.add(side.normalize().multiply((creature.width() * 0.5D) + GAP));
      if (RiftBlinkPath.isSafeDestination(spot, player.height())) {
        return facing(spot, at);
      }
    }
    List<Loc> ring = RiftArrivals.safeSpots(at, RING_SPOTS);
    return ring.isEmpty() ? null : facing(ring.getFirst(), at);
  }

  /** The block spot at {@code point} the player fits in, else the one below or above it; null when none has room. */
  static @Nullable Loc standAt(PlayerRef player, Loc point) {
    Loc feet = new Loc(point.world(), point.x(), Math.floor(point.y()), point.z(), player.location().yaw(), 0F);
    for (double rise : RISES) {
      Loc spot = feet.add(0D, rise, 0D);
      if (RiftBlinkPath.isSafeDestination(spot, player.height())) {
        return spot;
      }
    }
    return null;
  }

  /** {@code spot} turned level toward {@code target}. */
  static Loc facing(Loc spot, Loc target) {
    Vec3 look = target.position().subtract(spot.position());
    return spot.withRotation((float) Math.toDegrees(Math.atan2(-look.x(), look.z())), 0F);
  }
}
