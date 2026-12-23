package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.stealth.StealthUnseen;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Hunter, third ability: Wounded Prey makes a badly wounded mob panic and count as unseen. */
class WoundedPreyTest {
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
  void aHitThatLeavesAMobUnderTheThresholdMakesItPanic() {
    bench.ability("stealth", "hunter", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "hunter", AbilitySlot.THIRD, WoundedPrey.class)).isNotNull();
    StealthPairMob above = PairTests.mob(bench);
    StealthPairMob under = PairTests.mob(bench);

    wound(above, 14D, 4D);
    wound(under, 12D, 4D);

    assertThat(StealthUnseen.marked(above, bench.player)).as("10 of 20 is above the 40 percent line").isFalse();
    assertThat(StealthUnseen.marked(under, bench.player)).as("8 of 20 is on the line").isTrue();
  }

  @Test
  void aHigherLevelPanicsMobsSooner() {
    bench.ability("stealth", "hunter", AbilitySlot.THIRD, 3);
    StealthPairMob mob = PairTests.mob(bench);
    wound(mob, 16D, 4D);
    assertThat(StealthUnseen.marked(mob, bench.player)).as("12 of 20 at level 3").isTrue();

    bench.kit.learn("stealth", "hunter", AbilitySlot.THIRD, 1);
    StealthPairMob other = PairTests.mob(bench);
    wound(other, 16D, 4D);
    assertThat(StealthUnseen.marked(other, bench.player)).as("12 of 20 at level 1").isFalse();
  }

  @Test
  void aMobPanicsOnlyOnce() {
    bench.ability("stealth", "hunter", AbilitySlot.THIRD, 3);
    StealthPairMob mob = PairTests.mob(bench);

    wound(mob, 12D, 4D);
    wound(mob, 6D, 2D);
    wound(mob, 3D, 1D);

    assertThat(bench.profile.getData().getStat("stealth.wounded-prey.panics")).isEqualTo(1D);
  }

  @Test
  void aPanickedMobDropsItsTargetAndCountsAsUnseen() {
    bench.ability("stealth", "hunter", AbilitySlot.THIRD, 1);
    StealthPairMob mob = PairTests.mob(bench);
    mob.setTarget(bench.player);

    wound(mob, 12D, 4D);
    bench.advance(2);

    assertThat(mob.target()).isNull();
    assertThat(PairTests.target(bench, mob, bench.player).isCancelled()).as("refuses you while it panics").isTrue();
    assertThat(StealthKit.unseenBy(bench.player, mob)).isTrue();
  }

  @Test
  void theNextHitOnAPanickedMobIsAnOpeningForDeathMark() {
    bench.ability("stealth", "hunter", AbilitySlot.THIRD, 1);
    bench.upgrade("stealth", DeathMark.class, 3);
    StealthPairMob mob = PairTests.mob(bench);
    StealthPairMob bystander = PairTests.mob(bench);

    wound(mob, 12D, 4D);
    mob.setHealth(8D);

    assertThat(bench.kit.hit(bench.player, mob, 1D, false).damage()).as("executed").isGreaterThanOrEqualTo(mob.health());
    assertThat(bench.kit.hit(bench.player, bystander, 1D, false).damage()).as("an unwounded mob is a plain hit").isEqualTo(1D);
  }

  @Test
  void aPanickedMobLeavesABloodTrailAboveStalkersTrailsOwnWoundLine() {
    bench.ability("stealth", "hunter", AbilitySlot.THIRD, 3);
    StalkersTrail trail = bench.upgrade("hunter", StalkersTrail.class, 1);
    StealthPairMob mob = PairTests.mob(bench);

    wound(mob, 16D, 4D);

    assertThat(StealthUnseen.marked(mob, bench.player)).as("12 of 20 panics at level 3").isTrue();
    assertThat(trail.wounds.trails(bench.player.uuid(), mob.uuid())).isTrue();
  }

  @Test
  void bossesNeverPanic() {
    bench.ability("stealth", "hunter", AbilitySlot.THIRD, 3);
    StealthPairMob boss = PairTests.mob(bench);
    boss.setAttributeBase(Attributes.MAX_HEALTH, 400D);
    boss.setHealth(150D);

    bench.kit.hit(bench.player, boss, 100D, false);

    assertThat(StealthUnseen.marked(boss, bench.player)).isFalse();
  }

  /** The mob stands at {@code before} health when the player's hit of {@code damage} lands. */
  private void wound(StealthPairMob mob, double before, double damage) {
    mob.setHealth(before);
    bench.kit.hit(bench.player, mob, damage, false);
  }
}
