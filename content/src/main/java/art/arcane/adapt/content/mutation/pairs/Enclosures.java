package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Finds the closed room around a point: a bounded flood of the open cells from an interior seed, a few per tick on
 * the seed's region thread, that fails when it reaches open sky, grows past a cap or crosses a region border.
 */
public final class Enclosures {
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};

  /** {@code glassRoofCounts} lets glass close a room from above; without it a glass ceiling reads as open sky. */
  public record Rules(int maxCells, int cellsPerTick, boolean glassRoofCounts) {
  }

  /**
   * A closed room: the box around its open cells, how many there are, the blocks that close it, their count per block
   * type and their count per player who placed them ({@link OwnedPlacements}); natural blocks count for no one.
   */
  public record Room(Box bounds, int interior, List<BlockRef> shell, Map<Id, Integer> shellCounts,
                     Map<UUID, Integer> shellByOwner) {
  }

  private Enclosures() {
  }

  /**
   * Floods from {@code seed} and completes with its room, or with null when the seed is not open, the flood reaches
   * open sky, passes {@code maxCells} or leaves the seed's region. Completes on the seed's region thread.
   */
  public static CompletableFuture<@Nullable Room> find(PlayerRef owner, BlockRef seed, Rules rules) {
    CompletableFuture<@Nullable Room> result = new CompletableFuture<>();
    if (rules.maxCells() < 1 || !open(seed)) {
      result.complete(null);
      return result;
    }
    Flood flood = new Flood(seed, rules, result);
    if (AdaptApi.scheduler().owns(seed.location()) && flood.step()) {
      return result;
    }
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatAt(seed.location(), () -> {
      if (flood.step()) {
        TaskHandle handle = task.get();
        if (handle != null) {
          handle.cancel();
        }
      }
    }, 1, 1));
    return result;
  }

  private static boolean open(BlockRef block) {
    return block.isPassable() && !block.isLiquid();
  }

  private static boolean glass(BlockRef block) {
    return block.type().path().contains("glass");
  }

  private static final class Flood {
    private final WorldRef world;
    private final Rules rules;
    private final CompletableFuture<@Nullable Room> result;
    private final Deque<BlockRef> frontier = new ArrayDeque<>();
    private final Set<BlockPos> seen = new HashSet<>();
    private final Set<BlockPos> shellSeen = new HashSet<>();
    private final List<BlockRef> shell = new ArrayList<>();
    private final List<BlockRef> ceiling = new ArrayList<>();
    private int interior;
    private int minX = Integer.MAX_VALUE;
    private int minY = Integer.MAX_VALUE;
    private int minZ = Integer.MAX_VALUE;
    private int maxX = Integer.MIN_VALUE;
    private int maxY = Integer.MIN_VALUE;
    private int maxZ = Integer.MIN_VALUE;

    private Flood(BlockRef seed, Rules rules, CompletableFuture<@Nullable Room> result) {
      this.world = seed.world();
      this.rules = rules;
      this.result = result;
      frontier.add(seed);
      seen.add(seed.pos());
    }

    /** Floods up to the per-tick share; true once the result is complete. */
    private boolean step() {
      if (result.isDone()) {
        return true;
      }
      int budget = Math.max(1, rules.cellsPerTick());
      while (budget-- > 0) {
        BlockRef cell = frontier.pollFirst();
        if (cell == null) {
          return finish();
        }
        if (!AdaptApi.scheduler().owns(cell.location()) || cell.y() > world.highestBlockY(cell.x(), cell.z())
            || cell.y() <= world.minHeight() || cell.y() >= world.maxHeight() - 1) {
          return fail();
        }
        interior++;
        if (interior > rules.maxCells()) {
          return fail();
        }
        grow(cell);
        for (BlockFace face : SIDES) {
          BlockRef next = cell.relative(face);
          if (open(next)) {
            if (seen.add(next.pos())) {
              frontier.addLast(next);
            }
          } else if (shellSeen.add(next.pos())) {
            shell.add(next);
            if (face == BlockFace.UP) {
              ceiling.add(next);
            }
          }
        }
      }
      return false;
    }

    private void grow(BlockRef cell) {
      minX = Math.min(minX, cell.x());
      minY = Math.min(minY, cell.y());
      minZ = Math.min(minZ, cell.z());
      maxX = Math.max(maxX, cell.x());
      maxY = Math.max(maxY, cell.y());
      maxZ = Math.max(maxZ, cell.z());
    }

    private boolean fail() {
      result.complete(null);
      return true;
    }

    private boolean finish() {
      if (!rules.glassRoofCounts()) {
        for (BlockRef roof : ceiling) {
          if (glass(roof)) {
            return fail();
          }
        }
      }
      Map<Id, Integer> counts = new HashMap<>();
      Map<UUID, Integer> owners = new HashMap<>();
      for (BlockRef block : shell) {
        counts.merge(block.type(), 1, Integer::sum);
        OwnedPlacements.Mark mark = OwnedPlacements.at(block);
        if (mark != null) {
          owners.merge(mark.owner(), 1, Integer::sum);
        }
      }
      Box bounds = new Box(minX, minY, minZ, maxX + 1D, maxY + 1D, maxZ + 1D);
      result.complete(new Room(bounds, interior, List.copyOf(shell), Map.copyOf(counts), Map.copyOf(owners)));
      return true;
    }
  }
}
