package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Tree felling shared by Axe Chop, the wood and leaf veinminers and Timberfall. */
public final class AxeFelling {
  private static final Id MANGROVE_ROOTS = Id.minecraft("mangrove_roots");
  private static final Id MUDDY_MANGROVE_ROOTS = Id.minecraft("muddy_mangrove_roots");
  private static final int WAVE_TICKS = 8;

  private AxeFelling() {
  }

  /** Logs, wood, stems and the other blocks the wood veinminer fells, as {@link ItemKinds#isLog(Id)} decides. */
  public static boolean isWood(Id type) {
    return ItemKinds.isLog(type);
  }

  /** Leaves and the mangrove roots the leaf veinminer clears. */
  public static boolean isFoliage(Id type) {
    return type.equals(MANGROVE_ROOTS)
        || type.equals(MUDDY_MANGROVE_ROOTS)
        || type.path().endsWith("_leaves");
  }

  /** The highest log in the unbroken log column that starts at {@code base}, climbing at most {@code power} blocks. */
  public static BlockRef trunkTop(Adaptation<?> owner, BlockRef base, int power) {
    BlockRef last = base;
    for (int i = base.y(); i < power + base.y(); i++) {
      BlockRef bb = base.world().blockAt(base.x(), i, base.z());
      if (ItemKinds.isLog(bb.type())) {
        last = bb;
      } else {
        break;
      }
    }
    return last;
  }

