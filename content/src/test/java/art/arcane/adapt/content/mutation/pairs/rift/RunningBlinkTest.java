package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Agility, first ability: Running Blink lands a sprinting blink at Slipstream's top speed. */
class RunningBlinkTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Slipstream stream;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAgility.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSprintingBlinkLandsAtSlipstreamsTopSpeed() {
    learn(1);
    assertThat(bench.handler("rift", "agility", AbilitySlot.FIRST, RunningBlink.class)).isNotNull();
    bench.player.setSprinting(true);
    run(0.4D);
    assertThat(stream.atFullSpeed(bench.player)).as("before").isFalse();

    blink(TeleportCause.PLUGIN);
    bench.advance(1);
    run(0.4D);

    assertThat(stream.atFullSpeed(bench.player)).isTrue();
    assertThat(bench.player.isSprinting()).isTrue();
  }

  @Test
  void aBlinkBetweenMovesInTheSameMillisecondAppliesTheStoredSpeedImmediately() {
    learn(1);
    bench.player.setSprinting(true);
    long now = clock.millis();
    stream.runRamp.update(bench.player, stream.ramp(1), now);
    assertThat(stream.atFullSpeed(bench.player)).isFalse();

    blink(TeleportCause.PLUGIN);
    stream.runRamp.update(bench.player, stream.ramp(1), now);

    assertThat(stream.atFullSpeed(bench.player)).isTrue();
  }

  @Test
  void aStandingBlinkLeavesSlipstreamAlone() {
    learn(3);

    blink(TeleportCause.PLUGIN);
    bench.advance(1);
    bench.player.setSprinting(true);
    run(0.4D);

    assertThat(stream.atFullSpeed(bench.player)).isFalse();
  }

  @Test
  void aBlinkJustAfterTheSprintEndedStillCountsButALateOneDoesNot() {
    learn(1);
    bench.player.setSprinting(true);
    run(0.4D);
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, false));
    clock.advance(400L);
    blink(TeleportCause.PLUGIN);
    assertThat(fillMillis()).as("within the grace").isPositive();

    clearFill();
    clock.advance(200L);
    blink(TeleportCause.PLUGIN);
    assertThat(fillMillis()).as("past the grace").isZero();
  }

  @Test
  void aPearlLandingAndAnAnchorTripCountToo() {
    learn(1);
    bench.player.setSprinting(true);
    run(0.4D);

    blink(TeleportCause.ENDER_PEARL);
    assertThat(fillMillis()).as("pearl").isPositive();

    clearFill();
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 20.5D);
    RiftTeleports.travelling(bench.player, to);
    bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
    assertThat(fillMillis()).as("anchor trip").isPositive();
  }

  @Test
  void theFullSpeedHoldGrowsWithTheLevel() {
    long[] held = new long[3];
    for (int level = 1; level <= 3; level++) {
      learn(level);
      bench.player.setSprinting(true);
      run(0.4D);
      clearFill();
      blink(TeleportCause.PLUGIN);
      held[level - 1] = fillMillis();
    }

    assertThat(held[0]).isCloseTo(6_000L, within(100L));
    assertThat(held[1]).isCloseTo(8_000L, within(100L));
    assertThat(held[2]).isCloseTo(10_000L, within(100L));
  }

  @Test
  void aBlinkDoesNotResetTheRunButAGlideAfterLandingStillDoes() {
    learn(1);
    bench.player.setSprinting(true);
    ramp();
    double built = stream.bonus(bench.player);

    blink(TeleportCause.PLUGIN);
    run(0.4D);
    assertThat(built).isPositive();
    assertThat(stream.bonus(bench.player)).isGreaterThanOrEqualTo(built);

    bench.player.setGliding(true);
    run(0.4D);
    assertThat(stream.bonus(bench.player)).isZero();
  }

  @Test
  void aBlinkKeepsTheRunSpeedAlongItsHeading() {
    learn(1);
    bench.player.setSprinting(true);
    run(0.4D);

    blink(TeleportCause.PLUGIN);
    bench.advance(1);

    assertThat(bench.player.velocity().z()).isCloseTo(0.3D, within(1.0E-9D));
  }

  @Test
  void theTopLevelKeepsTheWholeRunSpeed() {
    learn(3);
    bench.player.setSprinting(true);
    run(0.4D);

    blink(TeleportCause.PLUGIN);
    bench.advance(1);

    assertThat(bench.player.velocity().z()).isCloseTo(0.4D, within(1.0E-9D));
  }

  @Test
  void aPlayerWhoHasNotLearnedItKeepsNoSpeedAndGainsNoHold() {
    bench.kit.mutate("rift", "agility");
    stream = bench.upgrade("agility", Slipstream.class, 1);
    bench.player.setSprinting(true);
    run(0.4D);

    blink(TeleportCause.PLUGIN);
    bench.advance(1);

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(fillMillis()).isZero();
  }

  /** Mutates once, learns the ability at {@code level} and gives the player Slipstream. */
  private void learn(int level) {
    if (stream == null) {
      bench.ability("rift", "agility", AbilitySlot.FIRST, level);
    } else {
      bench.kit.learn("rift", "agility", AbilitySlot.FIRST, level);
    }
    stream = bench.upgrade("agility", Slipstream.class, 1);
  }

  /** Runs Slipstream's ramp up to its ceiling, as a long sprint would. */
  private void ramp() {
    long now = 1_000L;
    for (int update = 0; update < 600; update++) {
      stream.runRamp.update(bench.player, stream.ramp(stream.getActiveLevel(bench.player)), now += 1_000L);
    }
  }

  private void run(double step) {
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from.add(0D, 0D, -step), from));
  }

  private PlayerTeleportEvent blink(TeleportCause cause) {
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    if (cause == TeleportCause.PLUGIN) {
      RiftTeleports.phasing(bench.player, to);
    }
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, cause));
  }

  @SuppressWarnings("unchecked")
  private Map<UUID, Long> fills() {
    try {
      Field field = Slipstream.class.getDeclaredField("filledUntil");
      field.setAccessible(true);
      return (Map<UUID, Long>) field.get(stream);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  /** How long Slipstream still holds the player at full speed; 0 when no hold is set. */
  private long fillMillis() {
    Long until = fills().get(bench.player.uuid());
    return until == null ? 0L : Math.max(0L, until - System.currentTimeMillis());
  }

  private void clearFill() {
    fills().remove(bench.player.uuid());
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
