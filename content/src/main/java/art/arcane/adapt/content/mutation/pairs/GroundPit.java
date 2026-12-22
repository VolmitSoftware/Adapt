package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A pit that opens under a mob and holds it for a while, then closes and lifts it back out. Built on
 * {@link TemporaryTerrain#dig}, all or nothing, so a refused cell opens no pit at all.
 */
public final class GroundPit {
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};
  private static final Set<String> FALLING = Set.of("sand", "red_sand", "gravel", "suspicious_sand",
      "suspicious_gravel", "anvil", "chipped_anvil", "damaged_anvil", "pointed_dripstone", "scaffolding");
  private static final int ROOT_AMPLIFIER = 6;
  private static final double UNLIMITED_MASS = Double.MAX_VALUE;

  private GroundPit() {
  }

  /**
   * Digs a {@code size} square, {@code depth} deep pit under {@code target} for {@code holdTicks} and holds it at the
   * bottom. Null when the target is a player, a boss or not harmable, or when any pit cell or a neighbour of one is a
   * fluid, a falling block or something resting on or hanging from the pit, or any cell is refused.
   */
  public static @Nullable TemporaryTerrain.Lease open(TemporaryTerrain terrain, PlayerRef owner, LivingRef target,
                                                      int size, int depth, int holdTicks) {
    if (size < 1 || depth < 1 || holdTicks < 1 || target instanceof PlayerRef || TargetRules.isBoss(target)
        || !TargetRules.harmable(terrain.owner(), owner, target)) {
      return null;
    }
    Loc feet = target.location();
    WorldRef world = feet.world();
    int low = feet.blockY() - depth;
    if (low < world.minHeight()) {
      return null;
    }
    int startX = feet.blockX() - ((size - 1) / 2);
    int startZ = feet.blockZ() - ((size - 1) / 2);
    List<BlockRef> cells = new ArrayList<>(size * size * depth);
    Set<BlockPos> pit = new HashSet<>();
    for (int y = low; y < feet.blockY(); y++) {
      for (int x = startX; x < startX + size; x++) {
        for (int z = startZ; z < startZ + size; z++) {
          BlockRef cell = world.blockAt(x, y, z);
          cells.add(cell);
          pit.add(cell.pos());
        }
      }
    }
    for (BlockRef cell : cells) {
      if (!cell.isSolid() || unsteady(cell) || !steadyAround(cell, pit)) {
        return null;
      }
    }
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(true, false, 1, false, true, null);
    TemporaryTerrain.Lease lease = terrain.dig(owner, cells, holdTicks, rules);
    if (lease == null) {
      return null;
    }
    Loc bottom = new Loc(world, startX + (size / 2D), low, startZ + (size / 2D), feet.yaw(), feet.pitch());
    target.teleport(bottom, TeleportCause.PLUGIN);
    hold(target, bottom, holdTicks);
    return lease;
  }

  private static void hold(LivingRef target, Loc bottom, int holdTicks) {
    HoldPort holds = HoldPort.current();
    if (holds.available() && holds.beginFixed(target, bottom, HoldSpec.builder(UNLIMITED_MASS)
        .breakFree(HoldSpec.BreakFree.NEVER).maxTicks(holdTicks).build()).isPresent()) {
      return;
    }
    ChronosRoot.root(target, holdTicks, ROOT_AMPLIFIER);
  }

  private static boolean unsteady(BlockRef block) {
    String path = block.type().path();
    return block.isLiquid() || FALLING.contains(path) || path.endsWith("_concrete_powder")
        || "true".equals(block.state().property("waterlogged"));
  }

  /** No neighbour outside the pit is a fluid or falling block, rests on a pit cell, or hangs from one. */
  private static boolean steadyAround(BlockRef cell, Set<BlockPos> pit) {
    for (BlockFace face : SIDES) {
      BlockRef next = cell.relative(face);
      if (pit.contains(next.pos()) || next.isAir()) {
        continue;
      }
      if (unsteady(next) || !next.isSolid()) {
        return false;
      }
    }
    return true;
  }
}
