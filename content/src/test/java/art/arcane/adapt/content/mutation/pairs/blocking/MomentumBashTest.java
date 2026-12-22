package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Kinetics, third ability: Momentum Bash turns the bearer's speed into damage and a thrown missile. */
class MomentumBashTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int Y = SignatureBench.Y;
  private static final Vec3 SEVEN_BLOCKS_PER_SECOND = new Vec3(0D, 0D, 0.35D);

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "kinetics", SkillKinetics.class);
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 10; z++) {
        shield.bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aRunningBashAddsDamageForSpeedAndThrowsTheTarget() {
    learn(1);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);
    shield.bench.player.setMovement(SEVEN_BLOCKS_PER_SECOND);

    shield.bash(zombie, 4D);
    shield.bench.advance(1);

    assertThat(zombie.damageTaken()).isCloseTo(10.5D, within(1.0E-6D));
    assertThat(zombie.velocity().z()).isGreaterThan(0.3D);
  }

  @Test
  void theSecondLevelHitsTheTwelveCap() {
    learn(2);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);
    shield.bench.player.setMovement(SEVEN_BLOCKS_PER_SECOND);

    shield.bash(zombie, 4D);
    shield.bench.advance(1);

    assertThat(zombie.damageTaken()).isCloseTo(12D, within(1.0E-6D));
  }

  @Test
  void aStandingBashAddsNothing() {
    learn(3);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);
    shield.bench.player.setMovement(Vec3.ZERO);

    shield.bash(zombie, 4D);
    shield.bench.advance(3);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theMissileStopsAtAWallAndTakesWallDamage() {
    learn(1);
    shield.bench.world.set(0, Y, 3, "stone");
    shield.bench.world.set(0, Y + 1, 3, "stone");
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);
    shield.bench.player.setMovement(SEVEN_BLOCKS_PER_SECOND);

    shield.bash(zombie, 4D);
    shield.bench.advance(4);

    assertThat(zombie.damageTaken()).isGreaterThan(10.5D + 1D);
    assertThat(zombie.velocity().z()).isZero();
  }

  @Test
  void creaturesInItsPathAreHitAndKnockedDown() {
    learn(1);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);
    FakeLiving behind = shield.zombie(0.5D, 3.2D);
    shield.bench.player.setMovement(SEVEN_BLOCKS_PER_SECOND);

    shield.bash(zombie, 4D);
    shield.bench.advance(4);

    assertThat(behind.damageTaken()).isGreaterThan(0D);
    assertThat(behind.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aPlayerTakesAtMostFourAndIsNoMissile() {
    learn(3);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 2.5D);
    FakeLiving behind = shield.zombie(0.5D, 3.2D);
    shield.bench.player.setMovement(SEVEN_BLOCKS_PER_SECOND);

    shield.bash(rival, 4D);
    shield.bench.advance(4);

    assertThat(rival.damageTaken()).isCloseTo(4D, within(1.0E-6D));
    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void aBossTakesTheDamageButIsNotThrown() {
    learn(1);
    FakeLiving boss = shield.zombie(0.5D, 2.5D);
    boss.trait(EntityTrait.BOSS);
    FakeLiving behind = shield.zombie(0.5D, 3.2D);
    shield.bench.player.setMovement(SEVEN_BLOCKS_PER_SECOND);

    shield.bash(boss, 4D);
    shield.bench.advance(3);

    assertThat(boss.damageTaken()).isCloseTo(10.5D, within(1.0E-6D));
    assertThat(boss.velocity().y()).isNotCloseTo(0.25D, within(1.0E-6D));
    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void riptideSpeedDoesNotCount() {
    learn(3);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);
    shield.bench.player.setMovement(SEVEN_BLOCKS_PER_SECOND);
    shield.bench.player.setPose(Pose.SPIN_ATTACK, true);

    shield.bash(zombie, 4D);
    shield.bench.advance(3);

    assertThat(zombie.damageTaken()).isZero();
  }

  private MomentumBash learn(int level) {
    return shield.ability(AbilitySlot.THIRD, level, MomentumBash.class);
  }
}
