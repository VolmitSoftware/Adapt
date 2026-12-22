package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Extra blocks an ability breaks for a player beyond the one they broke themselves (vein strikes, bores, planes).
 * Each break goes through the platform break event, so protection, loggers and drops see an ordinary break; the
 * held tool takes only the durability the ability names, and mutation abilities that react to breaks
 * skip it through {@link #isActive}.
 */
@ApiStatus.Experimental
public final class BonusBreaks {
  private BonusBreaks() {
  }

  /** True while a bonus break for this player is running on the current thread. */
  public static boolean isActive(PlayerRef player) {
    return Engine.bridge().world().bonusBreakActive(player);
  }

  /** False only when charging {@code cost} would break the held tool; a hand without durability pays nothing. */
  public static boolean canCharge(@Nullable ItemRef hand, int cost) {
    if (cost <= 0 || hand == null || hand.isEmpty() || hand.isUnbreakable() || hand.maxDamage() <= 0) {
      return true;
    }
    return hand.damage() + cost < hand.maxDamage();
  }

  /**
   * Breaks the block as the player, then charges {@code durabilityCost} to the main hand when it broke. True when the
   * block broke; false when a protection plugin or listener refused, or no core runs.
   */
  public static boolean breakBlock(PlayerRef player, BlockRef block, int durabilityCost) {
    return Engine.bridge().world().bonusBreak(player, block, durabilityCost);
  }

  /** Where the drops of {@link #breakBlockWith} go. */
  public enum Drops {
    /** At the block, as an ordinary break drops them. */
    WORLD,
    /** Into the player's inventory, with what does not fit dropped at their feet. */
    INVENTORY,
    /** Handed back from the enclosing {@link #collectDrops}; dropped at the block when there is none. */
    RETURN
  }

  /**
   * Breaks the block as the player with {@code tool}'s enchantments rather than the main hand's, so Fortune, Silk
   * Touch and Adapt smelting apply. {@code tool} may sit in any slot. {@code durabilityCost} is charged to
   * {@code tool} and never breaks it: the charge stops at 1 durability left, and Unbreaking does not apply. A main
   * hand tool is charged where it sits, so the hand keeps the same stack, and {@code tool} is kept in step with it; any
   * other tool is charged on the given ref, which the caller writes back
   * when it passed a copy. True when the block broke.
   */
  public static boolean breakBlockWith(PlayerRef player, BlockRef block, ItemRef tool, int durabilityCost, Drops drops) {
    return Engine.bridge().world().bonusBreakWith(player, block, tool, durabilityCost, drops);
  }

  /**
   * Runs {@code breaks} on this thread and returns the drops of every {@link Drops#RETURN} break it made for the
   * player, in order.
   */
  public static List<ItemRef> collectDrops(PlayerRef player, Runnable breaks) {
    return Engine.bridge().world().collectBonusDrops(player, breaks);
  }
}
