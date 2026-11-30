package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/** Potion effects as a splash spreads them, for the Ranged pair abilities that carry or burst potions. */
final class PotionDoses {
  private static final int SPLASH_LIMIT = 24;

  private PotionDoses() {
  }

  /** The effects a potion applies: its base potion's, then its custom ones. */
  static List<EffectInstance> effects(PotionContents contents) {
    List<EffectInstance> effects = new ArrayList<>();
    if (contents.potion() != null) {
      effects.addAll(registries().potionEffects(contents.potion()));
    }
    effects.addAll(contents.customEffects());
    return effects;
  }

  static boolean harmful(EffectInstance effect) {
    return registries().effectCategory(effect.type()) == EffectCategory.HARMFUL;
  }

  /**
   * Spreads {@code effects} over living creatures within {@code radius} of {@code center}, fading with distance like a
   * splash and scaled by {@code strength}. Harmful effects skip the thrower and anything the thrower may not hurt.
   *
   * @return how many creatures it reached
   */
  static int splash(SimpleAdaptation<?> owner, PlayerRef thrower, Loc center, List<EffectInstance> effects, double radius,
                    double strength) {
    if (effects.isEmpty() || radius <= 0D) {
      return 0;
    }
    int reached = 0;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (reached >= SPLASH_LIMIT || !(entity instanceof LivingRef living) || living.isDead()) {
        continue;
      }
      double distance = living.location().position().distance(center.position());
      double intensity = (1D - (distance / radius)) * strength;
      if (distance > radius || intensity <= 0D) {
        continue;
      }
      boolean any = false;
      for (EffectInstance effect : effects) {
        if (harmful(effect) && (living.uuid().equals(thrower.uuid()) || !owner.canDamageTarget(thrower, living))) {
          continue;
        }
        boolean instant = registries().isInstantEffect(effect.type());
        int ticks = instant ? 1 : (int) Math.round(effect.durationTicks() * intensity);
        if (ticks > 0) {
          living.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
          any = true;
        }
      }
      reached += any ? 1 : 0;
    }
    return reached;
  }

  private static RegistryLookup registries() {
    return AdaptApi.platform().host().registries();
  }
}
