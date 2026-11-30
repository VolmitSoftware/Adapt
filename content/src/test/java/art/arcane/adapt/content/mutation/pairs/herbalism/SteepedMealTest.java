package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Brewing, first ability: Steeped Meal stretches beneficial potions when you eat. */
class SteepedMealTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBrewing.class));
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHippoMealAddsTimePerFoodPointToABeneficialPotion() {
    learn(1);
    drink(SPEED, 3600);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));
    bench.player.setFoodLevel(10);

    eat();

    int restored = bench.player.foodLevel() - 10;
    assertThat(restored).isPositive();
    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(1000 + (80 * restored));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void itNeverRunsPastThePotionsStartingLength() {
    learn(3);
    drink(SPEED, 1100);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));
    bench.player.setFoodLevel(5);

    eat();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(1100);
  }

  @Test
  void harmfulEffectsAndMealsWithoutTheHippoStayAsTheyWere() {
    bench.ability("herbalism", "brewing", AbilitySlot.FIRST, 3);
    drink(SPEED, 3600);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));
    bench.player.setFoodLevel(10);
    eat();
    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(1000);

    learnHippo();
    drink(POISON, 3600);
    bench.player.addEffect(EffectInstance.of(POISON, 1000, 0));
    bench.player.removeEffect(SPEED);
    eat();

    assertThat(bench.player.effect(POISON).durationTicks()).isEqualTo(1000);
  }

  private void learn(int level) {
    bench.ability("herbalism", "brewing", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "brewing", AbilitySlot.FIRST, SteepedMeal.class)).isNotNull();
    learnHippo();
  }

  private void learnHippo() {
    bench.upgrade("herbalism", IronStomach.class, 1);
  }

  private void drink(Id effect, int ticks) {
    EffectInstance instance = EffectInstance.of(effect, ticks, 0);
    bench.player.addEffect(instance);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, effect, null, instance,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_DRINK));
  }

  private void eat() {
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, new FakeItem(Id.minecraft("bread"), 1), Hand.MAIN_HAND,
        null));
    bench.player.setFoodLevel(Math.min(20, bench.player.foodLevel() + 2));
    bench.advance(3);
  }
}
