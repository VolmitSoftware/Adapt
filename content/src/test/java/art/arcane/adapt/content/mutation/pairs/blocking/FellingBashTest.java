package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Axes, second ability: Felling Bash carries an axe bash down the line behind the target. */
class FellingBashTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double AXE_HIT = 9D;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "axes", SkillAxes.class);
    shield.bench.player.holding(FakeItem.tool("diamond_axe", 1500));
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void everyCreatureInTheLineTakesTheAxeHitTimesTheShare() {
    shield.ability(AbilitySlot.SECOND, 1, FellingBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving first = shield.zombie(0.5D, 3.5D);
    FakeLiving last = shield.zombie(0.9D, 6.5D);

    shield.bash(target, 5D);

    assertThat(target.damageTaken()).isCloseTo(AXE_HIT * 0.7D, within(1.0E-6D));
    assertThat(first.damageTaken()).isCloseTo(AXE_HIT * 0.7D, within(1.0E-6D));
    assertThat(last.damageTaken()).isCloseTo(AXE_HIT * 0.7D, within(1.0E-6D));
  }

  @Test
  void onlyTheCorridorBehindTheTargetIsFelled() {
    shield.ability(AbilitySlot.SECOND, 1, FellingBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving beside = shield.zombie(3.5D, 4D);
    FakeLiving behindTheStriker = shield.zombie(0.5D, -2D);
    FakeLiving tooFar = shield.zombie(0.5D, 8D);

    shield.bash(target, 5D);

    assertThat(beside.damageTaken()).isZero();
    assertThat(behindTheStriker.damageTaken()).isZero();
    assertThat(tooFar.damageTaken()).isZero();
  }

  @Test
  void theTopLevelReachesFartherAndHitsForTheFullAxe() {
    shield.ability(AbilitySlot.SECOND, 3, FellingBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving far = shield.zombie(0.5D, 8.5D);

    shield.bash(target, 5D);

    assertThat(far.damageTaken()).isCloseTo(AXE_HIT, within(1.0E-6D));
    assertThat(target.damageTaken()).isCloseTo(AXE_HIT, within(1.0E-6D));
  }

  @Test
  void aBashFellsSixCreaturesAtMost() {
    shield.ability(AbilitySlot.SECOND, 3, FellingBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    List<FakeLiving> column = new ArrayList<>();
    for (int index = 0; index < 8; index++) {
      column.add(shield.zombie(0.5D, 3D + (index * 0.5D)));
    }

    shield.bash(target, 5D);

    int struck = target.damageTaken() > 0D ? 1 : 0;
    for (FakeLiving creature : column) {
      struck += creature.damageTaken() > 0D ? 1 : 0;
    }
    assertThat(struck).isEqualTo(6);
    assertThat(column.get(0).damageTaken()).isGreaterThan(0D);
    assertThat(column.get(7).damageTaken()).isZero();
  }

  @Test
  void feltMobsCarryShredAndAreHeldDown() {
    shield.ability(AbilitySlot.SECOND, 1, FellingBash.class);
    SunderingCleave cleave = shield.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving behind = shield.zombie(0.5D, 4D);

    shield.bash(target, 5D);

    assertThat(cleave.stacks(shield.bench.player, behind)).isGreaterThanOrEqualTo(2);
    assertThat(cleave.stacks(shield.bench.player, target)).isGreaterThanOrEqualTo(2);
    assertThat(behind.effect(SLOWNESS).amplifier()).isEqualTo(3);
    assertThat(behind.hasEffect(Id.minecraft("jump_boost"))).isTrue();
    assertThat(behind.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void playersTakeTheHitAndTheKnockbackButNoSlow() {
    shield.ability(AbilitySlot.SECOND, 1, FellingBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, 61D, 4D);

    shield.bash(target, 5D);

    assertThat(rival.damageTaken()).isCloseTo(AXE_HIT * 0.7D, within(1.0E-6D));
    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
    assertThat(rival.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void namedCreaturesAreSkipped() {
    shield.ability(AbilitySlot.SECOND, 1, FellingBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving named = shield.zombie(0.5D, 4D);
    named.setCustomName("Bessie", true);

    shield.bash(target, 5D);

    assertThat(named.damageTaken()).isZero();
  }

  @Test
  void aBashWithoutAnAxeFellsNothing() {
    shield.ability(AbilitySlot.SECOND, 3, FellingBash.class);
    shield.bench.player.holding(FakeItem.empty());
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving behind = shield.zombie(0.5D, 4D);

    shield.bash(target, 5D);

    assertThat(behind.damageTaken()).isZero();
    assertThat(target.damageTaken()).isZero();
  }
}
