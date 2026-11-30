package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Trag'oul, third ability: Plague Smoke spreads Poison or Wither through the cloud. */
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

  @Test
  void aPoisonedMobInTheCloudPassesItToTheOthers() {
    bench.ability("stealth", "tragoul", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "tragoul", AbilitySlot.THIRD, PlagueSmoke.class)).isNotNull();
    StealthPairMob carrier = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    carrier.addEffect(EffectInstance.of(POISON, 400, 1));
    StealthPairMob other = StealthPairMob.at(bench.world, 1.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(other.effect(POISON).durationTicks()).isEqualTo(60);
  }

  @Test
  void aCloudWithNoCarrierSpreadsNothing() {
    bench.ability("stealth", "tragoul", AbilitySlot.THIRD, 3);
    StealthPairMob other = StealthPairMob.at(bench.world, 1.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(other.hasEffect(POISON)).isFalse();
  }
}
