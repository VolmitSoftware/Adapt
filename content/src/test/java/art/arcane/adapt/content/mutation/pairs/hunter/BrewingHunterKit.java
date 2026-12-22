package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestPlatform;

import java.util.LinkedHashMap;
import java.util.Map;

/** Effect categories, vanilla potions and splashes the Hunter and Brewing tests share. */
final class BrewingHunterKit {
  static final Id POISON = Id.minecraft("poison");
  static final Id WEAKNESS = Id.minecraft("weakness");
  static final Id SLOWNESS = Id.minecraft("slowness");
  static final Id BLINDNESS = Id.minecraft("blindness");
  static final Id WITHER = Id.minecraft("wither");
  static final Id REGENERATION = Id.minecraft("regeneration");
  static final Id RESISTANCE = Id.minecraft("resistance");
  static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  static final Id NIGHT_VISION = Id.minecraft("night_vision");
  static final Id INSTANT_HEALTH = Id.minecraft("instant_health");

  private BrewingHunterKit() {
  }

  /** Gives the fake registries the effect categories and the vanilla potions the tests drink and throw. */
  static void registries(TestPlatform platform) {
    for (Id effect : new Id[]{POISON, WEAKNESS, SLOWNESS, BLINDNESS, WITHER, Id.minecraft("mining_fatigue"),
        Id.minecraft("darkness"), Id.minecraft("nausea"), Id.minecraft("levitation")}) {
      platform.host().effect(effect, EffectCategory.HARMFUL, false);
    }
    for (Id effect : new Id[]{REGENERATION, RESISTANCE, FIRE_RESISTANCE, NIGHT_VISION}) {
      platform.host().effect(effect, EffectCategory.BENEFICIAL, false);
    }
    platform.host().effect(INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    platform.host().potion(Id.minecraft("healing"), EffectInstance.of(INSTANT_HEALTH, 1, 0));
    platform.host().potion(Id.minecraft("regeneration"), EffectInstance.of(REGENERATION, 900, 0));
    platform.host().potion(Id.minecraft("night_vision"), EffectInstance.of(NIGHT_VISION, 3600, 0));
    platform.host().potion(Id.minecraft("fire_resistance"), EffectInstance.of(FIRE_RESISTANCE, 3600, 0));
    platform.host().potion(Id.minecraft("poison"), EffectInstance.of(POISON, 900, 0));
  }

  /** A potion of {@code type} bottles giving {@code effects}. */
  static ItemRef potion(Potions.Type type, EffectInstance... effects) {
    Potions.Builder builder = Potions.of(type);
    for (EffectInstance effect : effects) {
      builder.addEffect(effect);
    }
    return builder.build();
  }

  /** The bench player's thrown {@code potion} breaks at {@code at}, reaching each of {@code hit} in full. */
  static PotionSplashEvent splash(SignatureBench bench, ItemRef potion, Loc at, LivingRef... hit) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), at);
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef living : hit) {
      affected.put(living, 1D);
    }
    return bench.adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), affected));
  }
}
