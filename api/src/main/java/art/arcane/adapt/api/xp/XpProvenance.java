package art.arcane.adapt.api.xp;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.WorldRuntime;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Where a block came from, so XP is not paid for blocks a player placed or forced to grow. Multipliers are 1 for a
 * natural block and lower for a placed or bonemealed one.
 */
@ApiStatus.Experimental
public final class XpProvenance {
  private XpProvenance() {
  }

  private static WorldRuntime world() {
    return Engine.bridge().world();
  }

  /**
   * Marks the block as placed; with a {@code placer} it also gets an {@link art.arcane.adapt.api.world.OwnedPlacements}
   * mark, without one any earlier mark is dropped.
   */
  public static void recordPlacement(BlockRef block, @Nullable PlayerRef placer) {
    world().recordPlacement(block, placer);
  }

  /** Whether a player placed the block. */
  public static boolean isPlayerPlaced(BlockRef block) {
    return world().isPlayerPlaced(block);
  }

  /**
   * Whether the block carries a placement record at all, whatever its age and whether provenance checks are on; for
   * telling player-built blocks from natural ones rather than for XP.
   */
  public static boolean wasPlaced(BlockRef block) {
    return world().wasPlaced(block);
  }

  /** Drops the block's placement record; true when there was one. */
  public static boolean forgetPlacement(BlockRef block) {
    return world().forgetPlacement(block);
  }

  /** True when a player changed the block in a way growth does not undo. */
  public static boolean hasPermanentPlayerModification(BlockRef block) {
    return world().hasPermanentPlayerModification(block);
  }

  /** Marks the block as grown with bone meal. */
  public static void recordBonemeal(BlockRef block) {
    world().recordBonemeal(block);
  }

  /** Whether the block was grown with bone meal within the configured window, as {@link #recordBonemeal} wrote it. */
  public static boolean isBonemealed(BlockRef block) {
    return world().isBonemealed(block);
  }

  /**
   * For placing a block here in {@code skill}: 0 when a block was broken at this spot only moments ago and the skill
   * protects against placed blocks, else 1.
   */
  public static double placeXpMultiplier(Skill<?> skill, BlockRef block) {
    return world().placeXpMultiplier(skill, block);
  }

  /**
   * For breaking the block in {@code skill}: 0 when a player placed it or it replaces a block broken moments ago and
   * the skill protects against placed blocks, else 1.
   */
  public static double breakXpMultiplier(Skill<?> skill, BlockRef block) {
    return world().breakXpMultiplier(skill, block);
  }

  /**
   * For harvesting the block in {@code skill}: the configured bone meal multiplier when it was bonemealed and the skill
   * protects against bone-mealed blocks, else 1.
   */
  public static double harvestXpMultiplier(Skill<?> skill, BlockRef block) {
    return world().harvestXpMultiplier(skill, block);
  }

  /**
   * The XP multiplier for a block the player just placed: above 1 while they keep building onto their own blocks in
   * new spots, 1 otherwise. Each call updates the player's building streak.
   */
  public static double adjacencyBonusMultiplier(PlayerRef player, BlockRef placed) {
    return Engine.bridge().progress().adjacencyBonusMultiplier(player, placed);
  }

  /**
   * The XP multiplier for a crop the player harvests in {@code skill}: below 1 when they keep harvesting the same small
   * field and the skill applies novelty decay.
   */
  public static double fieldCycleMultiplier(Skill<?> skill, PlayerRef player, BlockRef crop) {
    return Engine.bridge().progress().fieldCycleMultiplier(skill, player, crop);
  }
}
