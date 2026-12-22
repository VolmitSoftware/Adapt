package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosDebt;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BorrowedHeatTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  private void learn(int level) {
    nether.learn(AbilitySlot.THIRD, level, BorrowedHeat.class);
    nether.bench.upgrade("chronos", SecondChance.class, 1);
  }

  @Test
  void aPulseWithABurningMobInRangeHitsTheMobAndSparesThePlayer() {
    learn(1);
    FakeLiving zombie = nether.zombie(5.5D, 0.5D);
    zombie.setFireTicks(100);

    boolean spared = ChronosDebt.redirected(nether.bench.player, 4D);

    assertThat(spared).isTrue();
    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aPulseWithNoBurningMobLandsOnThePlayer() {
    learn(1);
    FakeLiving cold = nether.zombie(5.5D, 0.5D);

    boolean spared = ChronosDebt.redirected(nether.bench.player, 4D);

    assertThat(spared).isFalse();
    assertThat(cold.damageTaken()).isZero();
  }

  @Test
  void aBurningMobOutOfRangeIsNotUsed() {
    learn(1);
    FakeLiving far = nether.zombie(30.5D, 0.5D);
    far.setFireTicks(100);

    assertThat(ChronosDebt.redirected(nether.bench.player, 4D)).isFalse();
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void aBurningPlayerIsNeverTheTarget() {
    learn(3);
    FakePlayer foe = nether.bench.world.add(new FakePlayer("Foe", new Loc(nether.bench.world, 3.5D,
        SignatureBench.Y, 0.5D)));
    foe.setFireTicks(100);

    assertThat(ChronosDebt.redirected(nether.bench.player, 4D)).isFalse();
    assertThat(foe.damageTaken()).isZero();
  }

  @Test
  void theTopLevelMobTakesOneAndAHalfTimesThePulse() {
    learn(3);
    FakeLiving zombie = nether.zombie(9.5D, 0.5D);
    zombie.setFireTicks(100);

    assertThat(ChronosDebt.redirected(nether.bench.player, 4D)).isTrue();
    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void theNearestBurningMobPays() {
    learn(1);
    FakeLiving near = nether.zombie(3.5D, 0.5D);
    FakeLiving farther = nether.zombie(6.5D, 0.5D);
    near.setFireTicks(100);
    farther.setFireTicks(100);

    ChronosDebt.redirected(nether.bench.player, 2D);

    assertThat(near.damageTaken()).isCloseTo(2D, within(1.0E-9D));
    assertThat(farther.damageTaken()).isZero();
  }

  @Test
  void withoutTheAbilityThePulseIsPaidAsUsual() {
    nether.mutateOnly();
    nether.bench.upgrade("chronos", SecondChance.class, 1);
    FakeLiving zombie = nether.zombie(5.5D, 0.5D);
    zombie.setFireTicks(100);

    assertThat(ChronosDebt.redirected(nether.bench.player, 4D)).isFalse();
  }
}
