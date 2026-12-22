package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerChatEvent;
import art.arcane.adapt.platform.event.player.PlayerCommandEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ActivityClockTest {
  private static final long WINDOW = 10_000L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private final ActivityClock.Watch watch = new ActivityClock.Watch();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillGolemancy.class, SkillHerbalism.class));
    ActivityClock.clear();
  }

  @AfterEach
  void stop() {
    ActivityClock.clear();
    bench.close();
  }

  @Test
  void walkingAloneIsIdle() {
    for (int step = 0; step < 20; step++) {
      move(step * 0.2D, 0F, 0F);
    }

    assertThat(ActivityClock.active(bench.player, WINDOW)).isFalse();
    assertThat(ActivityClock.lastAction(bench.player.uuid())).isZero();
  }

  @Test
  void aSwingIsActivity() {
    watch.on(new PlayerAnimationEvent(bench.player, PlayerAnimationEvent.Animation.ARM_SWING));

    assertThat(ActivityClock.active(bench.player, WINDOW)).isTrue();
    assertThat(ActivityClock.lastAction(bench.player.uuid())).isPositive();
  }

  @Test
  void chatIsActivity() {
    watch.on(new PlayerChatEvent(bench.player, "hello", false));

    assertThat(ActivityClock.active(bench.player, WINDOW)).isTrue();
  }

  @Test
  void aCommandIsActivity() {
    watch.on(new PlayerCommandEvent(bench.player, "spawn"));

    assertThat(ActivityClock.active(bench.player, WINDOW)).isTrue();
  }

  @Test
  void lookingAroundIsActivityButASmallTwitchIsNot() {
    move(0D, 0F, 0F);
    move(0D, 3F, 2F);
    assertThat(ActivityClock.active(bench.player, WINDOW)).isFalse();

    move(0D, 40F, 0F);

    assertThat(ActivityClock.active(bench.player, WINDOW)).isTrue();
  }

  @Test
  void ridingAMinecartIsIdle() {
    TargetRulesTest.Mob cart = TargetRulesTest.Mob.at(bench.platform, "minecart", 1D);
    cart.addPassenger(bench.player);
    move(0D, 0F, 0F);

    for (int step = 1; step < 20; step++) {
      move(step * 0.4D, step * 18F, 0F);
    }

    assertThat(ActivityClock.active(bench.player, WINDOW)).isFalse();
  }

  @Test
  void quittingForgetsThePlayer() {
    watch.on(new PlayerAnimationEvent(bench.player, PlayerAnimationEvent.Animation.ARM_SWING));

    new PairStateCleanup(ActivityClock::forget, ActivityClock::clear).on(new PlayerQuitEvent(bench.player));

    assertThat(ActivityClock.active(bench.player, WINDOW)).isFalse();
  }

  @Test
  void groundedNeedsFeetOnTheGroundAndNoRideOrFlight() {
    bench.player.setOnGround(true);
    assertThat(RecentStep.grounded(bench.player)).isTrue();

    bench.player.setFlying(true);
    assertThat(RecentStep.grounded(bench.player)).isFalse();
    bench.player.setFlying(false);

    TargetRulesTest.Mob horse = TargetRulesTest.Mob.at(bench.platform, "horse", 1D);
    horse.addPassenger(bench.player);
    assertThat(RecentStep.grounded(bench.player)).isFalse();
    horse.eject();

    bench.player.setOnGround(false);
    assertThat(RecentStep.grounded(bench.player)).isFalse();
  }

  private void move(double x, float yaw, float pitch) {
    Loc from = bench.player.location();
    Loc to = new Loc(bench.world, 0.5D + x, SignatureBench.Y, 0.5D, yaw, pitch);
    watch.on(new PlayerMoveEvent(bench.player, from, to));
    bench.player.moveTo(to);
  }
}
