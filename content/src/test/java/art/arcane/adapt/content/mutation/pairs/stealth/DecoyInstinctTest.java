package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Hunter, second ability: Decoy Instinct gives Hunter's Strength when your decoy is struck. */
class DecoyInstinctTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobStrikingTheDecoyGivesHuntersStrengthOncePerDecoy() {
    bench.ability("stealth", "hunter", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "hunter", AbilitySlot.SECOND, DecoyInstinct.class)).isNotNull();
    bench.upgrade("hunter", BloodFrenzy.class, 1);
    double before = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isGreaterThan(before);
    double struck = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);
    PairTests.strike(bench, mob, decoy, 4D);
    assertThat(bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).as("once per decoy").isEqualTo(struck);
  }

  @Test
  void withoutHuntersStrengthTheDecoyGivesNothing() {
    bench.ability("stealth", "hunter", AbilitySlot.SECOND, 3);
    double before = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);
    FakeLiving decoy = PairTests.decoy(bench);

    PairTests.strike(bench, PairTests.mob(bench), decoy, 4D);

    assertThat(bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(before);
  }
}
