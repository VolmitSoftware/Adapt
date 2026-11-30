package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/** The 3 by 3 face a dig belongs to, oriented by where the player looks, with the cells nearest the dig first. */
final class Faces {
  private static final float STEEP = 60F;

  private Faces() {
  }

  /** The eight cells around {@code dug} in the face the player looks into, edges before corners. */
  static List<BlockRef> around(PlayerRef player, BlockRef dug) {
    int[][] offsets = offsets(player);
    List<BlockRef> cells = new ArrayList<>(8);
    for (int[] offset : offsets) {
      cells.add(dug.relative(offset[0], offset[1], offset[2]));
    }
    return cells;
  }

  /** One step deeper along the look, from {@code dug}. */
  static BlockRef behind(PlayerRef player, BlockRef dug) {
    Loc at = player.location();
    if (Math.abs(at.pitch()) > STEEP) {
      return dug.relative(0, at.pitch() > 0F ? -1 : 1, 0);
    }
    double yaw = Math.toRadians(at.yaw());
    double dx = -Math.sin(yaw);
    double dz = Math.cos(yaw);
    return Math.abs(dx) > Math.abs(dz) ? dug.relative(dx > 0 ? 1 : -1, 0, 0) : dug.relative(0, 0, dz > 0 ? 1 : -1);
  }

  private static int[][] offsets(PlayerRef player) {
    Loc at = player.location();
    if (Math.abs(at.pitch()) > STEEP) {
      return new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {1, 0, 1}, {1, 0, -1}, {-1, 0, 1}, {-1, 0, -1}};
    }
    double yaw = Math.toRadians(at.yaw());
    boolean alongX = Math.abs(Math.sin(yaw)) > Math.abs(Math.cos(yaw));
    return alongX
        ? new int[][]{{0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 1}, {0, 1, -1}, {0, -1, 1}, {0, -1, -1}}
        : new int[][]{{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}};
  }
}
