package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismEffectMarks;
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
  private static final List<Id> DEFENSIVE = List.of(Id.minecraft("resistance"), Id.minecraft("regeneration"),
      Id.minecraft("absorption"), Id.minecraft("health_boost"));
  private static final int RESTORED = 2;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBrewing.class));
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    for (Id effect : DEFENSIVE) {
      bench.platform.host().effect(effect, EffectCategory.BENEFICIAL, false);
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void eachFoodPointAddsTenSecondsAtLevelOne() {
    learn(1);
    drink(SPEED, 3600);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));

    int restored = eat();

    assertThat(restored).isPositive();
    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(1000 + 200 * restored);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aHigherLevelAddsMorePerFoodPoint() {
    learn(3);
    drink(SPEED, 6000);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));

    int restored = eat();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(1000 + 400 * restored);
  }

  @Test
  void totalExtensionStopsAtTheStartingLength() {
    learn(3);
    drink(SPEED, 1000);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));

    eat();
    eat();
    eat();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(2000);
  }

  @Test
  void theDefensiveEffectsAreNeverExtended() {
    learn(3);
    for (Id effect : DEFENSIVE) {
      drink(effect, 3600);
      bench.player.addEffect(EffectInstance.of(effect, 1000, 0));
    }

    eat();

    for (Id effect : DEFENSIVE) {
      assertThat(bench.player.effect(effect).durationTicks()).as(effect.path()).isEqualTo(1000);
    }
  }

  @Test
  void anEffectAnotherAbilityGrantedIsNotExtended() {
    learn(3);
    drink(SPEED, 3600);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));
    HerbalismEffectMarks.mark(bench.player, SPEED, System.currentTimeMillis() + 60_000L);

    eat();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(1000);
  }

  @Test
  void aNewDrinkStartsTheAllowanceAgain() {
    learn(3);
    drink(SPEED, 1000);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));
    eat();
    eat();
    eat();
    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(2000);

    drink(SPEED, 1000);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));
    int restored = eat();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(1000 + Math.min(400 * restored, 1000));
  }

  @Test
  void harmfulEffectsAndMealsWithoutTheHippoStayAsTheyWere() {
    bench.ability("herbalism", "brewing", AbilitySlot.FIRST, 3);
    drink(SPEED, 3600);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));
    eat();
    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(1000);

    learnHippo();
    drink(POISON, 3600);
    bench.player.addEffect(EffectInstance.of(POISON, 1000, 0));
    bench.player.removeEffect(SPEED);
    eat();

    assertThat(bench.player.effect(POISON).durationTicks()).isEqualTo(1000);
  }

  @Test
  void theMealSendsItsSwirlTintedByTheExtendedEffect() {
    learn(1);
    drink(SPEED, 3600);
    bench.player.addEffect(EffectInstance.of(SPEED, 1000, 0));

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      eat();

      assertThat(spy.named("steep_swirl")).singleElement().satisfies((HerbalismCueSpy.Sent sent) ->
          assertThat(sent.args().id("effect", null)).isEqualTo(SPEED));
    }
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

  /** Eats bread from 10 food and returns the points it restored, the hippo's bonus included. */
  private int eat() {
    bench.player.setFoodLevel(10);
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, new FakeItem(Id.minecraft("bread"), 1), Hand.MAIN_HAND,
        null));
    bench.player.setFoodLevel(10 + RESTORED);
    bench.advance(3);
    return bench.player.foodLevel() - 10;
  }
}
