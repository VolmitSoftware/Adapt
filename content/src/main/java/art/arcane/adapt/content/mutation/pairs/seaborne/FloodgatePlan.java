package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * The cells a Floodgate job changes, laid into a build batch. A drain runs layer by layer from the surface down, each
 * layer walling its open edge cells before it drains, so a job that runs out of wall blocks stops before it drains
 * water the sea would refill. A flood fills each column bottom up to eye level.
 */
final class FloodgatePlan {
  private static final Id WATER = Id.minecraft("water");
  private static final Id LAVA = Id.minecraft("lava");
  private static final String WATERLOGGED = "waterlogged";
  private static final Set<Id> PLANTS = Set.of(Id.minecraft("kelp"), Id.minecraft("kelp_plant"),
      Id.minecraft("seagrass"), Id.minecraft("tall_seagrass"));
  private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);

  private int steps;
  private int walls;
  private boolean wallsWanted;
  private int top;
  private int bottom;

  private FloodgatePlan() {
  }

  /** Steps laid into the batch. */
  int steps() {
    return steps;
  }

  /** Edge cells walled. */
  int walls() {
    return walls;
  }

  /** Whether an open edge needed a wall and the off hand held no block to build it. */
  boolean unwalled() {
    return wallsWanted;
  }

  /** The highest layer the job touches. */
  int top() {
    return top;
  }

  /** The lowest layer the job touches. */
  int bottom() {
    return bottom;
  }

  /**
   * Drains the water in {@code rect}'s footprint from its surface down to the floor, at most {@code depth} layers,
   * walling open edge cells with {@code wall} paid as {@code unit}. Cells the player may not change are left out.
   */
  static FloodgatePlan drain(Adaptation<?> owner, PlayerRef player, ArchitectChalkLine.Rect rect, int depth,
                             @Nullable BlockStateRef wall, ItemRef unit, BuildBatch.Builder batch) {
    FloodgatePlan plan = new FloodgatePlan();
    WorldRef world = rect.world();
    int high = Math.min(world.maxHeight() - 1, Math.max(rect.max().y(), (int) Math.floor(player.eyeLocation().y())));
    int low = Math.max(world.minHeight(), rect.min().y() - depth);
    int surface = surface(world, rect, high, low);
    if (surface < low) {
      return plan;
    }
    int width = rect.max().x() - rect.min().x() + 1;
    int length = rect.max().z() - rect.min().z() + 1;
    boolean[][] reached = new boolean[width][length];
    boolean[][] floored = new boolean[width][length];
    int last = Math.max(world.minHeight(), surface - depth + 1);
    plan.top = surface;
    plan.bottom = surface;
    for (int y = surface; y >= last; y--) {
      List<BlockRef> walled = new ArrayList<>();
      List<BlockRef> drained = new ArrayList<>();
      for (int dx = 0; dx < width; dx++) {
        for (int dz = 0; dz < length; dz++) {
          if (floored[dx][dz]) {
            continue;
          }
          BlockRef cell = world.blockAt(rect.min().x() + dx, y, rect.min().z() + dz);
          if (!wet(cell)) {
            floored[dx][dz] = reached[dx][dz] && !cell.isAir();
            continue;
          }
          reached[dx][dz] = true;
          plan.bottom = y;
          if (!"true".equals(cell.state().property(WATERLOGGED)) && open(world, rect, cell)) {
            plan.wallsWanted |= wall == null;
            if (wall != null && owner.canBlockPlace(player, cell.location())
                && (!PLANTS.contains(cell.type()) || owner.canBlockBreak(player, cell.location()))) {
              walled.add(cell);
            }
          } else if (owner.canBlockBreak(player, cell.location())) {
            drained.add(cell);
          }
        }
      }
      for (BlockRef cell : walled) {
        if (PLANTS.contains(cell.type())) {
          batch.breakWith(cell, 0, (ItemRef held) -> true);
        }
        batch.place(cell, wall, unit);
        plan.walls++;
        plan.steps++;
      }
      for (BlockRef cell : drained) {
        if (PLANTS.contains(cell.type())) {
          batch.breakWith(cell, 0, (ItemRef held) -> true);
        }
        batch.drain(cell);
        plan.steps++;
      }
    }
    return plan;
  }

  /**
   * Floods every open cell of {@code rect}'s footprint from eye level down to the floor, at most {@code depth} deep,
   * lowest layer first.
   */
  static FloodgatePlan flood(Adaptation<?> owner, PlayerRef player, ArchitectChalkLine.Rect rect, int depth,
                             BuildBatch.Builder batch) {
    FloodgatePlan plan = new FloodgatePlan();
    WorldRef world = rect.world();
    int eye = Math.min(world.maxHeight() - 1, (int) Math.floor(player.eyeLocation().y()));
    int last = Math.max(world.minHeight(), eye - depth + 1);
    List<BlockRef> cells = new ArrayList<>();
    for (int x = rect.min().x(); x <= rect.max().x(); x++) {
      for (int z = rect.min().z(); z <= rect.max().z(); z++) {
        for (int y = eye; y >= last; y--) {
          BlockRef cell = world.blockAt(x, y, z);
          if (!floodable(cell)) {
            break;
          }
          if (owner.canBlockPlace(player, cell.location())) {
            cells.add(cell);
          }
        }
      }
    }
    cells.sort(Comparator.comparingInt(BlockRef::y));
    for (BlockRef cell : cells) {
      batch.flood(cell);
      plan.steps++;
    }
    plan.top = eye;
    plan.bottom = cells.isEmpty() ? eye : cells.getFirst().y();
    return plan;
  }

  /** The highest layer from {@code high} down to {@code low} holding water anywhere in the footprint. */
  private static int surface(WorldRef world, ArchitectChalkLine.Rect rect, int high, int low) {
    for (int y = high; y >= low; y--) {
      for (int x = rect.min().x(); x <= rect.max().x(); x++) {
        for (int z = rect.min().z(); z <= rect.max().z(); z++) {
          if (wet(world.blockAt(x, y, z))) {
            return y;
          }
        }
      }
    }
    return low - 1;
  }

  /** A water block, a waterlogged block or an underwater plant. */
  static boolean wet(BlockRef block) {
    return WATER.equals(block.type()) || "true".equals(block.state().property(WATERLOGGED)) || PLANTS.contains(block.type());
  }

  /** Whether water outside the footprint touches the cell's side and would flow back in once it is drained. */
  private static boolean open(WorldRef world, ArchitectChalkLine.Rect rect, BlockRef cell) {
    for (BlockFace side : SIDES) {
      int x = cell.x() + side.dx();
      int z = cell.z() + side.dz();
      boolean outside = x < rect.min().x() || x > rect.max().x() || z < rect.min().z() || z > rect.max().z();
      if (outside && wet(world.blockAt(x, cell.y(), z))) {
        return true;
      }
    }
    return false;
  }

  /** Air, a replaceable block, flowing water or a dry block that can hold water. */
  private static boolean floodable(BlockRef cell) {
    if (cell.isAir() || "false".equals(cell.state().property(WATERLOGGED))) {
      return true;
    }
    if (WATER.equals(cell.type())) {
      String level = cell.state().property("level");
      return level != null && !"0".equals(level);
    }
    return cell.isReplaceable() && !LAVA.equals(cell.type());
  }
}
