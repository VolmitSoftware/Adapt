package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * The face Builder's Wand works on, found the way the wand finds it: the solid block the player looks at within five
 * blocks, the side they look at, and the blocks around it in that side's plane, up to the wand's reach, that pass a
 * match. Abilities that change what the wand does read the same face instead of the wand's private preview.
 */
public final class WandFace {
  private static final int LOOK_DISTANCE = 5;
  private static final int MAX_REACH = 3;
  private static final Map<Id, ToDoubleFunction<PlayerRef>> FACTORS = new ConcurrentHashMap<>();

  private WandFace() {
  }

  /** The aimed block, the side faced, and the matching blocks of the face, the aimed block first. */
  public record Face(BlockRef target, BlockFace side, List<BlockRef> sources) {
    /** The empty or replaceable spots in front of the face's blocks. */
    public List<BlockRef> openSpots() {
      List<BlockRef> open = new ArrayList<>(sources.size());
      for (BlockRef source : sources) {
        BlockRef spot = source.relative(side);
        if (spot.isAir() || spot.isReplaceable()) {
          open.add(spot);
        }
      }
      return open;
    }
  }

  /** The registered Builder's Wand, or null. */
  public static @Nullable ArchitectPlacement wand() {
    return ArchitectBuilds.find(ArchitectPlacement.ID, ArchitectPlacement.class);
  }

  /** True when the player has Builder's Wand and holds it ready: sneaking, or always with the armed control. */
  public static boolean armed(PlayerRef player) {
    ArchitectPlacement wand = wand();
    return wand != null && Parents.level(wand, player) > 0 && (ArchitectPlacement.holding(player)
        || wand.preference(player, ArchitectPlacement.CONTROL) == ArchitectPlacement.Control.ARMED);
  }

  /** How far the wand reaches across a face from the aimed block for this player: 1 to 3, then any scale. */
  public static int reach(PlayerRef player) {
    ArchitectPlacement wand = wand();
    return scaled(player, wand == null ? 1 : Math.min(MAX_REACH, Math.max(1, (int) Mutations.strength(wand, player))));
  }

  /**
   * Multiplies a player's Builder's Wand face reach, and so its width, by the factor {@code source} returns while it is
   * above 1; {@code source} replaces its earlier factor.
   */
  public static void scale(Id source, ToDoubleFunction<PlayerRef> factor) {
    FACTORS.put(source, factor);
  }

  /** {@code reach} times the largest factor above 1 any source gives the player, rounded. */
  public static int scaled(PlayerRef player, int reach) {
    double best = 1D;
    for (ToDoubleFunction<PlayerRef> factor : FACTORS.values()) {
      best = Math.max(best, factor.applyAsDouble(player));
    }
    return best > 1D ? Math.max(reach, (int) Math.round(reach * best)) : reach;
  }

  /**
   * The face the player aims at, its blocks those passing {@code matches} within {@code reach} of the aimed block, at
   * most {@code most}; null when they aim at no solid block or the aimed block does not match.
   */
  public static @Nullable Face aimed(PlayerRef player, int reach, int most, Predicate<BlockRef> matches) {
    List<BlockRef> lastTwo = player.lastTwoTargetBlocks(LOOK_DISTANCE);
    if (lastTwo.size() != 2) {
      return null;
    }
    BlockRef target = lastTwo.get(1);
    BlockFace side = between(target, lastTwo.get(0));
    if (side == null || !AdaptApi.platform().host().items().isOccluding(target.type()) || !matches.test(target)) {
      return null;
    }
    return new Face(target, side, around(target, side, reach, most, matches));
  }

  /** The blocks in {@code side}'s plane through {@code center}, within {@code reach}, passing {@code matches}. */
  public static List<BlockRef> around(BlockRef center, BlockFace side, int reach, int most, Predicate<BlockRef> matches) {
    List<BlockRef> found = new ArrayList<>();
    if (most <= 0) {
      return found;
    }
    found.add(center);
    WorldRef world = center.world();
    for (int a = -reach; a <= reach; a++) {
      for (int b = -reach; b <= reach; b++) {
        if ((a == 0 && b == 0) || found.size() >= most) {
          continue;
        }
        BlockRef block = switch (side) {
          case NORTH, SOUTH -> world.blockAt(center.x() + a, center.y() + b, center.z());
          case EAST, WEST -> world.blockAt(center.x(), center.y() + b, center.z() + a);
          default -> world.blockAt(center.x() + a, center.y(), center.z() + b);
        };
        if (matches.test(block)) {
          found.add(block);
        }
      }
    }
    return found;
  }

  /** The block type matcher the wand itself uses: the same type as {@code type}. */
  public static Predicate<BlockRef> sameType(Id type) {
    return (BlockRef block) -> type.equals(block.type());
  }

  private static @Nullable BlockFace between(BlockRef from, BlockRef to) {
    int dx = to.x() - from.x();
    int dy = to.y() - from.y();
    int dz = to.z() - from.z();
    for (BlockFace face : BlockFace.values()) {
      if (face.dx() == dx && face.dy() == dy && face.dz() == dz) {
        return face;
      }
    }
    return null;
  }
}
