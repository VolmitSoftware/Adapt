package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.motion.GravityPort;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.RestoreReason;
import art.arcane.adapt.api.motion.ShiftSpec;
import art.arcane.adapt.api.motion.Turn;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gravity Shift where the platform has no gravity frames: the vanilla gravity attribute turned negative, so the player
 * falls up onto the ceiling and every client predicts it. Vanilla gravity has no sideways direction, so the only frame
 * is the ceiling, and any turn from there returns to world gravity.
 */
final class ArchitectCeilingGravity implements GravityPort {
  static final Orientation CEILING = new Orientation(BlockFace.UP, 0);
  private static final String SLOT = "ceiling";
  /** Multiplies gravity by -1, so a ceiling pulls as hard as the floor did. */
  private static final double FLIP = -2.0D;

  private final String owner;
  private final Set<UUID> flipped = ConcurrentHashMap.newKeySet();

  ArchitectCeilingGravity(String owner) {
    this.owner = owner;
  }

  @Override
  public boolean available() {
    return !AdaptAttributeService.get().isEmulated(Attributes.GRAVITY);
  }

  @Override
  public Orientation of(PlayerRef player) {
    return flipped.contains(player.uuid()) ? CEILING : Orientation.WORLD;
  }

  @Override
  public boolean turn(PlayerRef player, Turn turn, ShiftSpec spec) {
    if (flipped.contains(player.uuid())) {
      restore(player, RestoreReason.HOME);
      return true;
    }
    if (!available() || spec.faceReach() > 0.0D && !ceilingWithin(player, spec.faceReach())) {
      return false;
    }
    AdaptAttributeService.get().apply(player, owner, SLOT, Attributes.GRAVITY, FLIP, AttributeOperation.ADD_MULTIPLIED_TOTAL);
    flipped.add(player.uuid());
    return true;
  }

  @Override
  public int depth(PlayerRef player) {
    return flipped.contains(player.uuid()) ? 1 : 0;
  }

  @Override
  public void restore(PlayerRef player, RestoreReason reason) {
    if (flipped.remove(player.uuid())) {
      AdaptAttributeService.get().remove(player, owner, SLOT, Attributes.GRAVITY);
    }
  }

  private static boolean ceilingWithin(PlayerRef player, double reach) {
    Box box = player.boundingBox();
    Vec3 center = new Vec3((box.minX() + box.maxX()) / 2.0D, (box.minY() + box.maxY()) / 2.0D, (box.minZ() + box.maxZ()) / 2.0D);
    double half = (box.maxY() - box.minY()) / 2.0D;
    return player.world().rayTraceBlockHit(center, Vec3.UP, half + reach, false) != null;
  }
}
