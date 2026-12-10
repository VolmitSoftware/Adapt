package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The Mastery of Tunneler, Hasty Excavator, Shovel Drop to Inventory and OMNI - T.O.O.L.: Tunneler's plane lines up
 * with the block face the player hit instead of following the look's pitch.
 */
public final class Groundbreaker {
  public static final Id ID = Id.adapt("excavation/groundbreaker");
  public static final List<Id> MEMBERS = List.of(ExcavationTunneler.ID, ExcavationHaste.ID, ExcavationDropToInventory.ID,
      ExcavationOmniTool.ID);

  private Groundbreaker() {
  }

  /** The face of {@code block} the player's look strikes; null without the Mastery or when the look misses it. */
  static @Nullable BlockFace struckFace(ExcavationTunneler tunneler, PlayerRef player, BlockRef block) {
    if (!tunneler.mastery(player, ID)) {
      return null;
    }
    Loc eye = player.eyeLocation();
    Vec3 center = block.center().position();
    BlockHit hit = block.world().rayTraceBlockHit(eye.position(), eye.direction(),
        eye.position().distance(center) + 1D, false);
    if (hit == null || !hit.block().pos().equals(block.pos())) {
      return null;
    }
    if (hit.face() != null) {
      return hit.face();
    }
    Vec3 offset = hit.position().subtract(center);
    double x = Math.abs(offset.x());
    double y = Math.abs(offset.y());
    double z = Math.abs(offset.z());
    if (y >= x && y >= z) {
      return offset.y() > 0 ? BlockFace.UP : BlockFace.DOWN;
    }
    if (x >= z) {
      return offset.x() > 0 ? BlockFace.EAST : BlockFace.WEST;
    }
    return offset.z() > 0 ? BlockFace.SOUTH : BlockFace.NORTH;
  }
}
