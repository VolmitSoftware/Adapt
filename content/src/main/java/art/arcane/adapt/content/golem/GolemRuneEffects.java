package art.arcane.adapt.content.golem;

import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleSupplier;

public record GolemRuneEffects(double radiusBonus, int extraChannels, double reclaimDelayMultiplier, double bonusYield) {
  public static final GolemRuneEffects NONE = new GolemRuneEffects(0D, 0, 1D, 0D);
  public static final Set<GolemCoreType> YIELD_CORES = Set.of(GolemCoreType.HARVESTER, GolemCoreType.LUMBER, GolemCoreType.BREAKER,
      GolemCoreType.ANGLER);
  public static final double TIER_FOUR_MULTIPLIER = 1.5D;
  public static final double ENTROPY_TIER_FOUR_MULTIPLIER = 1.25D;
  private static final int MAX_EXTRA_CHANNELS = Integer.bitCount(ChannelMask.ALL) - 1;

  public GolemRuneEffects {
    radiusBonus = Double.isFinite(radiusBonus) ? Math.max(0D, radiusBonus) : 0D;
    extraChannels = Math.clamp(extraChannels, 0, MAX_EXTRA_CHANNELS);
    reclaimDelayMultiplier = Double.isFinite(reclaimDelayMultiplier) ? Math.clamp(reclaimDelayMultiplier, 0D, 1D) : 1D;
    bonusYield = Double.isFinite(bonusYield) ? Math.clamp(bonusYield, 0D, 1D) : 0D;
  }

  public static Tier effectiveTier(int slottedTier, boolean tierUp, double tierThreeBoost) {
    return effectiveTier(null, slottedTier, tierUp, tierThreeBoost);
  }

  /**
   * Tier IV reads the tier III values times {@link #TIER_FOUR_MULTIPLIER} ({@link #ENTROPY_TIER_FOUR_MULTIPLIER} for Entropy).
   * The Runeforged lift stops at tier III and its boost does not stack on tier IV.
   */
  public static Tier effectiveTier(@Nullable GolemRuneType aspect, int slottedTier, boolean tierUp, double tierThreeBoost) {
    if (slottedTier == GolemRuneType.MAX_TIER) {
      return new Tier(slottedTier, aspect == GolemRuneType.ENTROPY ? ENTROPY_TIER_FOUR_MULTIPLIER : TIER_FOUR_MULTIPLIER);
    }
    if (!tierUp || !GolemRuneType.isTier(slottedTier)) {
      return new Tier(slottedTier, 1D);
    }
    if (slottedTier < GolemRuneType.MAX_TIER - 1) {
      return new Tier(slottedTier + 1, 1D);
    }
    return new Tier(slottedTier, 1D + (Double.isFinite(tierThreeBoost) ? Math.max(0D, tierThreeBoost) : 0D));
  }

  public int channelSlots() {
    return 1 + extraChannels;
  }

  public int channels(int mask) {
    int remaining = ChannelMask.normalize(mask);
    int kept = ChannelMask.NONE;
    for (int slot = 0; slot < channelSlots() && remaining != ChannelMask.NONE; slot++) {
      int lowest = Integer.lowestOneBit(remaining);
      kept |= lowest;
      remaining &= ~lowest;
    }
    return kept;
  }

  public double bonusYield(GolemCoreType core) {
    return YIELD_CORES.contains(core) ? bonusYield : 0D;
  }

  public List<ItemRef> withBonusYield(GolemCoreType core, List<ItemRef> drops, DoubleSupplier random) {
    double chance = bonusYield(core);
    if (chance <= 0D || drops.isEmpty()) {
      return drops;
    }
    List<ItemRef> yielded = new ArrayList<>(drops.size() * 2);
    for (ItemRef drop : drops) {
      yielded.add(drop);
      if (!enchanted(drop) && random.getAsDouble() < chance) {
        yielded.add(drop.copy());
      }
    }
    return yielded;
  }

  /** Enchanted gear and books are one-off treasure; a copy would duplicate their exact enchantments. */
  private static boolean enchanted(ItemRef drop) {
    return !drop.enchantments().isEmpty() || !drop.storedEnchantments().isEmpty();
  }

  public record Tier(int tier, double multiplier) {
    public double scale(double value) {
      return value * multiplier;
    }

    public int scale(int value) {
      return Math.clamp(Math.round(value * multiplier), Integer.MIN_VALUE, Integer.MAX_VALUE);
    }
  }
}
