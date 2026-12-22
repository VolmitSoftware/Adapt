package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Blocking, first ability: Cornered Quarry stops front hits from the creature Apex Predator ramps. */
class CorneredQuarryTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "blocking", SkillBlocking.class);
    hunter.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.FIRST, level);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void someFrontHitsFromTheRampedCreatureAreStoppedWearTheShieldAndAddAStack() {
    learn(1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    ramp(zombie, 5);

    int stopped = stoppedOf(120, zombie);
    hunter.bench.advance(2);

    assertThat(stopped).isBetween(1, 119);
    assertThat(hunter.bench.player.inventory().offHand().damage()).isGreaterThan(0);
    assertThat(stacks(zombie)).isGreaterThan(5);
  }

  @Test
  void theChanceGrowsWithStacksAndLevelAndStopsAtItsCap() {
    learn(1);
    CorneredQuarry quarry = hunter.bench.handler("hunter", "blocking", AbilitySlot.FIRST, CorneredQuarry.class);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    assertThat(quarry.chance(1, 5, zombie)).isEqualTo(0.3D);
    assertThat(quarry.chance(3, 5, zombie)).isEqualTo(0.5D);
    assertThat(quarry.chance(1, 40, zombie)).isEqualTo(0.6D);
    assertThat(quarry.chance(3, 40, zombie)).isEqualTo(0.8D);
    assertThat(quarry.chance(3, 40, hunter.bench.player)).isEqualTo(0.3D);
    assertThat(quarry.chance(1, 5, hunter.bench.player)).isEqualTo(0.15D);
  }

  @Test
  void aCreatureThatIsNotTheRampTargetIsNeverStopped() {
    learn(3);
    ramp(hunter.zombie(-0.5D, 2.5D), 20);

    assertThat(stoppedOf(40, hunter.zombie(0.5D, 2.5D))).isZero();
  }

  @Test
  void hitsFromBehindOrTheSideAreNeverStopped() {
    learn(3);
    HunterMob behind = hunter.zombie(0.5D, -2.5D);
    HunterMob beside = hunter.zombie(3.5D, 1.0D);
    ramp(behind, 20);
    ramp(beside, 20);

    assertThat(stoppedOf(40, behind)).isZero();
    assertThat(stoppedOf(40, beside)).isZero();
  }

  @Test
  void aRaisedShieldOrNoShieldLeavesTheHitToVanilla() {
    learn(3);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    ramp(zombie, 20);

    hunter.bench.player.setBlocking(true);
    assertThat(stoppedOf(40, zombie)).isZero();

    hunter.bench.player.setBlocking(false);
    hunter.bench.player.inventory().setOffHand(FakeItem.of("stick"));
    assertThat(stoppedOf(40, zombie)).isZero();
  }

  private void ramp(HunterMob zombie, int stacks) {
    apex.ramps.set(hunter.bench.player.uuid(), zombie.uuid(), stacks, System.currentTimeMillis());
  }

  private int stacks(HunterMob zombie) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), zombie.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  private int stoppedOf(int hits, HunterMob attacker) {
    int stopped = 0;
    for (int hit = 0; hit < hits; hit++) {
      stopped += hunter.struckBy(attacker, 2D).isCancelled() ? 1 : 0;
    }
    return stopped;
  }
}
