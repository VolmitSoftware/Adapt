package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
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

/** Kinetics leading Excavation, first ability: Fault Line runs a fault ahead of a landed smash and throws up what stands on it. */
class FaultLineTest {
  private static final int Y = SignatureBench.Y;
  private static final Id DIRT = Id.minecraft("dirt");
  /** A mace smash from 4 blocks on an unarmoured creature: 6 plus 4 for each of 3 blocks plus 2 for the fourth. */
  private static final double SMASH_FROM_FOUR = 20D;
  /** The same from the 10 blocks a fault counts at most. */
  private static final double SMASH_FROM_TEN = 30D;

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving target;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "excavation", SkillExcavation.class);
    k.holdMace();
    target = k.zombie(0.5D, 1.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSmashSendsAFaultThatHurtsAndLiftsAFoeAheadAndSpendsTwoEarth() {
    k.learn(AbilitySlot.FIRST, 1, FaultLine.class);
    ground("dirt");
    earth(10);
    FakeLiving foe = k.zombie(0.5D, 4.5D);

    k.smash(target, 4F);
    k.bench.advance(10);

    assertThat(foe.damageTaken()).isCloseTo(SMASH_FROM_FOUR * 0.5D, within(1.0E-6D));
    assertThat(foe.velocity().y()).isGreaterThan(0D);
    assertThat(earthLeft()).isEqualTo(8);
  }

  @Test
  void aHigherLevelRunsFartherAndHitsHarder() {
    k.learn(AbilitySlot.FIRST, 3, FaultLine.class);
    ground("dirt");
    earth(10);
    FakeLiving far = k.zombie(0.5D, 10.5D);

    k.smash(target, 4F);
    k.bench.advance(10);

    assertThat(far.damageTaken()).isCloseTo(SMASH_FROM_FOUR * 0.8D, within(1.0E-6D));
    assertThat(earthLeft()).isEqualTo(6);
  }

  @Test
  void levelOneDoesNotReachTenBlocks() {
    k.learn(AbilitySlot.FIRST, 1, FaultLine.class);
    ground("dirt");
    earth(10);
    FakeLiving far = k.zombie(0.5D, 10.5D);

    k.smash(target, 4F);
    k.bench.advance(10);

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void withoutEarthNoFaultRuns() {
    k.learn(AbilitySlot.FIRST, 1, FaultLine.class);
    ground("dirt");
    FakeLiving foe = k.zombie(0.5D, 4.5D);

    k.smash(target, 4F);
    k.bench.advance(10);

    assertThat(foe.damageTaken()).isZero();
  }

  @Test
  void aFortyBlockSmashSharesAsATenBlockOne() {
    k.learn(AbilitySlot.FIRST, 1, FaultLine.class);
    ground("dirt");
    earth(10);
    FakeLiving foe = k.zombie(0.5D, 4.5D);

    k.smash(target, 40F);
    k.bench.advance(10);

    assertThat(foe.damageTaken()).isCloseTo(SMASH_FROM_TEN * 0.5D, within(1.0E-6D));
  }

  @Test
  void aPlayerOnTheFaultTakesAtMostEight() {
    k.learn(AbilitySlot.FIRST, 3, FaultLine.class);
    ground("dirt");
    earth(10);
    FakePlayer other = k.bench.platform.player("Other", 0.5D, Y, 4.5D);

    k.smash(target, 10F);
    k.bench.advance(10);

    assertThat(other.damageTaken()).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void softGroundThrowsHigherThanStone() {
    k.learn(AbilitySlot.FIRST, 1, FaultLine.class);
    earth(20);
    ground("stone");
    FakeLiving onStone = k.zombie(0.5D, 4.5D);
    k.smash(target, 4F);
    k.bench.advance(10);
    double stoneLift = onStone.velocity().y();
    onStone.remove();

    ground("dirt");
    FakeLiving onDirt = k.zombie(0.5D, 4.5D);
    k.smash(target, 4F);
    k.bench.advance(10);

    assertThat(stoneLift).isGreaterThan(0D);
    assertThat(onDirt.velocity().y()).isGreaterThan(stoneLift * 1.3D);
  }

  @Test
  void noBlockChanges() {
    k.learn(AbilitySlot.FIRST, 3, FaultLine.class);
    ground("dirt");
    earth(10);
    k.zombie(0.5D, 4.5D);

    k.smash(target, 10F);
    k.bench.advance(10);

    for (int z = -1; z <= 14; z++) {
      assertThat(k.bench.world.blockAt(0, Y - 1, z).type()).isEqualTo(DIRT);
      assertThat(k.bench.world.blockAt(0, Y, z).isAir()).isTrue();
    }
  }

  @Test
  void aPlacedBlockOnTheWayStopsTheFault() {
    k.learn(AbilitySlot.FIRST, 1, FaultLine.class);
    ground("dirt");
    earth(10);
    FakeLiving foe = k.zombie(0.5D, 4.5D);
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(k.bench.world.blockAt(0, Y - 1, 2), k.bench.player);
      k.smash(target, 4F);
      k.bench.advance(10);
    } finally {
      marks.uninstall();
    }

    assertThat(foe.damageTaken()).isZero();
  }

  private void ground(String type) {
    for (int x = -3; x <= 3; x++) {
      for (int z = -2; z <= 15; z++) {
        k.bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of(type));
      }
    }
  }

  private void earth(int count) {
    k.bench.player.inventory().setItem(20, new FakeItem(DIRT, count));
  }

  private int earthLeft() {
    return k.bench.player.inventory().item(20) == null || k.bench.player.inventory().item(20).isEmpty()
        ? 0 : k.bench.player.inventory().item(20).amount();
  }
}
