package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterSnareLine;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Hunter, third ability: Snare Ambush makes your first hit on a snared mob an Assassinate. */
class SnareAmbushTest {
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
  void theFirstHitOnASnaredMobGetsThreeQuartersOfAssassinatesMultiplier() {
    bench.ability("stealth", "hunter", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "hunter", AbilitySlot.THIRD, SnareAmbush.class)).isNotNull();
    StealthPairMob mob = snared();

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isCloseTo(7D, within(1.0E-9D));
    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).as("second hit").isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theTopLevelGetsTheWholeMultiplier() {
    bench.ability("stealth", "hunter", AbilitySlot.THIRD, 3);

    assertThat(bench.kit.hit(bench.player, snared(), 4D, false).damage()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aFreeMobTakesAnOrdinaryHit() {
    bench.ability("stealth", "hunter", AbilitySlot.THIRD, 3);

    assertThat(bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage()).isCloseTo(4D, within(1.0E-9D));
  }

  private StealthPairMob snared() {
    StealthPairMob mob = PairTests.mob(bench);
    mob.setModifier(Attributes.MOVEMENT_SPEED, new AttributeMod(
        AdaptAttributeService.get().modifierKey(HunterSnareLine.ID.toString(), "root"), -1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL));
    return mob;
  }
}
