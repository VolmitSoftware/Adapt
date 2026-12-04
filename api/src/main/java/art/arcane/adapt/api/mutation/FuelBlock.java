package art.arcane.adapt.api.mutation;

import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.text.TextKeys;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Map;

/**
 * What a skill pays with when an upgrade of its mutation partner overcharges. Registered through the skill's
 * {@link MutationKit}; it loads config like an adaptation, but no player learns it.
 *
 * <p>{@link #pay} charges through the payer's cost helpers ({@code use.payer().payItemCost(...)} and the like) so
 * ability cost providers see the cost. Its one-line phrase is the message {@link TextKeys#fuel}.
 *
 * @param <C> the Fuel's config
 */
@ApiStatus.Experimental
public abstract class FuelBlock<C extends FuelBlock.Config> extends SimpleAdaptation<C> {
  /**
   * @param skill the skill this Fuel belongs to, a single path segment
   */
  protected FuelBlock(Id skill) {
    super(id(skill));
    setLocalizationKey(TextKeys.fuel(skill));
  }

  /** The id a skill's Fuel registers under: {@code <skill>/fuel}. */
  public static Id id(Id skill) {
    return ContentIds.child(ContentIds.requireSingleSegment(skill, "skill"), "fuel");
  }

  /** Whether the player can afford the cost now, without taking it. */
  public abstract boolean canPay(FuelUse use);

  /** Takes the cost; false when it could not be taken after all. */
  public abstract boolean pay(FuelUse use);

  /** The kit of the skill this Fuel belongs to: the one it registered, or the one Adapt generates for it. */
  public final MutationKit getKit() {
    return Engine.bridge().mutations().kit(getSkill());
  }

  /** Whether this Fuel may be paid now: enabled in its config and its skill enabled on the server. */
  public final boolean usable() {
    return isEnabled() && getSkill().isEnabled();
  }

  @Override
  public final int getMaxLevel() {
    return 1;
  }

  @Override
  public final void addStats(int level, StatLines lines) {
  }

  /** The configured amounts its phrase names by placeholder, such as {@code amount} for {@code {amount}}. */
  public Map<String, String> phraseValues() {
    return Map.of();
  }

  /** A Fuel never pays skill XP, not even through an original's code it reuses. */
  @Override
  public final double payableXp(PlayerRef player, double amount) {
    return 0D;
  }

  /**
   * Charges {@code hunger} food points through the payer under the cost key {@code fuel}; the default cost lowers
   * the food level, never below 0. False when the cost was refused.
   */
  protected static boolean payHunger(FuelUse use, int hunger) {
    PlayerRef player = use.player();
    return use.payer().payHungerCost(player, "fuel", hunger, () -> {
      player.setFoodLevel(Math.max(0, player.foodLevel() - hunger));
      return true;
    });
  }

  /** Every Fuel's config extends this. */
  public static class Config extends AdaptationConfig {
    public Config() {
      maxLevel = 1;
      baseCost = 0;
      initialCost = 0;
    }
  }
}
