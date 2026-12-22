package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Potion effects as a splash spreads them, for the Ranged pair abilities that carry or burst potions. */
final class PotionDoses {
  private static final int SPLASH_LIMIT = 24;
  private static final Rgb HARMFUL_POOL = new Rgb(110, 150, 60);
  private static final Rgb HELPFUL_POOL = new Rgb(220, 110, 170);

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
   * splash and scaled by {@code strength}. Harmful effects skip the thrower and anything the thrower may not hurt, and
   * each lasting one is recorded in {@link EffectOwners} as the thrower's direct dose.
   *
   * @return how many creatures it reached
   */
  static int splash(SimpleAdaptation<?> owner, PlayerRef thrower, Loc center, List<EffectInstance> effects, double radius,
                    double strength) {
    return splash(owner, thrower, center, effects, radius, strength, (LivingRef living) -> false);
  }

  /** {@link #splash(SimpleAdaptation, PlayerRef, Loc, List, double, double)} passing over every creature {@code skip} accepts. */
  static int splash(SimpleAdaptation<?> owner, PlayerRef thrower, Loc center, List<EffectInstance> effects, double radius,
                    double strength, Predicate<LivingRef> skip) {
    if (effects.isEmpty() || radius <= 0D) {
      return 0;
    }
    int reached = 0;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (reached >= SPLASH_LIMIT || !(entity instanceof LivingRef living) || living.isDead() || skip.test(living)) {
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
          give(thrower, living, effect, ticks, instant);
          any = true;
        }
      }
      reached += any ? 1 : 0;
    }
    return reached;
  }

  /**
   * Leaves a lingering cloud of {@code effects} at {@code center} for {@code ticks}: each creature that walks in takes
   * one dose at {@code strength}. False where fields do not exist and the caller bursts it as a splash.
   */
  static boolean linger(SimpleAdaptation<?> owner, PlayerRef thrower, Loc center, List<EffectInstance> effects,
                        double radius, double strength, int ticks) {
    FieldPort fields = FieldPort.current();
    if (effects.isEmpty() || radius <= 0D || !fields.available()) {
      return false;
    }
    FieldSpec spec = FieldSpec.builder(AdaptIds.EntityStyles.FIELD, radius)
        .shape(FieldSpec.Shape.CYLINDER, 0.5D)
        .lifetimeTicks(ticks)
        .owner(thrower)
        .args(FxArgs.builder().id("look", AdaptIds.Cues.RANGED_DOSE_POOL)
            .color("color", effects.stream().anyMatch(PotionDoses::harmful) ? HARMFUL_POOL : HELPFUL_POOL).build())
        .onEnter((Field field, EntityRef entity) -> dose(owner, thrower, entity, effects, strength))
        .build();
    return fields.open(center, spec).isPresent();
  }

  private static void dose(SimpleAdaptation<?> owner, PlayerRef thrower, EntityRef entity, List<EffectInstance> effects,
                           double strength) {
    if (!(entity instanceof LivingRef living) || living.isDead()) {
      return;
    }
    for (EffectInstance effect : effects) {
      if (harmful(effect) && (living.uuid().equals(thrower.uuid()) || !owner.canDamageTarget(thrower, living))) {
        continue;
      }
      boolean instant = registries().isInstantEffect(effect.type());
      int ticks = instant ? 1 : (int) Math.round(effect.durationTicks() * strength);
      if (ticks > 0) {
        give(thrower, living, effect, ticks, instant);
      }
    }
  }

  private static void give(PlayerRef thrower, LivingRef living, EffectInstance effect, int ticks, boolean instant) {
    living.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
    if (!instant && harmful(effect)) {
      EffectOwners.record(living, effect.type(), thrower.uuid(), 0);
    }
  }

  private static RegistryLookup registries() {
    return AdaptApi.platform().host().registries();
  }
}
