package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.brewing.BrewHookKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Brewing, second ability: Carried Venom hands a thrown harmful potion to what a dash or slide passes. */
class CarriedVenomTest {
  private static final Id POISON = BrewHookKit.POISON;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillBrewing.class));
    BrewHookKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashAfterAHarmfulThrowPoisonsWhatItPassesForHalfTheDurationAtLevelOne() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    throwPotion(EffectInstance.of(POISON, 600, 0));

    dash();

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(300);
  }

  @Test
  void aSlideCarriesTheThrowTooAndTheLevelScalesTheShare() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    throwPotion(EffectInstance.of(POISON, 600, 1));

    AgilityParents.slide(bench);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(600);
    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(1);
  }

  @Test
  void aDashWithoutAThrowCarriesNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    dash();

    assertThat(zombie.hasEffect(POISON)).isFalse();
  }

  @Test
  void aDashAfterTheWindowCarriesNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    throwPotion(EffectInstance.of(POISON, 600, 0));

    bench.advance(170);
    dash();

    assertThat(zombie.hasEffect(POISON)).isFalse();
  }

  @Test
  void aHelpfulPotionNeverSpreads() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    throwPotion(EffectInstance.of(BrewHookKit.SPEED, 600, 0));

    dash();

    assertThat(zombie.hasEffect(BrewHookKit.SPEED)).isFalse();
  }

  @Test
  void oneBottleReachesAtMostThreeCreaturesAtLevelOne() {
    learn(1);
    List<AgilityMob> crowd = List.of(AgilityMob.at(bench, "zombie", 0.5D, 1.5D), AgilityMob.at(bench, "zombie", 1.5D, 0.5D),
        AgilityMob.at(bench, "zombie", -0.5D, 0.5D), AgilityMob.at(bench, "zombie", 0.5D, -0.5D));
    throwPotion(EffectInstance.of(POISON, 600, 0));

    dash();

    assertThat(crowd.stream().filter((AgilityMob mob) -> mob.hasEffect(POISON)).count()).isEqualTo(3L);
  }

  @Test
  void aSecondDashDoesNotSpendTheSameBottleOnTheSameCreatureTwice() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    throwPotion(EffectInstance.of(POISON, 600, 0));
    dash();
    zombie.removeEffect(POISON);

    bench.advance(20);
    dash();

    assertThat(zombie.hasEffect(POISON)).isFalse();
  }

  @Test
  void aPetOfYoursIsNeverPoisoned() {
    learn(3);
    FakeLiving wolf = BrewHookKit.pet(bench, 0.5D);
    throwPotion(EffectInstance.of(POISON, 600, 0));

    dash();

    assertThat(wolf.hasEffect(POISON)).isFalse();
  }

  private void throwPotion(EffectInstance effect) {
    ItemRef potion = BrewHookKit.brewed(bench.player, Potions.Type.SPLASH, effect);
    FakeProjectile thrown = bench.world.add(new FakeProjectile(potion.type(), bench.player.location()));
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    bench.adapt.post(new ProjectileLaunchEvent(thrown));
  }

  private void dash() {
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.advance(2);
  }

  private void learn(int level) {
    bench.ability("agility", "brewing", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
