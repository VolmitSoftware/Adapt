package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterInvis;
import art.arcane.adapt.content.adaptation.hunter.HunterJumpBoost;
import art.arcane.adapt.content.adaptation.hunter.HunterLuck;
import art.arcane.adapt.content.adaptation.hunter.HunterRegen;
import art.arcane.adapt.content.adaptation.hunter.HunterResistance;
import art.arcane.adapt.content.adaptation.hunter.HunterSpeed;
import art.arcane.adapt.content.adaptation.hunter.HunterStrength;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Hunter, third ability: Adrenal Brew lifts your own running brews one level when a real attacker strikes. */
class AdrenalBrewTest {
  private static final int LONG = 600;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHunter.class));
    BrewTestKit.registries(bench.platform);
    bench.upgrade("hunter", BloodFrenzy.class, 1);
    zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
  }

  @AfterEach
  void stop() {
    Brews.clear();
    AdrenalBrew.clear();
    bench.close();
  }

  private void adrenal(int level) {
    bench.ability("brewing", "hunter", AbilitySlot.THIRD, level);
  }

  /** Drinks a brew of {@code type} at {@code amplifier} and has the effect running for {@code ticks}. */
  private void drink(Id type, int amplifier, int ticks) {
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(type, ticks, amplifier)));
    bench.player.addEffect(EffectInstance.of(type, ticks, amplifier));
  }

  private void struckBy(LivingRef attacker) {
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
  }

  private int amplifier(Id type) {
    return bench.player.effect(type).amplifier();
  }

  @Test
  void aRealAttackerRaisesARunningBrewOneLevelAndStaysBrewedLength() {
    adrenal(1);
    drink(BrewTestKit.SPEED, 1, LONG);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.ADRENAL_BREW);

    struckBy(zombie);

    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(2);
    assertThat(bench.player.effect(BrewTestKit.SPEED).durationTicks()).isEqualTo(85);
    assertThat(cues).hasSize(1);
  }

  @Test
  void everyRunningBrewRises() {
    adrenal(1);
    drink(BrewTestKit.SPEED, 1, LONG);
    drink(BrewTestKit.STRENGTH, 0, LONG);

    struckBy(zombie);

    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(2);
    assertThat(amplifier(BrewTestKit.STRENGTH)).isEqualTo(1);
  }

  @Test
  void theRiseStopsAtLevelThreeAndResistanceStopsAtLevelTwo() {
    adrenal(1);
    drink(BrewTestKit.STRENGTH, 2, LONG);
    drink(BrewTestKit.RESISTANCE, 1, LONG);
    drink(BrewTestKit.REGENERATION, 0, LONG);

    struckBy(zombie);

    assertThat(amplifier(BrewTestKit.STRENGTH)).isEqualTo(2);
    assertThat(amplifier(BrewTestKit.RESISTANCE)).isEqualTo(1);
    assertThat(amplifier(BrewTestKit.REGENERATION)).isEqualTo(1);
  }

  @Test
  void resistanceRisesFromLevelOneToTwo() {
    adrenal(1);
    drink(BrewTestKit.RESISTANCE, 0, LONG);

    struckBy(zombie);

    assertThat(amplifier(BrewTestKit.RESISTANCE)).isEqualTo(1);
  }

  @Test
  void furtherHitsRefreshTheTimeButNeverStack() {
    adrenal(1);
    drink(BrewTestKit.SPEED, 1, LONG);
    struckBy(zombie);

    bench.advance(60);
    // The first Blood Frenzy can impose Hunger. Only a hit with a live reflex can renew the surge.
    bench.player.removeEffect(HunterStruck.HUNGER);
    struckBy(zombie);
    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(2);

    bench.advance(60);
    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(2);

    bench.advance(30);
    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(1);
  }

  @Test
  void aSuppressedStruckReflexDoesNotExtendTheSurge() {
    adrenal(1);
    drink(BrewTestKit.SPEED, 1, LONG);
    struckBy(zombie);
    bench.advance(60);
    bench.player.addEffect(EffectInstance.of(HunterStruck.HUNGER, 120, 1));

    struckBy(zombie);
    bench.advance(21);

    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(1);
  }

  @Test
  void theEffectReturnsToItsLevelWithTheTimeItHadLeft() {
    adrenal(1);
    drink(BrewTestKit.SPEED, 1, LONG);
    struckBy(zombie);

    bench.advance(81);

    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(1);
    assertThat(bench.player.effect(BrewTestKit.SPEED).durationTicks()).isCloseTo(LONG - 80, within(2));
  }

  @Test
  void theWindowGrowsWithLevel() {
    adrenal(3);
    drink(BrewTestKit.SPEED, 1, LONG);
    struckBy(zombie);

    bench.advance(100);
    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(2);

    bench.advance(25);
    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(1);
  }

  @Test
  void selfDamageAndFallsDoNotTrigger() {
    adrenal(1);
    drink(BrewTestKit.SPEED, 1, LONG);

    struckBy(bench.player);
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 4D, FinalDamage.IDENTITY));

    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(1);
  }

  @Test
  void aBeaconEffectAfterTheBrewsEndTickIsNotRaised() {
    adrenal(1);
    drink(BrewTestKit.SPEED, 1, 40);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.SPEED, 2_000, 1));
    bench.advance(41);

    struckBy(zombie);

    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(1);
  }

  @Test
  void withoutAnEnabledStruckAdaptationNothingRises() {
    adrenal(1);
    bench.upgrade("hunter", BloodFrenzy.class, 0);
    for (Id id : List.of(HunterStrength.ID, HunterSpeed.ID, HunterRegen.ID, HunterResistance.ID, HunterInvis.ID,
        HunterJumpBoost.ID, HunterLuck.ID)) {
      Adaptation<?> original = bench.registry.getAdaptation(id);
      ((AdaptationConfig) original.getConfig()).enabled = false;
    }
    assertThat(HunterStruck.holdsStruck(bench.player)).isFalse();
    drink(BrewTestKit.SPEED, 1, LONG);

    struckBy(zombie);

    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(1);
  }

  @Test
  void anEffectYouDidNotBrewIsNotRaised() {
    adrenal(1);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.SPEED, LONG, 1));

    struckBy(zombie);

    assertThat(amplifier(BrewTestKit.SPEED)).isEqualTo(1);
  }
}
