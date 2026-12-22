package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Trag Oul, first ability: Bloodline Dash drains the creatures a dash passes. */
class BloodlineDashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashThroughZombiesDrainsThemToHealYou() {
    learn(1);
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setHealth(10D);
    AgilityMob first = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityMob second = AgilityMob.at(bench, "zombie", 1.5D, 0.5D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(first.damageTaken() + second.damageTaken()).isEqualTo(6D);
    assertThat(bench.player.health()).isEqualTo(16D);
  }

  @Test
  void aLevelOneDashThatDrainsItsWholeCapGivesTheChargeBack() {
    learn(1);
    AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityMob.at(bench, "zombie", 1.5D, 0.5D);
    AgilityMob.at(bench, "zombie", 1.5D, 1.5D);
    AgilityParents.sprintJump(bench);
    int charges = AgilityMoves.airCharges(bench.player);

    AgilityParents.leftClickAir(bench);

    assertThat(AgilityMoves.airCharges(bench.player)).isEqualTo(charges);
  }

  @Test
  void aDashThroughNothingDrainsNothing() {
    learn(3);
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setHealth(10D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(bench.player.health()).isEqualTo(10D);
  }

  @Test
  void theDrainSendsTheTrueFeetToFeetOffset() {
    learn(1);
    AgilityMob first = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityEffects effects = AgilityEffects.watch(bench);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(effects.cues("bloodline_drain")).isNotEmpty().first().satisfies((AdaptEffectEvent drain) ->
        assertThat(drain.args().number("dy", Double.NaN)).isCloseTo(bench.player.location().y() - first.location().y(), within(0.5D)));
  }

  @Test
  void thePlainBeamStopsShortOfTheDasher() {
    Loc from = new Loc(bench.world, 0D, 64D, 0D);
    Loc to = new Loc(bench.world, 4D, 64D, 0D);

    assertThat(BloodlineDash.shortOf(from, to).x()).isCloseTo(2.5D, within(1.0E-9D));
  }

  @Test
  void aFinishingDashOnlyHealsForTheHealthActuallyTaken() {
    learn(3);
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setHealth(10D);
    AgilityMob mob = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    mob.setHealth(1D);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    assertThat(bench.player.health()).isEqualTo(11D);
  }

  private void learn(int level) {
    bench.ability("agility", "tragoul", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
