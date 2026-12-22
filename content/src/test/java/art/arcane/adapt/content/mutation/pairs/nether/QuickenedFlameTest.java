package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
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

class QuickenedFlameTest {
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

  private QuickenedFlame learn(int level, double bottleSeconds) {
    QuickenedFlame flame = nether.learn(AbilitySlot.SECOND, level, QuickenedFlame.class);
    nether.bench.upgrade("chronos", TimeLord.class, 1);
    if (bottleSeconds > 0D) {
      nether.bench.player.inventory().setItem(9, ChronoTimeBottle.withStoredSeconds(bottleSeconds));
    }
    return flame;
  }

  private double bottle() {
    return ChronoTimeBottle.getStoredSeconds(nether.bench.player.inventory().item(9));
  }

  private void strike(FakeLiving target) {
    nether.bench.kit.hit(nether.bench.player, target, 1D, false);
  }

  @Test
  void aHitOnABurningMobLandsTheRestOfTheBurnTwiceOverAndEndsTheFire() {
    learn(1, 60D);
    FakeLiving zombie = nether.zombie(2.5D, 0.5D);
    zombie.setFireTicks(100);

    strike(zombie);

    assertThat(zombie.damageTaken()).isCloseTo(10D, within(1.0E-9D));
    assertThat(zombie.fireTicks()).isZero();
    assertThat(bottle()).isCloseTo(55D, within(1.0E-6D));
  }

  @Test
  void searCountsAtItsOwnDamageAndEndsToo() {
    QuickenedFlame flame = learn(1, 60D);
    FakeLiving zombie = nether.zombie(2.5D, 0.5D);
    NetherBurn.sear(flame, zombie, 2D, 60, nether.bench.player);

    strike(zombie);

    assertThat(zombie.damageTaken()).isCloseTo(12D, within(1.0E-9D));
    assertThat(NetherBurn.state(zombie)).isNull();
  }

  @Test
  void aLongBurnIsCappedPerLevel() {
    learn(1, 600D);
    FakeLiving first = nether.zombie(2.5D, 0.5D);
    first.setFireTicks(600);
    strike(first);
    assertThat(first.damageTaken()).isCloseTo(16D, within(1.0E-9D));
  }

  @Test
  void theTopLevelMultipliesMoreAndCapsHigher() {
    learn(3, 600D);
    FakeLiving short1 = nether.zombie(2.5D, 0.5D);
    short1.setFireTicks(100);
    strike(short1);
    FakeLiving long1 = nether.zombie(3.5D, 0.5D);
    long1.setFireTicks(600);
    strike(long1);

    assertThat(short1.damageTaken()).isCloseTo(15D, within(1.0E-9D));
    assertThat(long1.damageTaken()).isCloseTo(24D, within(1.0E-9D));
  }

  @Test
  void withoutBottleTimeThereIsNoBurst() {
    learn(1, 3D);
    FakeLiving zombie = nether.zombie(2.5D, 0.5D);
    zombie.setFireTicks(100);

    strike(zombie);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(zombie.fireTicks()).isEqualTo(100);
    assertThat(bottle()).isCloseTo(3D, within(1.0E-6D));
  }

  @Test
  void aCreatureThatIsNotBurningIsLeftAlone() {
    learn(1, 60D);
    FakeLiving zombie = nether.zombie(2.5D, 0.5D);

    strike(zombie);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(bottle()).isCloseTo(60D, within(1.0E-6D));
  }

  @Test
  void aTargetBurstsOnceUntilItsGapPasses() throws InterruptedException {
    QuickenedFlame flame = learn(1, 60D);
    FakeLiving zombie = nether.zombie(2.5D, 0.5D);
    zombie.setFireTicks(100);
    strike(zombie);
    zombie.setFireTicks(100);

    strike(zombie);

    assertThat(zombie.damageTaken()).isCloseTo(10D, within(1.0E-9D));
    flame.getConfig().perTargetGapMillis = 20L;
    FakeLiving other = nether.zombie(3.5D, 0.5D);
    other.setFireTicks(100);
    strike(other);
    assertThat(other.damageTaken()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aPlayerTakesAtMostEight() {
    learn(3, 600D);
    FakePlayer foe = nether.bench.world.add(new FakePlayer("Foe", new Loc(nether.bench.world, 2.5D,
        SignatureBench.Y, 0.5D)));
    foe.setFireTicks(600);

    nether.bench.kit.hit(nether.bench.player, foe, 1D, false);

    assertThat(foe.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aNearlySpentBurnIsNotWorthTheBottle() {
    learn(1, 60D);
    FakeLiving zombie = nether.zombie(2.5D, 0.5D);
    zombie.setFireTicks(10);

    strike(zombie);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(bottle()).isCloseTo(60D, within(1.0E-6D));
  }
}
