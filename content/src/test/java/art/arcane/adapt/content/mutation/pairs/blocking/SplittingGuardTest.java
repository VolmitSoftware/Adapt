package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Axes, first ability: Splitting Guard splits blocked attackers' armor and cashes it with the axe. */
class SplittingGuardTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "axes", SkillAxes.class);
    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockedHitAddsOneShredStack() {
    shield.ability(AbilitySlot.FIRST, 1, SplittingGuard.class);
    SunderingCleave cleave = shield.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 4D);
    assertThat(cleave.stacks(shield.bench.player, attacker)).isEqualTo(1);

    shield.blocked(attacker, 4D);
    assertThat(cleave.stacks(shield.bench.player, attacker)).isEqualTo(2);
  }

  @Test
  void aParryFillsTheStackCapAtOnce() {
    shield.ability(AbilitySlot.FIRST, 1, SplittingGuard.class);
    SunderingCleave cleave = shield.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(cleave.stacks(shield.bench.player, attacker)).isEqualTo(cleave.getMaxStacks(1));
  }

  @Test
  void withoutSunderingCleaveEachStackStripsTwoArmor() {
    shield.ability(AbilitySlot.FIRST, 1, SplittingGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    attacker.setAttributeBase(Attributes.ARMOR, 10D);

    shield.blocked(attacker, 4D);
    assertThat(attacker.attributeValue(Attributes.ARMOR)).isCloseTo(8D, within(0.001D));

    shield.blocked(attacker, 4D);
    assertThat(attacker.attributeValue(Attributes.ARMOR)).isCloseTo(6D, within(0.001D));
  }

  @Test
  void theNextAxeHitOnFullyShredArmorLandsHarderOnceAndOnlyThere() {
    shield.ability(AbilitySlot.FIRST, 1, SplittingGuard.class);
    shield.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    FakeLiving bystander = shield.zombie(-3D, 2.5D);
    shield.parry(attacker);

    double plain = shield.bench.kit.hit(shield.bench.player, bystander, 5D, false).damage();
    double felled = shield.bench.kit.hit(shield.bench.player, attacker, 5D, false).damage();
    double again = shield.bench.kit.hit(shield.bench.player, attacker, 5D, false).damage();

    assertThat(plain).isCloseTo(5D, within(1.0E-6D));
    assertThat(felled).isCloseTo(6.5D, within(1.0E-6D));
    assertThat(again).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void theBonusGrowsWithLevel() {
    shield.ability(AbilitySlot.FIRST, 3, SplittingGuard.class);
    shield.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.parry(attacker);

    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 5D, false).damage()).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void aPartlyShreddedTargetGetsNoBonus() {
    shield.ability(AbilitySlot.FIRST, 1, SplittingGuard.class);
    shield.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 4D);

    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 5D, false).damage()).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void theBonusIsGoneOnceTheWindowCloses() throws InterruptedException {
    SplittingGuard guard = shield.ability(AbilitySlot.FIRST, 1, SplittingGuard.class);
    guard.getConfig().bonusWindowMillis = 5L;
    shield.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.parry(attacker);
    Thread.sleep(30L);

    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 5D, false).damage()).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void aParryDisablesAShieldHoldersShield() {
    shield.ability(AbilitySlot.FIRST, 3, SplittingGuard.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, 61D, 2.5D);
    rival.inventory().setOffHand(FakeItem.tool("shield", 336));
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();

    shield.struck(rival, 4D);

    assertThat(rival.cooldownTicks(BlockingShields.SHIELD)).isEqualTo(100);
  }

  @Test
  void aPlainBlockOrAnAttackerWithoutAShieldDisablesNothing() {
    shield.ability(AbilitySlot.FIRST, 3, SplittingGuard.class);
    FakePlayer armed = shield.bench.platform.player("Armed", 0.5D, 61D, 2.5D);
    armed.inventory().setOffHand(FakeItem.tool("shield", 336));
    FakePlayer bare = shield.bench.platform.player("Bare", -0.5D, 61D, 2.5D);

    shield.blocked(armed, 4D);
    shield.parry(bare);

    assertThat(armed.cooldownTicks(BlockingShields.SHIELD)).isZero();
    assertThat(bare.cooldownTicks(BlockingShields.SHIELD)).isZero();
  }

  @Test
  void withoutAnAxeNothingIsSplit() {
    shield.ability(AbilitySlot.FIRST, 3, SplittingGuard.class);
    SunderingCleave cleave = shield.bench.upgrade("axes", SunderingCleave.class, 1);
    shield.bench.player.holding(FakeItem.empty());
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(cleave.stacks(shield.bench.player, attacker)).isZero();
  }
}
