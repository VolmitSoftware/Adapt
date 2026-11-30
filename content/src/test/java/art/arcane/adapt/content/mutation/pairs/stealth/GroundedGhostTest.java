package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Kinetics, third ability: Grounded Ghost braces you while your Ghost's Armor is full. */
class GroundedGhostTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullLayerBracesYouAgainstKnockback() {
    bench.ability("stealth", "kinetics", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "kinetics", AbilitySlot.THIRD, GroundedGhost.class)).isNotNull();
    double before = bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    bench.upgrade("stealth", UmbralForm.class, 1);
    PairTests.ghostArmor(bench, 8D);

    PairTests.move(bench, 0D);

    assertThat(bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isCloseTo(before + 0.3D, within(1.0E-9D));
  }

  @Test
  void aPartLayerGivesNoBrace() {
    bench.ability("stealth", "kinetics", AbilitySlot.THIRD, 3);
    double before = bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    bench.upgrade("stealth", UmbralForm.class, 1);
    PairTests.ghostArmor(bench, 2D);

    PairTests.move(bench, 0D);

    assertThat(bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isCloseTo(before, within(1.0E-9D));
  }
}
