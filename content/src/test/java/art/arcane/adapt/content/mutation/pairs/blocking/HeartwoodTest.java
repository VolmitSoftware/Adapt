package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.VanillaAbsorption;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Axes, third ability: Heartwood grows bark from blocked hits and hardens it into absorption. */
class HeartwoodTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "axes", SkillAxes.class);
    VanillaAbsorption.zeroCeiling(shield.bench.player);
    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void everySecondBlockedHitGrowsABarkStackAtLevelOne() {
    shield.ability(AbilitySlot.THIRD, 1, Heartwood.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    blocks(attacker, 3);
    lower();

    assertThat(hearts()).isCloseTo(2D, within(0.001D));
  }

  @Test
  void theTopLevelGrowsAStackOnEveryHitUpToEight() {
    shield.ability(AbilitySlot.THIRD, 3, Heartwood.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    blocks(attacker, 12);
    lower();

    assertThat(hearts()).isCloseTo(16D, within(0.001D));
  }

  @Test
  void levelOneStopsAtFourStacks() {
    shield.ability(AbilitySlot.THIRD, 1, Heartwood.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    blocks(attacker, 20);
    lower();

    assertThat(hearts()).isCloseTo(8D, within(0.001D));
  }

  @Test
  void nothingIsPaidUntilTheShieldComesDown() {
    shield.ability(AbilitySlot.THIRD, 3, Heartwood.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    blocks(attacker, 4);

    assertThat(hearts()).isZero();
    lower();
    assertThat(hearts()).isCloseTo(8D, within(0.001D));
  }

  @Test
  void theHeartsAreSpentOnceAndFadeAfterTenSeconds() {
    shield.ability(AbilitySlot.THIRD, 3, Heartwood.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    blocks(attacker, 3);
    lower();
    assertThat(hearts()).isCloseTo(6D, within(0.001D));

    lower();
    assertThat(hearts()).isCloseTo(6D, within(0.001D));
    shield.bench.advance(201);

    assertThat(shield.bench.player.absorption()).isZero();
  }

  @Test
  void unspentBarkFadesAfterTheLastBlock() throws InterruptedException {
    Heartwood heartwood = shield.ability(AbilitySlot.THIRD, 3, Heartwood.class);
    heartwood.getConfig().fadeMillis = 10L;
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    blocks(attacker, 4);
    Thread.sleep(40L);

    lower();

    assertThat(hearts()).isZero();
  }

  @Test
  void farmedAttackersGrowNoBark() {
    shield.ability(AbilitySlot.THIRD, 3, Heartwood.class);
    FakeLiving farmed = shield.zombie(0.5D, 2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    blocks(farmed, 6);
    lower();

    assertThat(hearts()).isZero();
  }

  @Test
  void withoutAnAxeOrABlockNothingGrows() {
    shield.ability(AbilitySlot.THIRD, 3, Heartwood.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.bench.player.holding(FakeItem.empty());
    blocks(attacker, 4);
    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
    shield.bench.player.setBlocking(false);
    for (int hit = 0; hit < 4; hit++) {
      shield.struck(attacker, 3D);
    }

    lower();

    assertThat(hearts()).isZero();
  }

  @Test
  void noStanceIsNeeded() {
    shield.ability(AbilitySlot.THIRD, 1, Heartwood.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.bench.player.setSneaking(false);

    blocks(attacker, 2);
    lower();

    assertThat(hearts()).isCloseTo(2D, within(0.001D));
  }

  private void blocks(FakeLiving attacker, int hits) {
    for (int hit = 0; hit < hits; hit++) {
      shield.blocked(attacker, 3D);
    }
  }

  private void lower() {
    shield.bench.player.setBlocking(false);
    shield.bench.adapt.post(new PlayerStopUsingItemEvent(shield.bench.player, shield.bench.player.inventory().offHand(), 20));
  }

  private double hearts() {
    return VanillaAbsorption.kept(shield.bench.player);
  }
}
