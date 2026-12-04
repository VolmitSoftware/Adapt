package art.arcane.adapt.content.skill;

import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/**
 * Lifts a walking player onto a ledge the server sees coming, for versions without the step height attribute. A ledge
 * counts when its collision top rises above the vanilla step and no higher than the vanilla step plus the extra step,
 * and the player fits standing on it.
 */
final class LedgeStep {
  static final double VANILLA_STEP = 0.6D;
  private static final double HALF_WIDTH = 0.3D;
  private static final double LOOKAHEAD = 0.3D;
  private static final double MIN_MOVE = 1.0E-3D;
  private static final double EPSILON = 1.0E-4D;

  private LedgeStep() {
  }

  /**
   * Where the player moving from {@code from} to {@code to} stands once lifted onto the ledge ahead, or null when
   * there is none to climb.
   */
  static @Nullable Loc destination(Loc from, Loc to, double extraStep, double height) {
    double dx = to.x() - from.x();
    double dz = to.z() - from.z();
    double length = Math.sqrt(dx * dx + dz * dz);
    if (extraStep <= 0D || length < MIN_MOVE || !to.sameWorld(from)) {
      return null;
    }
    double reach = HALF_WIDTH + LOOKAHEAD;
    double probeX = to.x() + dx / length * reach;
    double probeZ = to.z() + dz / length * reach;
    double feet = to.y();
    double maxRise = VANILLA_STEP + extraStep;
    WorldRef world = to.world();
    double top = Double.NEGATIVE_INFINITY;
    int column = (int) Math.floor(feet);
    for (int y = column; y <= (int) Math.floor(feet + maxRise); y++) {
      for (Box box : world.blockAt((int) Math.floor(probeX), y, (int) Math.floor(probeZ)).collisionBoxes()) {
        if (probeX >= box.minX() && probeX <= box.maxX() && probeZ >= box.minZ() && probeZ <= box.maxZ()
            && box.maxY() > feet + EPSILON) {
          top = Math.max(top, box.maxY());
        }
      }
    }
    double rise = top - feet;
    if (rise <= VANILLA_STEP + EPSILON || rise > maxRise + EPSILON) {
      return null;
    }
    Loc lifted = new Loc(world, probeX, top, probeZ, to.yaw(), to.pitch());
    return fits(world, new Box(probeX - HALF_WIDTH, top, probeZ - HALF_WIDTH,
        probeX + HALF_WIDTH, top + height, probeZ + HALF_WIDTH)) ? lifted : null;
  }

  private static boolean fits(WorldRef world, Box body) {
    for (int x = (int) Math.floor(body.minX()); x <= (int) Math.floor(body.maxX()); x++) {
      for (int y = (int) Math.floor(body.minY() - 1D); y <= (int) Math.floor(body.maxY()); y++) {
        for (int z = (int) Math.floor(body.minZ()); z <= (int) Math.floor(body.maxZ()); z++) {
          for (Box box : world.blockAt(x, y, z).collisionBoxes()) {
            if (box.overlaps(body)) {
              return false;
            }
          }
        }
      }
    }
    return true;
  }
}
