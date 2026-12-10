package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The Mastery of the five tonics: drinking one refreshes the drinker's other running tonics to its duration. */
public final class TonicRack {
  public static final Id ID = Id.adapt("brewing/tonic_rack");
  public static final List<Id> MEMBERS = List.of(BrewingAbsorption.ID, BrewingHealthBoost.ID, BrewingResistance.ID,
      BrewingSaturation.ID, BrewingHaste.ID);
  private static final Id SATURATION = Id.minecraft("saturation");
  /** The effects of Bottled Absorption, Life, Resistance, Saturation and Haste. */
  private static final Set<Id> TONICS = Set.of(Id.minecraft("absorption"), Id.minecraft("health_boost"),
      Id.minecraft("resistance"), SATURATION, Id.minecraft("haste"));

  private TonicRack() {
  }

  /**
   * Refreshes the tonics in {@code running} that still run on {@code player} and are not in this drink to the drink's
   * tonic duration, never shortening one, then adds the drink's tonics to {@code running}.
   */
  public static void drink(PlayerRef player, List<EffectInstance> drunk, Set<Id> running) {
    Set<Id> poured = new HashSet<>();
    int duration = 0;
    for (EffectInstance effect : drunk) {
      if (TONICS.contains(effect.type())) {
        poured.add(effect.type());
        duration = Math.max(duration, effect.durationTicks());
      }
    }
    if (poured.isEmpty()) {
      return;
    }
    running.removeIf((Id type) -> !player.hasEffect(type));
    for (Id type : running) {
      EffectInstance current = player.effect(type);
      // Saturation feeds every tick it runs, so its one-tick dose is never stretched.
      if (!poured.contains(type) && !SATURATION.equals(type) && current != null && !current.isInfinite()
          && current.durationTicks() < duration) {
        player.setEffectDuration(type, duration);
      }
    }
    running.addAll(poured);
  }
}
