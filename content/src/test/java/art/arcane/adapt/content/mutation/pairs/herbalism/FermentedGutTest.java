package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismEffectMarks;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Brewing, second ability: Fermented Gut turns harmful effects from the world into their opposites. */
class FermentedGutTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id HUNGER = Id.minecraft("hunger");
  private static final Id BAD_OMEN = Id.minecraft("bad_omen");
  private static final List<Id> HARMFUL = List.of(POISON, SLOWNESS, WEAKNESS, HUNGER, BAD_OMEN,
      Id.minecraft("mining_fatigue"), Id.minecraft("blindness"), Id.minecraft("darkness"), Id.minecraft("wither"),
      Id.minecraft("nausea"), Id.minecraft("levitation"));
  private static final List<Id> HELPFUL = List.of(REGENERATION, SPEED, STRENGTH, Id.minecraft("haste"),
      Id.minecraft("night_vision"), Id.minecraft("absorption"), Id.minecraft("resistance"), Id.minecraft("slow_falling"));
  private static final double Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBrewing.class));
    for (Id effect : HARMFUL) {
      bench.platform.host().effect(effect, EffectCategory.HARMFUL, false);
    }
    for (Id effect : HELPFUL) {
      bench.platform.host().effect(effect, EffectCategory.BENEFICIAL, false);
    }
    zombie = MutationKit.zombie(bench.world, 3.5D, Y, 0.5D);
    bench.player.setFoodLevel(20);
    bench.player.setSaturation(0F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("herbalism", "brewing", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "brewing", AbilitySlot.SECOND, FermentedGut.class)).isNotNull();
    bench.upgrade("herbalism", IronStomach.class, 1);
  }

  private void land(Id type, int ticks, int amplifier, EntityPotionEffectEvent.Cause cause, EntityRef source) {
    EffectInstance instance = EffectInstance.of(type, ticks, amplifier);
    bench.player.addEffect(instance);
    EntityPotionEffectEvent event = new EntityPotionEffectEvent(bench.player, type, null, instance,
        EntityPotionEffectEvent.Action.ADDED, cause);
    event.setSource(source);
    bench.adapt.post(event);
  }

  private void bite(Id type, int ticks, int amplifier) {
    land(type, ticks, amplifier, EntityPotionEffectEvent.Cause.ATTACK, zombie);
  }

  @Test
  void aMobsPoisonBecomesRegenerationAfterTheDelayAtHalfTheTimeAndCostsTwoFood() {
    learn(1);

    bite(POISON, 400, 1);
    bench.advance(39);
    assertThat(bench.player.hasEffect(POISON)).isTrue();
    bench.advance(2);

    assertThat(bench.player.hasEffect(POISON)).isFalse();
    assertThat(bench.player.effect(REGENERATION).durationTicks()).isEqualTo(200);
    assertThat(bench.player.effect(REGENERATION).amplifier()).isEqualTo(1);
    assertThat(bench.player.foodLevel()).isEqualTo(18);
    assertThat(HerbalismEffectMarks.marked(bench.player, REGENERATION)).isTrue();
  }

  @Test
  void aHigherLevelFlipsSoonerAndKeepsMoreOfTheTime() {
    learn(3);

    bite(POISON, 800, 0);
    bench.advance(21);

    assertThat(bench.player.hasEffect(POISON)).isFalse();
    assertThat(bench.player.effect(REGENERATION).durationTicks()).isEqualTo(600);
  }

  @Test
  void theInverseNeverOutlastsItsCapAtLevelOne() {
    learn(1);

    bite(POISON, 3000, 0);
    bench.advance(41);

    assertThat(bench.player.effect(REGENERATION).durationTicks()).isEqualTo(300);
  }

  @Test
  void theInverseNeverOutlastsItsCapAtLevelTwo() {
    learn(2);

    bite(POISON, 3000, 0);
    bench.advance(31);

    assertThat(bench.player.effect(REGENERATION).durationTicks()).isEqualTo(400);
  }

  @Test
  void everyListedEffectBecomesItsOpposite() {
    learn(3);
    bite(SLOWNESS, 400, 0);
    bite(WEAKNESS, 400, 0);
    bite(Id.minecraft("mining_fatigue"), 400, 0);
    bite(Id.minecraft("blindness"), 400, 0);
    bench.advance(21);

    assertThat(bench.player.hasEffect(SPEED)).isTrue();
    assertThat(bench.player.hasEffect(STRENGTH)).isTrue();
    assertThat(bench.player.hasEffect(Id.minecraft("haste"))).isTrue();
    assertThat(bench.player.hasEffect(Id.minecraft("night_vision"))).isTrue();
    assertThat(bench.player.hasEffect(SLOWNESS) || bench.player.hasEffect(WEAKNESS)).isFalse();
    bench.player.setFoodLevel(20);

    bite(Id.minecraft("wither"), 400, 0);
    bite(Id.minecraft("nausea"), 400, 0);
    bite(Id.minecraft("levitation"), 400, 0);
    bench.advance(21);

    assertThat(bench.player.hasEffect(Id.minecraft("absorption"))).isTrue();
    assertThat(bench.player.hasEffect(Id.minecraft("resistance"))).isTrue();
    assertThat(bench.player.hasEffect(Id.minecraft("slow_falling"))).isTrue();
  }

  @Test
  void hungerIsRemovedWithNoInverseAndNoFoodCost() {
    learn(3);

    bite(HUNGER, 400, 0);
    bench.advance(21);

    assertThat(bench.player.hasEffect(HUNGER)).isFalse();
    assertThat(bench.player.effects()).isEmpty();
    assertThat(bench.player.foodLevel()).isEqualTo(20);
  }

  @Test
  void myOwnPotionsAndFoodAreIgnoredEntirely() {
    learn(3);

    land(POISON, 400, 0, EntityPotionEffectEvent.Cause.POTION_SPLASH, bench.player);
    land(SLOWNESS, 400, 0, EntityPotionEffectEvent.Cause.POTION_DRINK, bench.player);
    land(HUNGER, 400, 0, EntityPotionEffectEvent.Cause.FOOD, bench.player);
    bench.advance(60);

    assertThat(bench.player.hasEffect(POISON)).isTrue();
    assertThat(bench.player.hasEffect(SLOWNESS)).isTrue();
    assertThat(bench.player.hasEffect(HUNGER)).isTrue();
    assertThat(bench.player.hasEffect(REGENERATION)).isFalse();
    assertThat(bench.player.foodLevel()).isEqualTo(20);
  }

  @Test
  void aSplashFromAnotherPlayerIsCleansedAndNeverInverted() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 4.5D, Y, 0.5D);

    land(POISON, 400, 0, EntityPotionEffectEvent.Cause.POTION_SPLASH, rival);
    bench.advance(21);

    assertThat(bench.player.hasEffect(POISON)).isFalse();
    assertThat(bench.player.hasEffect(REGENERATION)).isFalse();
    assertThat(bench.player.foodLevel()).isEqualTo(20);
  }

  @Test
  void aWitchsCloudWithNoThrowerStillFlips() {
    learn(3);

    land(POISON, 400, 0, EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD, null);
    bench.advance(21);

    assertThat(bench.player.hasEffect(REGENERATION)).isTrue();
  }

  @Test
  void eachTypeFlipsOnlyOncePerGap() {
    learn(1);
    bite(POISON, 400, 0);
    bench.advance(41);
    assertThat(bench.player.hasEffect(REGENERATION)).isTrue();
    bench.player.removeEffect(REGENERATION);

    bite(POISON, 400, 0);
    bench.advance(41);
    assertThat(bench.player.hasEffect(POISON)).as("inside the 20 second gap").isTrue();
    assertThat(bench.player.hasEffect(REGENERATION)).isFalse();

    bench.player.removeEffect(POISON);
    bench.advance(400);
    bite(POISON, 400, 0);
    bench.advance(41);

    assertThat(bench.player.hasEffect(REGENERATION)).as("after the gap").isTrue();
  }

  @Test
  void aFlipNeverTakesFoodUnderSix() {
    learn(3);
    bench.player.setFoodLevel(7);

    bite(POISON, 400, 0);
    bench.advance(21);

    assertThat(bench.player.hasEffect(POISON)).isTrue();
    assertThat(bench.player.foodLevel()).isEqualTo(7);

    bench.player.setFoodLevel(8);
    bite(SLOWNESS, 400, 0);
    bench.advance(21);

    assertThat(bench.player.hasEffect(SPEED)).isTrue();
    assertThat(bench.player.foodLevel()).isEqualTo(6);
  }

  @Test
  void badOmenAndUnlistedEffectsAreLeftAlone() {
    learn(3);

    bite(BAD_OMEN, 400, 0);
    bench.advance(30);

    assertThat(bench.player.hasEffect(BAD_OMEN)).isTrue();
    assertThat(bench.player.foodLevel()).isEqualTo(20);
  }

  @Test
  void aStrongerBuffAlreadyOnMeIsNotOverwritten() {
    learn(3);
    bench.player.addEffect(EffectInstance.of(REGENERATION, 2000, 3));

    bite(POISON, 400, 0);
    bench.advance(21);

    assertThat(bench.player.effect(REGENERATION).amplifier()).isEqualTo(3);
    assertThat(bench.player.hasEffect(POISON)).isTrue();
    assertThat(bench.player.foodLevel()).isEqualTo(20);
  }

  @Test
  void theFlipSendsItsCueWithTheEffectItBecame() {
    learn(1);

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      bite(POISON, 400, 0);
      assertThat(spy.named("fermented_gut")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        assertThat(sent.args().flag("flip")).isFalse();
        assertThat(sent.args().integer("ticks", 0)).isEqualTo(40);
      });
      bench.advance(41);

      assertThat(spy.named("fermented_gut")).hasSize(2);
      HerbalismCueSpy.Sent flip = spy.named("fermented_gut").get(1);
      assertThat(flip.args().flag("flip")).isTrue();
      assertThat(flip.args().id("from", null)).isEqualTo(POISON);
      assertThat(flip.args().id("to", null)).isEqualTo(REGENERATION);
    }
  }
}
