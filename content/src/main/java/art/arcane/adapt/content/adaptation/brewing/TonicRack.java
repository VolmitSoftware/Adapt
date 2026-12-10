package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Set;

/** The Mastery of the five tonics: a tonic the player drinks runs a share of its brewed time longer. */
public final class TonicRack {
  public static final Id ID = Id.adapt("brewing/tonic_rack");
  public static final List<Id> MEMBERS = List.of(BrewingAbsorption.ID, BrewingHealthBoost.ID, BrewingResistance.ID,
      BrewingSaturation.ID, BrewingHaste.ID);
  /**
   * The effects of Bottled Absorption, Life, Resistance and Haste. Saturation feeds every tick it runs, so its
   * dose is never stretched.
   */
  private static final Set<Id> TONICS = Set.of(Id.minecraft("absorption"), Id.minecraft("health_boost"),
      Id.minecraft("resistance"), Id.minecraft("haste"));

  private TonicRack() {
  }

  /**
   * Lengthens each tonic in {@code drunk} that now runs on {@code player} at the drunk level by {@code share} of its
   * brewed time. Only the potion's own effects change; other running effects keep their time.
   */
  public static void lengthen(PlayerRef player, List<EffectInstance> drunk, double share) {
    for (EffectInstance effect : drunk) {
      if (!TONICS.contains(effect.type()) || effect.isInfinite()) {
        continue;
      }
      EffectInstance current = player.effect(effect.type());
      int bonus = (int) Math.round(effect.durationTicks() * Math.max(0D, share));
      if (current != null && !current.isInfinite() && current.amplifier() == effect.amplifier() && bonus > 0) {
        player.setEffectDuration(effect.type(), current.durationTicks() + bonus);
      }
    }
  }
}
