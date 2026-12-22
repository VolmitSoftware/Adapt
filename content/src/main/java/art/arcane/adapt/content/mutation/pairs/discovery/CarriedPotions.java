package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * The potions a player carries that a Discovery and Brewing ability may drink for them: every inventory slot first,
 * then the Alchemist's Bandolier slots, the strongest first. Splash and lingering bottles count; they are broken on
 * the drinker.
 */
final class CarriedPotions {
  private static final Set<Id> BOTTLES = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  private static final int BANDOLIER_SLOTS = 64;

  private CarriedPotions() {
  }

  /** A potion picked to be drunk: its effects, and how to use it up; {@code dose} is null for an inventory slot. */
  record Pick(List<EffectInstance> effects, int slot, BrewingDoses.Dose dose) {
  }

  /**
   * The strongest carried potion whose effects pass {@code accept}, ranked by {@code strength}; an inventory potion
   * always comes before a Bandolier one. Null when there is none.
   */
  static @Nullable Pick best(PlayerRef player, Predicate<List<EffectInstance>> accept,
                             ToDoubleFunction<List<EffectInstance>> strength) {
    Pick best = null;
    double bestStrength = Double.NEGATIVE_INFINITY;
    int size = player.inventory().size();
    for (int slot = 0; slot < size; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item == null || item.isEmpty() || !BOTTLES.contains(item.type())) {
        continue;
      }
      List<EffectInstance> effects = Brews.effects(item);
      if (effects.isEmpty() || !accept.test(effects)) {
        continue;
      }
      double rank = strength.applyAsDouble(effects);
      if (rank > bestStrength) {
        bestStrength = rank;
        best = new Pick(effects, slot, null);
      }
    }
    if (best != null) {
      return best;
    }
    for (AlchemistsBandolier.Loaded loaded : AlchemistsBandolier.slots(player,
        (ItemRef potion) -> accept.test(BrewingDoses.effects(potion)), BANDOLIER_SLOTS)) {
      List<EffectInstance> effects = BrewingDoses.effects(loaded.potion());
      double rank = strength.applyAsDouble(effects);
      if (rank > bestStrength) {
        bestStrength = rank;
        best = new Pick(effects, -1, new BrewingDoses.Dose(loaded.potion(), effects,
            (ItemRef after) -> loaded.bandolier().replace(player, loaded, after)));
      }
    }
    return best;
  }

  /**
   * Uses the potion up and gives the player its effects, {@code effects} in place of its own. A Bandolier potion
   * takes one quarter, an inventory bottle is used whole and leaves a glass bottle when it was drinkable.
   */
  static void drink(PlayerRef player, Pick pick, List<EffectInstance> effects) {
    if (pick.dose() != null) {
      BrewingDoses.take(player, pick.dose());
    } else {
      Brews.useUp(player, pick.slot());
    }
    Brews.apply(player, effects, null);
  }

  /** The highest amplifier among the effects of the listed types, or -1 when none is there. */
  static int amplifier(List<EffectInstance> effects, Set<Id> types) {
    int top = -1;
    for (EffectInstance effect : effects) {
      if (types.contains(effect.type())) {
        top = Math.max(top, effect.amplifier());
      }
    }
    return top;
  }

  /** The longest duration among the effects of the listed types, in ticks. */
  static int duration(List<EffectInstance> effects, Set<Id> types) {
    int top = 0;
    for (EffectInstance effect : effects) {
      if (types.contains(effect.type())) {
        top = Math.max(top, effect.durationTicks());
      }
    }
    return top;
  }

  /** The effects with every duration multiplied, instant ones left alone. */
  static List<EffectInstance> stretched(List<EffectInstance> effects, double multiplier) {
    List<EffectInstance> stretched = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      stretched.add(Brews.stretched(effect, multiplier));
    }
    return stretched;
  }
}
