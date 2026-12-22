package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Potions and effect categories the Discovery and Brewing ability tests share. */
final class BrewBench {
  static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  static final Id WATER_BREATHING = Id.minecraft("water_breathing");
  static final Id REGENERATION = Id.minecraft("regeneration");
  static final Id ABSORPTION = Id.minecraft("absorption");
  static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  static final Id POISON = Id.minecraft("poison");
  static final Id WITHER = Id.minecraft("wither");
  static final Id WEAKNESS = Id.minecraft("weakness");
  static final Id SPEED = Id.minecraft("speed");

  private BrewBench() {
  }

  /** Teaches the fake registries which effects help, which harm and which act once. */
  static void registries(SignatureBench bench) {
    for (Id effect : List.of(FIRE_RESISTANCE, SLOW_FALLING, WATER_BREATHING, REGENERATION, ABSORPTION, SPEED)) {
      bench.platform.host().effect(effect, EffectCategory.BENEFICIAL, false);
    }
    for (Id effect : List.of(POISON, WITHER, WEAKNESS)) {
      bench.platform.host().effect(effect, EffectCategory.HARMFUL, false);
    }
    bench.platform.host().effect(INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
  }

  /** A drinkable potion giving {@code effects}. */
  static FakeItem potion(EffectInstance... effects) {
    return bottle("potion", effects);
  }

  /** A bottle of {@code type}, such as {@code splash_potion}, giving {@code effects}. */
  static FakeItem bottle(String type, EffectInstance... effects) {
    FakeItem item = new FakeItem(Id.minecraft(type), 1);
    item.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(effects)));
    return item;
  }

  /** The bench player's splash potion breaks at {@code at}, reaching each of {@code hit} in full. */
  static PotionSplashEvent splash(SignatureBench bench, FakeItem potion, Loc at, LivingRef... hit) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), at);
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef living : hit) {
      affected.put(living, 1D);
    }
    return bench.adapt.post(new PotionSplashEvent(thrown, potion, art.arcane.adapt.content.mutation.pairs.brewing.Brews.effects(potion),
        affected));
  }
}
