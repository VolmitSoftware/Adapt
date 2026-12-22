package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.skill.SkillAxes;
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
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Tree felling shared by Axe Chop, the wood and leaf veinminers and Timberfall. */
public final class AxeFelling {
  private static final Id MANGROVE_ROOTS = Id.minecraft("mangrove_roots");
  private static final Id MUDDY_MANGROVE_ROOTS = Id.minecraft("muddy_mangrove_roots");
  private static final int WAVE_TICKS = 8;
  private static final Map<Id, FellListener> FELL_LISTENERS = new ConcurrentHashMap<>();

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
      AxeTopple topple = AxeTopple.capture(owner, player, last.location().add(0.5D, 0D, 0.5D), List.of(last));
      boolean broke = AdaptApi.platform().protection().attemptBreak(player, last);
      if (topple != null) {
        topple.release();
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
   * and clears the origin's flag at the end. Wood topples as one piece ({@link #fell}); foliage breaks in a wave out
   * from the origin. The returned list starts with the origin.
   */
  public static List<BlockRef> breakAll(Adaptation<?> owner, PlayerRef player, BlockRef origin, Id blockType,
                                        Set<BlockRef> targets) {
    if (isWood(blockType)) {
      return fell(owner, player, origin, blockType, targets, Map.of()).logs();
    }
    if (BreakWavePort.current().available()) {
      Set<BlockRef> natural = natural(blockType, targets);
      List<BlockRef> ordered = BreakOrder.outward(targets, BlockRef::pos, origin.pos());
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
        felled(owner, player, origin, wave, natural);
        return queued;
      }
    }
    return breakAllNow(owner, player, origin, blockType, targets);
  }

  /**
   * Fells a tree cut at {@code origin}: {@code logs} of {@code logType} and every leaf set in {@code crown} break now as
   * the player, as {@link #breakAllNow} breaks them, while their copies topple away from the player as one piece and
   * come apart where they land, with the drops left there. Both returned lists start with the origin.
   */
  public static Felled fell(Adaptation<?> owner, PlayerRef player, BlockRef origin, Id logType, Set<BlockRef> logs,
                            Map<Id, Set<BlockRef>> crown) {
    List<BlockRef> falling = new ArrayList<>(logs);
    for (Set<BlockRef> leaves : crown.values()) {
      falling.addAll(leaves);
    }
    int bottom = origin.y() + 1;
    for (BlockRef block : falling) {
      bottom = Math.min(bottom, block.y());
    }
    AxeTopple topple = AxeTopple.capture(owner, player, new Loc(origin.world(), origin.x() + 0.5D, bottom,
        origin.z() + 0.5D), falling);
    List<BlockRef> felled = breakAllNow(owner, player, origin, logType, logs);
    List<BlockRef> cleared = new ArrayList<>();
    cleared.add(origin);
    for (Map.Entry<Id, Set<BlockRef>> leaves : crown.entrySet()) {
      List<BlockRef> broken = breakAllNow(owner, player, origin, leaves.getKey(), leaves.getValue());
      cleared.addAll(broken.subList(1, broken.size()));
    }
    if (topple != null) {
      topple.release();
    }
    return new Felled(felled, cleared);
  }

  /** What {@link #fell} broke: the logs and the leaves, each list starting with the origin. */
  public record Felled(List<BlockRef> logs, List<BlockRef> leaves) {
  }

  /** As {@link #breakAll}, always in this tick and without a fall. */
  public static List<BlockRef> breakAllNow(Adaptation<?> owner, PlayerRef player, BlockRef origin, Id blockType,
                                           Set<BlockRef> targets) {
    Set<BlockRef> natural = natural(blockType, targets);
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
    felled(owner, player, origin, brokenBlocks.subList(1, brokenBlocks.size()), natural);
    return brokenBlocks;
  }

  /**
   * Hears every tree a felling breaks through {@link #breakAll} or {@link #breakAllNow} (Axe Chop, Wood-Miner,
   * Timberfall and the abilities that fell through them), once per felling, with the adaptation that felled it, the
   * log it was felled from and the logs broken that no player placed. Fellings of placed logs only are not reported.
   * Registering again under {@code source} replaces the earlier listener.
   */
  public static void onFelled(Id source, FellListener listener) {
    FELL_LISTENERS.put(source, listener);
  }

  /** A natural tree felled. */
  @FunctionalInterface
  public interface FellListener {
    void felled(PlayerRef player, Adaptation<?> by, BlockRef base, List<BlockRef> naturalLogs);
  }

  private static Set<BlockRef> natural(Id blockType, Set<BlockRef> targets) {
    if (FELL_LISTENERS.isEmpty() || !isWood(blockType)) {
      return Set.of();
    }
    Set<BlockRef> natural = new HashSet<>();
    for (BlockRef target : targets) {
      if (!XpProvenance.isPlayerPlaced(target) && !XpProvenance.hasPermanentPlayerModification(target)) {
        natural.add(target);
      }
    }
    return natural;
  }

  private static void felled(Adaptation<?> owner, PlayerRef player, BlockRef origin, List<BlockRef> broken,
                             Set<BlockRef> natural) {
    if (natural.isEmpty()) {
      return;
    }
    List<BlockRef> logs = new ArrayList<>(broken.size());
    for (BlockRef block : broken) {
      if (natural.contains(block)) {
        logs.add(block);
      }
    }
    if (logs.isEmpty()) {
      return;
    }
    List<BlockRef> felled = List.copyOf(logs);
    for (FellListener listener : FELL_LISTENERS.values()) {
      try {
        listener.felled(player, owner, origin, felled);
      } catch (Throwable error) {
        AdaptApi.log().error("Felling listener failed", error);
      }
    }
  }

  private static boolean breakOne(Adaptation<?> owner, PlayerRef player, BlockRef target, Id blockType) {
    if (!player.isOnline() || !target.type().equals(blockType) || !owner.canBlockBreak(player, target.location())) {
      return false;
    }
    VEIN_MINED.add(target);
    try {
      return ProtectionProbes.attemptBlockBreak(player, target);
    } finally {
      VEIN_MINED.remove(target);
    }
  }

  /**
   * Shows {@code blocks} toppling away from the player as one piece whose lowest block's bottom centre is
   * {@code pivot}, coming apart where it lands; the caller breaks the blocks this tick, and their drops stay where the
   * blocks stood. False when nothing falls.
   */
  public static boolean fall(PlayerRef player, Loc pivot, List<BlockRef> blocks) {
    Skill<?> axes = AdaptApi.content().skill(SkillAxes.ID).orElse(null);
    AxeTopple topple = axes == null ? null : AxeTopple.capture(axes, player, pivot, blocks);
    if (topple == null) {
      return false;
    }
    if (!AdaptApi.scheduler().runAt(pivot, topple::release, 1)) {
      topple.release();
    }
    return true;
  }

  private static int distanceSquared(BlockRef first, BlockRef second) {
    int dx = first.x() - second.x();
    int dy = first.y() - second.y();
    int dz = first.z() - second.z();
    return (dx * dx) + (dy * dy) + (dz * dz);
  }
}
