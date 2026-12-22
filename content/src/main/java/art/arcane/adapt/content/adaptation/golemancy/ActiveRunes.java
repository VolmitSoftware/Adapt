package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneEffects;
import art.arcane.adapt.content.golem.GolemRuneType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The working runes of one golem, stacked by aspect. Each aspect's runes count strongest first: the strongest in full,
 * each further one at {@code falloff} times the one before it. Additive numbers sum the weighted copies, chances and
 * cuts combine as independent rolls so they never pass 100%, and wards hold while any copy grants them. With
 * {@code fullStacks} every copy of an aspect but Entropy counts in full.
 */
record ActiveRunes(Map<GolemRuneType, List<Integer>> stacks, boolean tierUp, double tierThreeBoost, double falloff, boolean fullStacks) {
  static final ActiveRunes NONE = new ActiveRunes(List.of(), false, 0D, 0D);

  ActiveRunes {
    Map<GolemRuneType, List<Integer>> sorted = new EnumMap<>(GolemRuneType.class);
    for (Map.Entry<GolemRuneType, List<Integer>> stack : stacks.entrySet()) {
      if (!stack.getValue().isEmpty()) {
        List<Integer> tiers = new ArrayList<>(stack.getValue());
        tiers.sort(Comparator.reverseOrder());
        sorted.put(stack.getKey(), List.copyOf(tiers));
      }
    }
    stacks = sorted.isEmpty() ? Map.of() : Map.copyOf(sorted);
    falloff = Double.isFinite(falloff) ? Math.clamp(falloff, 0D, 1D) : 0D;
  }

  ActiveRunes(List<GolemRune> active, boolean tierUp, double tierThreeBoost, double falloff) {
    this(active, tierUp, tierThreeBoost, falloff, false);
  }

  ActiveRunes(List<GolemRune> active, boolean tierUp, double tierThreeBoost, double falloff, boolean fullStacks) {
    this(group(active), tierUp, tierThreeBoost, falloff, fullStacks);
  }

  boolean isEmpty() {
    return stacks.isEmpty();
  }

  int copies(GolemRuneType aspect) {
    return tiers(aspect).size();
  }

  static int rank(List<GolemRune> active, int index) {
    GolemRune rune = active.get(index);
    int rank = 0;
    for (int other = 0; other < active.size(); other++) {
      GolemRune candidate = active.get(other);
      if (other != index && candidate.aspect() == rune.aspect()
          && (candidate.tier() > rune.tier() || (candidate.tier() == rune.tier() && other < index))) {
        rank++;
      }
    }
    return rank;
  }

  double weight(int rank) {
    return rank <= 0 ? 1D : Math.pow(falloff, rank);
  }

  double weight(GolemRuneType aspect, int rank) {
    return fullStacks && aspect != GolemRuneType.ENTROPY ? 1D : weight(rank);
  }

  ActiveRunes with(GolemRune rune) {
    Map<GolemRuneType, List<Integer>> next = new EnumMap<>(GolemRuneType.class);
    next.putAll(stacks);
    List<Integer> tiers = new ArrayList<>(tiers(rune.aspect()));
    tiers.add(rune.tier());
    next.put(rune.aspect(), tiers);
    return new ActiveRunes(next, tierUp, tierThreeBoost, falloff, fullStacks);
  }

  double value(List<? extends Number> valuesByTier, GolemRuneType aspect) {
    List<Integer> tiers = tiers(aspect);
    double total = 0D;
    for (int rank = 0; rank < tiers.size(); rank++) {
      total += weight(aspect, rank) * scaled(valuesByTier, aspect, tiers.get(rank));
    }
    return total;
  }

  int count(List<Integer> valuesByTier, GolemRuneType aspect) {
    return Math.toIntExact(Math.round(value(valuesByTier, aspect)));
  }

  int strongest(List<Integer> valuesByTier, GolemRuneType aspect) {
    List<Integer> tiers = tiers(aspect);
    return tiers.isEmpty() ? 0 : Math.toIntExact(Math.round(scaled(valuesByTier, aspect, tiers.getFirst())));
  }

  double chance(List<Double> valuesByTier, GolemRuneType aspect) {
    List<Integer> tiers = tiers(aspect);
    double chance = 0D;
    for (int rank = 0; rank < tiers.size(); rank++) {
      double roll = weight(aspect, rank) * scaled(valuesByTier, aspect, tiers.get(rank));
      chance += (Double.isFinite(roll) ? Math.clamp(roll, 0D, 1D) : 0D) * (1D - chance);
    }
    return chance;
  }

  boolean flag(List<Boolean> valuesByTier, GolemRuneType aspect) {
    for (int tier : tiers(aspect)) {
      if (RunicAugmentsRules.atTier(valuesByTier, tier, false)) {
        return true;
      }
    }
    return false;
  }

  private List<Integer> tiers(GolemRuneType aspect) {
    return stacks.getOrDefault(aspect, List.of());
  }

  private double scaled(List<? extends Number> valuesByTier, GolemRuneType aspect, int slottedTier) {
    GolemRuneEffects.Tier tier = GolemRuneEffects.effectiveTier(aspect, slottedTier, tierUp, tierThreeBoost);
    Number base = RunicAugmentsRules.atTier(valuesByTier, tier.tier(), null);
    return base == null ? 0D : tier.scale(base.doubleValue());
  }

  private static Map<GolemRuneType, List<Integer>> group(List<GolemRune> active) {
    Map<GolemRuneType, List<Integer>> grouped = new EnumMap<>(GolemRuneType.class);
    for (GolemRune rune : active) {
      grouped.computeIfAbsent(rune.aspect(), ignored -> new ArrayList<>()).add(rune.tier());
    }
    return grouped;
  }
}
