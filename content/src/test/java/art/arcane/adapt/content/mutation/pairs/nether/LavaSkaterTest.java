package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class LavaSkaterTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillKinetics.class, "kinetics");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void sprintingAcrossLavaSkates() {
    nether.learn(AbilitySlot.FIRST, 1, LavaSkater.class);
    nether.lavaUnderfoot();
    nether.bench.player.setSprinting(true);

    nether.step(nether.bench.player);

    assertThat(nether.bench.player.velocity().z()).isCloseTo(0.28D * 0.7D, within(1.0E-9D));
  }

  @Test
  void jumpingOffLavaBounces() {
    nether.learn(AbilitySlot.FIRST, 3, LavaSkater.class);
    nether.lavaUnderfoot();

    jumpKey(true);

    assertThat(lift()).isCloseTo(LavaSkater.bounce(4D), within(1.0E-9D));
  }

  @Test
  void holdingTheJumpKeyBouncesOnce() {
    nether.learn(AbilitySlot.FIRST, 3, LavaSkater.class);
    nether.lavaUnderfoot();
    jumpKey(true);
    nether.bench.player.setVelocity(Vec3.ZERO);

    PairCooldowns.set(nether.bench.handler("nether", "kinetics", AbilitySlot.FIRST, LavaSkater.class), 0L);
    jumpKey(true);

    assertThat(lift()).isZero();
  }

  @Test
  void aSkaterCanJumpWhileTheSkateIsRunning() {
    nether.learn(AbilitySlot.FIRST, 3, LavaSkater.class);
    nether.lavaUnderfoot();
    nether.bench.player.setSprinting(true);
    nether.step(nether.bench.player);

    jumpKey(true);

    assertThat(lift()).isCloseTo(LavaSkater.bounce(4D), within(1.0E-9D));
    assertThat(nether.bench.player.velocity().z()).isCloseTo(0.28D, within(1.0E-9D));
  }

  @Test
  void landingAfterABounceDoesNotBounceAgain() {
    nether.learn(AbilitySlot.FIRST, 3, LavaSkater.class);
    nether.lavaUnderfoot();
    nether.bench.player.setSprinting(true);
    jumpKey(true);
    nether.bench.advance(20);

    Loc at = nether.bench.player.location();
    nether.bench.adapt.post(new PlayerMoveEvent(nether.bench.player, at.add(0D, 0.4D, 0D), at));

    assertThat(lift()).as("Lava Walker's own step keeps a skater up").isLessThanOrEqualTo(0.16D);
  }

  @Test
  void jumpingOnStoneOrUnderLavaDoesNotBounce() {
    nether.learn(AbilitySlot.FIRST, 3, LavaSkater.class);
    jumpKey(true);
    assertThat(lift()).isZero();
    jumpKey(false);

    nether.lavaUnderfoot();
    nether.bench.world.set(0, SignatureBench.Y, 0, "lava");
    nether.bench.world.set(0, SignatureBench.Y + 1, 0, "lava");
    jumpKey(true);

    assertThat(lift()).isZero();
  }

  /** A press or release of the jump key, which reaches the server on lava too, where no jump event does. */
  private void jumpKey(boolean down) {
    nether.bench.adapt.post(new PlayerInputEvent(nether.bench.player,
        new PlayerInput(true, false, false, false, down, false, true)));
  }

  private double lift() {
    return nether.bench.player.velocity().y();
  }

  @Test
  void walkingOnStoneDoesNothing() {
    nether.learn(AbilitySlot.FIRST, 3, LavaSkater.class);
    nether.bench.player.setSprinting(true);

    nether.step(nether.bench.player);

    assertThat(nether.bench.player.velocity().z()).isZero();
  }
}