  /** Breaks the top log of the column at {@code base} as the player; true when it broke. */
  public static boolean chopTop(Adaptation<?> owner, BlockRef base, int power, PlayerRef player) {
    BlockRef last = trunkTop(owner, base, power);
    if (!owner.canBlockBreak(player, last.location())) {
      return false;
    }

    if (!ItemKinds.isLog(last.type())) {
      return false;
    }

    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(last.location())) {
      return false;
    }
    VEIN_MINED.add(last);
    try {
      AxeFidelity.Piece piece = AxeFidelity.Piece.of(last.location().add(0.5D, 0D, 0.5D), List.of(last));
      boolean broke = AdaptApi.platform().protection().attemptBreak(player, last);
      if (broke) {
        AxeFidelity.fall(player, piece, AdaptIds.EntityStyles.THROWN_BLOCK, null);
      }
      return broke;
    } finally {
      VEIN_MINED.remove(last);
    }
  }

  /**
   * Blocks of the origin's type connected to it through touching blocks of that type, within {@code radius} of it, up
   * to {@code maxBlocks}; the nearest by connection come first, so the cap trims the far branches.
   */
  public static Set<BlockRef> scanWood(Adaptation<?> owner, PlayerRef player, BlockRef origin, int radius, int maxBlocks) {
    Id blockType = origin.type();
    Set<BlockRef> blockMap = new HashSet<>();
    Deque<BlockRef> queue = new ArrayDeque<>();
    Set<BlockRef> queued = new HashSet<>();
    queue.add(origin);
    queued.add(origin);
    int radiusSquared = radius * radius;
    while (!queue.isEmpty() && blockMap.size() < maxBlocks) {
      BlockRef currentBlock = queue.poll();
      blockMap.add(currentBlock);
      for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
          for (int z = -1; z <= 1; z++) {
            if (x == 0 && y == 0 && z == 0) {
              continue;
            }
            BlockRef b = currentBlock.relative(x, y, z);
            if (queued.contains(b)
                || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(b.location()))
                || !b.type().equals(blockType)
                || distanceSquared(origin, b) > radiusSquared
                || !owner.canBlockBreak(player, b.location())) {
              continue;
            }
            queued.add(b);
            queue.add(b);
          }
        }
      }
    }
    return blockMap;
  }

  /** Touching blocks of the origin's type within {@code radius} of it, flood-filled up to {@code maxBlocks}. */
  public static Set<BlockRef> floodFoliage(Adaptation<?> owner, PlayerRef player, BlockRef origin, int radius, int maxBlocks) {
    Id blockType = origin.type();
    Set<BlockRef> blockMap = new HashSet<>();
    Deque<BlockRef> stack = new ArrayDeque<>();
    Set<BlockRef> queued = new HashSet<>();
    stack.push(origin);
    queued.add(origin);
    int radiusSquared = radius * radius;
    while (!stack.isEmpty() && blockMap.size() < maxBlocks) {
      BlockRef currentBlock = stack.pop();
      if (blockMap.contains(currentBlock)) {
        continue;
      }
      blockMap.add(currentBlock);
      for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
          for (int z = -1; z <= 1; z++) {
            if (x == 0 && y == 0 && z == 0) {
              continue;
            }
            BlockRef b = currentBlock.relative(x, y, z);
            if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(b.location()))
                || !b.type().equals(blockType)
                || blockMap.contains(b)
                || !queued.add(b)) {
              continue;
            }
            if (distanceSquared(origin, b) <= radiusSquared && owner.canBlockBreak(player, b.location())) {
              stack.push(b);
            } else {
              queued.remove(b);
            }
          }
        }
      }
    }
    return blockMap;
  }

  /**
   * Breaks every target that still has {@code blockType} as the player, flagging each as vein mined while it breaks,
   * and clears the origin's flag at the end. The returned list starts with the origin.
   */
  public static List<BlockRef> breakAll(Adaptation<?> owner, PlayerRef player, BlockRef origin, Id blockType,
                                        Set<BlockRef> targets) {
    if (BreakWavePort.current().available()) {
      List<BlockRef> ordered = isFoliage(blockType)
          ? BreakOrder.outward(targets, BlockRef::pos, origin.pos())
          : BreakOrder.bottomUp(targets, BlockRef::pos, origin.pos());
      List<BlockRef> queued = new ArrayList<>(ordered.size() + 1);
      queued.add(origin);
      for (BlockRef target : ordered) {
        if (target.type().equals(blockType) && owner.canBlockBreak(player, target.location())) {
          queued.add(target);
        }
      }
      List<BlockRef> wave = queued.subList(1, queued.size());
      if (AxeFidelity.wave(player, wave, WAVE_TICKS, (BlockRef target) -> breakOne(owner, player, target, blockType),
          () -> VEIN_MINED.remove(origin))) {
        return queued;
      }
    }
    return breakAllNow(owner, player, origin, blockType, targets);
  }

  /** As {@link #breakAll}, always in this tick; for a fall that shows the blocks leaving together. */
  public static List<BlockRef> breakAllNow(Adaptation<?> owner, PlayerRef player, BlockRef origin, Id blockType,
                                           Set<BlockRef> targets) {
    List<BlockRef> brokenBlocks = new ArrayList<>(targets.size() + 1);
    brokenBlocks.add(origin);
    try {
      for (BlockRef target : targets) {
        Loc location = target.location();
        if ((AdaptApi.scheduler().isRegionized()
            && (!AdaptApi.scheduler().owns(player) || !AdaptApi.scheduler().owns(location)))
            || !target.type().equals(blockType)
            || !owner.canBlockBreak(player, location)) {
          continue;
        }

        VEIN_MINED.add(target);
        try {
          if (ProtectionProbes.attemptBlockBreak(player, target)) {
            brokenBlocks.add(target);
          }
        } finally {
          VEIN_MINED.remove(target);
        }
      }
    } finally {
      VEIN_MINED.remove(origin);
    }
    return brokenBlocks;
  }

  private static boolean breakOne(Adaptation<?> owner, PlayerRef player, BlockRef target, Id blockType) {
    if (!player.isOnline() || !target.type().equals(blockType) || !owner.canBlockBreak(player, target.location())) {
      return false;
    }
    VEIN_MINED.add(target);
    try {
      AxeFidelity.Piece piece = isWood(blockType)
          ? AxeFidelity.Piece.of(target.location().add(0.5D, 0D, 0.5D), List.of(target)) : null;
      boolean broke = ProtectionProbes.attemptBlockBreak(player, target);
      if (broke && piece != null) {
        AxeFidelity.fall(player, piece, AdaptIds.EntityStyles.THROWN_BLOCK,
            (ThrownHit hit) -> AxeFidelity.cue(owner, hit.at(), AxesDeclarations.CUE_FELL,
                FxArgs.builder().id("block", blockType).build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, () -> {
                }));
      }
      return broke;
    } finally {
      VEIN_MINED.remove(target);
    }
  }

  /**
   * Shows {@code blocks} falling away from the player as one piece hinged at {@code pivot}, landing with a thud; the
   * caller breaks the blocks this tick. False where no client draws the fall.
   */
  public static boolean fall(PlayerRef player, Loc pivot, List<BlockRef> blocks) {
    if (blocks.isEmpty() || !ThrownPort.current().available()) {
      return false;
    }
    AxeFidelity.Piece piece = AxeFidelity.Piece.of(pivot, blocks);
    return AxeFidelity.fall(player, piece, AxeFidelity.pieceStyle(blocks.size()),
        (ThrownHit hit) -> AxeFidelity.shock(hit.at(), Math.min(6D, 1D + blocks.size() * 0.1D), 0.6D, player)).isPresent();
  }

  private static int distanceSquared(BlockRef first, BlockRef second) {
    int dx = first.x() - second.x();
    int dy = first.y() - second.y();
    int dz = first.z() - second.z();
    return (dx * dx) + (dy * dy) + (dz * dz);
  }
}
