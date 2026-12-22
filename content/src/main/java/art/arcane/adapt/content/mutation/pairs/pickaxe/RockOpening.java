package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The open cross section of a tunnel or cave mouth in natural rock, read from the plane in front of a player. A plane
 * counts when the air cells joining the ones in front of the player stay inside the size caps and every cell around
 * them is natural rock.
 */
final class RockOpening {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id DEEPSLATE = Id.minecraft("deepslate");
  private static final Id NETHERRACK = Id.minecraft("netherrack");
  private static final Id BASALT = Id.minecraft("basalt");
  private static final Id BLACKSTONE = Id.minecraft("blackstone");
  private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
  private static final double CELL_HALF_WIDTH = 0.45D;
  private static final double CELL_HALF_HEIGHT = 0.5D;

  private RockOpening() {
  }

  /** The cells that close the opening and the rock each is cut from, in a stable order. */
  record Closure(List<BlockRef> cells, Map<BlockRef, Id> materials, int width, int height, Vec3 center, Vec3 facing) {
  }

  /**
   * The opening the player faces within {@code reach} blocks, at most {@code maxWidth} by {@code maxHeight} and
   * {@code maxCells} cells, or null when none is there.
   */
  static @Nullable Closure read(PlayerRef player, int reach, int maxWidth, int maxHeight, int maxCells) {
    Loc origin = player.location();
    Vec3 look = origin.direction().withY(0D);
    if (look.lengthSquared() < 1.0E-6D) {
      return null;
    }
    boolean alongX = Math.abs(look.x()) >= Math.abs(look.z());
    int stepX = alongX ? (look.x() > 0D ? 1 : -1) : 0;
    int stepZ = alongX ? 0 : (look.z() > 0D ? 1 : -1);
    int lateralX = alongX ? 0 : 1;
    int lateralZ = alongX ? 1 : 0;
    WorldRef world = origin.world();
    int feetX = origin.blockX();
    int feetY = origin.blockY();
    int feetZ = origin.blockZ();
    for (int distance = 1; distance <= reach; distance++) {
      Plane plane = new Plane(world, feetX + stepX * distance, feetY, feetZ + stepZ * distance, lateralX, lateralZ);
      if (!plane.air(0, 0) && !plane.air(0, 1)) {
        return null;
      }
      Closure closure = plane.flood(maxWidth, maxHeight, maxCells, new Vec3(stepX, 0D, stepZ));
      if (closure != null) {
        return closure;
      }
    }
    return null;
  }

  /** The plug block an opening's rock becomes: the rock itself, or the plain rock of its kind for ores and odd stones. */
  static Id plugMaterial(Id rock) {
    if (LivingWall.SHAPE_MATERIALS.contains(rock) && !TINTED_GLASS.equals(rock)) {
      return rock;
    }
    String path = rock.path();
    if (path.contains("deepslate")) {
      return DEEPSLATE;
    }
    if (path.startsWith("nether_") || path.startsWith("ancient_") || path.startsWith("netherrack")) {
      return NETHERRACK;
    }
    if (path.contains("basalt")) {
      return BASALT;
    }
    if (path.contains("blackstone")) {
      return BLACKSTONE;
    }
    return STONE;
  }

  static boolean natural(BlockRef block) {
    Id type = block.type();
    boolean rock = PickaxeSignals.NATURAL_ROCK.contains(type)
        || (LivingWall.SHAPE_MATERIALS.contains(type) && !TINTED_GLASS.equals(type));
    return rock && !Mutations.farmed(block);
  }

  /** One vertical plane across the way the player faces: u runs along it, v up from the feet. */
  private record Plane(WorldRef world, int x, int y, int z, int lateralX, int lateralZ) {
    BlockRef at(int u, int v) {
      return world.blockAt(x + lateralX * u, y + v, z + lateralZ * u);
    }

    boolean air(int u, int v) {
      return at(u, v).isAir();
    }

    @Nullable Closure flood(int maxWidth, int maxHeight, int maxCells, Vec3 facing) {
      Set<Long> seen = new HashSet<>();
      Deque<int[]> queue = new ArrayDeque<>();
      List<int[]> open = new ArrayList<>();
      for (int v = 0; v <= 1; v++) {
        if (air(0, v) && seen.add(key(0, v))) {
          queue.add(new int[]{0, v});
        }
      }
      int minU = 0;
      int maxU = 0;
      int minV = 0;
      int maxV = 1;
      while (!queue.isEmpty()) {
        int[] cell = queue.poll();
        open.add(cell);
        minU = Math.min(minU, cell[0]);
        maxU = Math.max(maxU, cell[0]);
        minV = Math.min(minV, cell[1]);
        maxV = Math.max(maxV, cell[1]);
        if (open.size() > maxCells || maxU - minU + 1 > maxWidth || maxV - minV + 1 > maxHeight) {
          return null;
        }
        for (int[] step : STEPS) {
          int u = cell[0] + step[0];
          int v = cell[1] + step[1];
          if (air(u, v)) {
            if (seen.add(key(u, v))) {
              queue.add(new int[]{u, v});
            }
          }
        }
      }
      return close(open, seen, facing, maxU - minU + 1, maxV - minV + 1);
    }

    private @Nullable Closure close(List<int[]> open, Set<Long> seen, Vec3 facing, int width, int height) {
      Map<Long, Id> rim = new LinkedHashMap<>();
      for (int[] cell : open) {
        for (int[] step : STEPS) {
          int u = cell[0] + step[0];
          int v = cell[1] + step[1];
          if (seen.contains(key(u, v)) || rim.containsKey(key(u, v))) {
            continue;
          }
          BlockRef edge = at(u, v);
          if (!natural(edge)) {
            return null;
          }
          rim.put(key(u, v), plugMaterial(edge.type()));
        }
      }
      List<BlockRef> cells = new ArrayList<>();
      Map<BlockRef, Id> materials = new HashMap<>();
      double sumX = 0D;
      double sumZ = 0D;
      int lowest = Integer.MAX_VALUE;
      for (int[] cell : open) {
        BlockRef block = at(cell[0], cell[1]);
        if (occupied(block)) {
          continue;
        }
        cells.add(block);
        materials.put(block, nearest(rim, cell));
        sumX += block.x() + 0.5D;
        sumZ += block.z() + 0.5D;
        lowest = Math.min(lowest, block.y());
      }
      if (cells.isEmpty()) {
        return null;
      }
      Vec3 center = new Vec3(sumX / cells.size(), lowest, sumZ / cells.size());
      return new Closure(cells, materials, width, height, center, facing);
    }

    private boolean occupied(BlockRef block) {
      Vec3 middle = block.center().position();
      return !world.entitiesIn(Box.around(middle, CELL_HALF_WIDTH, CELL_HALF_HEIGHT, CELL_HALF_WIDTH),
          (EntityRef entity) -> entity instanceof LivingRef).isEmpty();
    }

    private static Id nearest(Map<Long, Id> rim, int[] cell) {
      Id best = STONE;
      int bestDistance = Integer.MAX_VALUE;
      for (Map.Entry<Long, Id> edge : rim.entrySet()) {
        int u = (int) (edge.getKey() >> 32);
        int v = (int) (long) edge.getKey();
        int distance = Math.abs(u - cell[0]) + Math.abs(v - cell[1]);
        if (distance < bestDistance) {
          bestDistance = distance;
          best = edge.getValue();
        }
      }
      return best;
    }

    private static long key(int u, int v) {
      return ((long) u << 32) | (v & 0xFFFFFFFFL);
    }
  }
}
