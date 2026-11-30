package art.arcane.adapt.api.mutation;

import art.arcane.adapt.api.content.Adaptation;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayList;
import java.util.List;

/**
 * Knowledge pricing of a mutated or upgraded adaptation, on the cost formula of ordinary adaptations.
 *
 * @param baseCost        as {@link art.arcane.adapt.api.content.AdaptationConfig#baseCost}, at least 0
 * @param initialCost     as {@link art.arcane.adapt.api.content.AdaptationConfig#initialCost}, at least 0
 * @param costFactor      as {@link art.arcane.adapt.api.content.AdaptationConfig#costFactor}, finite and at least 0
 * @param maxLevel        the number of levels, at least 1
 */
@ApiStatus.Experimental
public record MutationPrice(int baseCost, int initialCost, double costFactor, int maxLevel) {
  /** For an ordinary upgrade. */
  public static final MutationPrice UPGRADED = new MutationPrice(6, 4, 0.6D, 3);
  /** For an upgrade that hands the player a craftable tool or deployable. */
  public static final MutationPrice TOOL = new MutationPrice(6, 5, 0.7D, 3);
  /** For each of a mutation's three abilities, in every {@link AbilitySlot}. */
  public static final MutationPrice ABILITY = new MutationPrice(6, 4, 0.6D, 3);

  /**
   * @throws IllegalArgumentException when a cost is negative, the factor is negative or not finite, or
   *                                  {@code maxLevel} is below 1
   */
  public MutationPrice {
    if (baseCost < 0 || initialCost < 0 || maxLevel < 1 || !Double.isFinite(costFactor)
        || costFactor < 0D) {
      throw new IllegalArgumentException("Invalid mutation price");
    }
  }

  /** Knowledge for exactly this level step, by {@link Adaptation#costFor(int, int, double, int)}. */
  public int costFor(int level) {
    return Adaptation.costFor(baseCost, initialCost, costFactor, level);
  }

  /** The cost of each level, first level first. */
  public List<Integer> costs() {
    List<Integer> costs = new ArrayList<>(maxLevel);
    for (int level = 1; level <= maxLevel; level++) {
      costs.add(costFor(level));
    }
    return List.copyOf(costs);
  }
}
