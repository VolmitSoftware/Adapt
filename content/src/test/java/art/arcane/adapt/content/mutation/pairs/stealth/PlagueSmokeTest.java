package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Trag'oul, third ability: Plague Smoke withers every mob in the cloud, or spreads the Poison or Wither one already carries. */
class PlagueSmokeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id POISON = Id.minecraft("poison");
  private static final Id WITHER = Id.minecraft("wither");

  @Test
  void aCloudWithNoCarrierWithersEveryMobInside() {
    bench.ability("stealth", "tragoul", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "tragoul", AbilitySlot.THIRD, PlagueSmoke.class)).isNotNull();
    StealthPairMob first = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    StealthPairMob second = StealthPairMob.at(bench.world, 1.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(first.effect(WITHER).durationTicks()).isEqualTo(80);
    assertThat(first.effect(WITHER).amplifier()).isZero();
    assertThat(second.effect(WITHER).durationTicks()).isEqualTo(80);
  }

  @Test
  void theWitherLastsEightSecondsAtLevelThree() {
    bench.ability("stealth", "tragoul", AbilitySlot.THIRD, 3);
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(mob.effect(WITHER).durationTicks()).isEqualTo(160);
  }

  @Test
  void aPoisonedMobInTheCloudPassesItToTheOthersAtLevelOne() {
    bench.ability("stealth", "tragoul", AbilitySlot.THIRD, 1);
    StealthPairMob carrier = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    carrier.addEffect(EffectInstance.of(POISON, 400, 1));
    StealthPairMob other = StealthPairMob.at(bench.world, 1.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(other.effect(POISON).durationTicks()).isEqualTo(80);
    assertThat(other.effect(POISON).amplifier()).isZero();
    assertThat(other.hasEffect(WITHER)).isFalse();
  }

  @Test
  void aMobWalkingInLaterStillCatchesIt() {
    bench.ability("stealth", "tragoul", AbilitySlot.THIRD, 1);
    StealthPairMob late = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, -8.5D);

    PairTests.throwPellet(bench, "gunpowder");
    assertThat(late.hasEffect(WITHER)).isFalse();
    late.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D));
    bench.advance(10);

    assertThat(late.effect(WITHER).durationTicks()).isEqualTo(80);
  }

  @Test
  void eachMobIsDosedOncePerPellet() {
    bench.ability("stealth", "tragoul", AbilitySlot.THIRD, 1);
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");
    mob.removeEffect(WITHER);
    bench.advance(10);

    assertThat(mob.hasEffect(WITHER)).isFalse();
  }

  @Test
  void playersInTheCloudAreSpared() {
    bench.ability("stealth", "tragoul", AbilitySlot.THIRD, 1);
    StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(bench.player.hasEffect(WITHER)).isFalse();
  }

  @Test
  void thePlagueHasAShorterRestAtTopRankBetweenPellets() {
    bench.ability("stealth", "tragoul", AbilitySlot.THIRD, 3);
    PlagueSmoke plague = bench.handler("stealth", "tragoul", AbilitySlot.THIRD, PlagueSmoke.class);
    StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(bench.ready(plague)).isFalse();
    assertThat(plague.cooldownMillis(1)).isEqualTo(12_000L);
    assertThat(plague.cooldownMillis(3)).isEqualTo(8_000L);
  }
}
