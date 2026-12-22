package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Kinetics, first ability: Momentum Throw turns the thrower's speed into throw damage and smash force. */
class MomentumThrowTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private Worldsplitter splitter;
  private double nextZ = 12.5D;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theBonusScalesWithSpeed() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.FIRST, 1);
    double standing = throwInto(0D);
    double running = throwInto(0.2D);
    double sprinting = throwInto(0.4D);

    assertThat(standing).isPositive();
    assertThat(running).isCloseTo(standing * 1.3D, within(1.0E-6D));
    assertThat(sprinting).isCloseTo(standing * 1.6D, within(1.0E-6D));
  }

  @Test
  void aSlowWalkBelowTheThresholdCarriesNothing() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.FIRST, 3);
    double standing = throwInto(0D);

    assertThat(throwInto(0.1D)).isEqualTo(standing);
  }

  @Test
  void theCapIsRespectedAndRisesWithLevel() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.FIRST, 1);
    double standing = throwInto(0D);
    assertThat(throwInto(2D)).isCloseTo(standing * 2D, within(1.0E-6D));

    axes.bench.kit.learn("axes", "kinetics", AbilitySlot.FIRST, 3);
    assertThat(throwInto(2D)).isCloseTo(standing * 2.5D, within(1.0E-6D));
  }

  @Test
  void noBonusWhileRiding() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.FIRST, 3);
    double standing = throwInto(0D);
    FakeLiving horse = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 0.5D);
    horse.addPassenger(axes.bench.player);

    assertThat(throwInto(0.5D)).isEqualTo(standing);
  }

  @Test
  void withoutTheAbilityAFastThrowGainsNothing() {
    axes.bench.kit.mutate("axes", "kinetics");
    double standing = throwInto(0D);

    assertThat(throwInto(0.5D)).isEqualTo(standing);
  }

  @Test
  void theImpactForceIsMultiplied() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.FIRST, 1);
    double plain = smashPush(0D);
    double charged = smashPush(0.4D);

    assertThat(plain).isPositive();
    assertThat(charged).isGreaterThan(plain * 1.2D);
  }

  /** Throws the held axe after one move of {@code step} blocks and lands it on a fresh zombie; the damage it took. */
  private double throwInto(double step) {
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, nextZ);
    nextZ += 20D;
    ProjectileRef ball = launch(step);
    axes.land(ball, zombie);
    axes.bench.advance(2);
    zombie.remove();
    return zombie.damageTaken();
  }

  /** Lands a throw made after a move of {@code step} on the ground beside a zombie; how hard the smash pushed it. */
  private double smashPush(double step) {
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 1.5D, 61D, 2.5D);
    ProjectileRef ball = launch(step);
    ball.teleport(new Loc(axes.bench.world, 0.5D, 61D, 2.5D), null);
    axes.land(ball, axes.bench.world.blockAt(0, 60, 2));
    axes.bench.advance(6);
    double push = Math.hypot(zombie.velocity().x(), zombie.velocity().z());
    zombie.remove();
    return push;
  }

  private ProjectileRef launch(double step) {
    if (splitter == null || splitter.getLevel(axes.bench.player) <= 0) {
      splitter = axes.bench.upgrade("axes", Worldsplitter.class, 1);
    }
    splitter.clearCooldown(axes.bench.player);
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    if (step > 0D) {
      Loc at = axes.bench.player.location();
      axes.bench.adapt.post(new PlayerMoveEvent(axes.bench.player, at.add(0D, 0D, -step), at));
    }
    ProjectileRef ball = axes.worldsplitterThrow();
    assertThat(ball).isNotNull();
    return ball;
  }
}
