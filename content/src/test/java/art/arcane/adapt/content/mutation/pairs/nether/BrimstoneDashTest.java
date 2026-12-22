package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.value.BlockPos;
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

class BrimstoneDashTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aDashEndingInAMobBurstsOnItOnce() {
    learn(1);
    FakeLiving zombie = nether.zombie(0.5D, 2D);
    FakeLiving far = nether.zombie(0.5D, 4.5D);

    dash();

    assertThat(zombie.damageTaken()).isCloseTo(5D, within(1.0E-9D));
    assertThat(far.damageTaken()).isGreaterThan(0D).isLessThan(5D);
    assertThat(NetherBurn.state(zombie)).isNotNull();
    assertThat(FallGuard.launched(nether.bench.player)).isTrue();
  }

  @Test
  void theTopLevelBurstsHarder() {
    learn(3);
    FakeLiving zombie = nether.zombie(0.5D, 2D);

    dash();

    assertThat(zombie.damageTaken()).isCloseTo(9D, within(1.0E-9D));
  }

  @Test
  void aSecondDashInsideTheCooldownDoesNotBurst() {
    learn(1);
    FakeLiving zombie = nether.zombie(0.5D, 2D);
    dash();
    land();

    dash();

    assertThat(zombie.damageTaken()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aDashWithNothingCloseDoesNotBurst() {
    BrimstoneDash ability = learn(1);
    FakeLiving zombie = nether.zombie(0.5D, 8D);

    dash();
    nether.bench.advance(10);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(nether.bench.ready(ability)).isTrue();
  }

  @Test
  void theBurstBreaksNoBlocks() {
    learn(1);
    BlockPos wall = new BlockPos(1, SignatureBench.Y, 2);
    nether.bench.world.set(wall, FakeBlockState.of("stone"));
    nether.bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 2), FakeBlockState.of("netherrack"));
    FakeLiving zombie = nether.zombie(0.5D, 2D);

    dash();

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(nether.bench.world.blockAt(wall).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(nether.bench.world.blockAt(new BlockPos(0, SignatureBench.Y - 1, 2)).type())
        .isEqualTo(Id.minecraft("netherrack"));
  }

  @Test
  void aPlayerTakesHalfAndNoSear() {
    learn(1);
    FakePlayer other = nether.bench.platform.player("Other", 0.5D, SignatureBench.Y, 2D);

    dash();

    assertThat(other.damageTaken()).isLessThanOrEqualTo(2.5D);
    assertThat(NetherBurn.state(other)).isNull();
    assertThat(other.velocity()).isEqualTo(Vec3.ZERO);
  }

  /** Learns the ability at {@code level}; the mutation resets the line, so Skyrunner is granted after it. */
  private BrimstoneDash learn(int level) {
    BrimstoneDash ability = nether.learn(AbilitySlot.SECOND, level, BrimstoneDash.class);
    nether.bench.upgrade("agility", Skyrunner.class, 1);
    return ability;
  }

  /** A Skyrunner air dash from a fresh airtime, and the few ticks the path is watched. */
  private void dash() {
    nether.bench.player.setOnGround(true);
    move();
    nether.bench.player.setOnGround(false);
    move();
    nether.bench.adapt.post(new PlayerInteractEvent(nether.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    nether.bench.advance(3);
  }

  private void land() {
    nether.bench.player.setVelocity(Vec3.ZERO);
    nether.bench.player.setOnGround(true);
    move();
  }

  private void move() {
    Loc at = nether.bench.player.location();
    nether.bench.adapt.post(new PlayerMoveEvent(nether.bench.player, at, at));
  }
}
