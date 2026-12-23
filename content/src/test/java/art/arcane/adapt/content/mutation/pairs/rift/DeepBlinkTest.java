package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.util.common.input.ReportedJumps;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Seaborne, first ability: Deep Blink stretches underwater blinks, refills air and keeps pearls level. */
class DeepBlinkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillSeaborne.class));
    bench.player.setInWater(true);
    bench.player.setRemainingAir(0);
  }

  @AfterEach
  void stop() {
    ReportedJumps.reporting(bench.player.uuid(), false);
    bench.close();
  }

  @Test
  void aDoubleJumpWithYourFeetInWaterBlinks() {
    bench.ability("rift", "seaborne", AbilitySlot.FIRST, 1);
    bench.upgrade("rift", PhaseStep.class, 1);
    RiftArrivalMoves.floor(bench);
    bench.world.set(0, SignatureBench.Y, 0, "water");
    bench.world.set(0, SignatureBench.Y + 1, 0, "water");
    Loc origin = bench.player.location();

    doubleJump();

    assertThat(bench.player.location().distance(origin)).isGreaterThan(3D);
  }

  @Test
  void withoutItADoubleJumpWithYourFeetInWaterStaysPut() {
    bench.kit.mutate("rift", "seaborne");
    bench.upgrade("rift", PhaseStep.class, 1);
    RiftArrivalMoves.floor(bench);
    bench.world.set(0, SignatureBench.Y, 0, "water");
    bench.world.set(0, SignatureBench.Y + 1, 0, "water");
    Loc origin = bench.player.location();

    doubleJump();

    assertThat(bench.player.location().distance(origin)).isLessThan(0.01D);
  }

  @Test
  void anUnderwaterBlinkGoesAQuarterFurtherAndRefillsFiveBubblesAtTheFirstLevel() {
    bench.ability("rift", "seaborne", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "seaborne", AbilitySlot.FIRST, DeepBlink.class)).isNotNull();

    PlayerTeleportEvent e = blink(10.5D);

    assertThat(e.to().x()).isCloseTo(13D, within(1.0E-9D));
    assertThat(bench.player.remainingAir()).isEqualTo(150);
  }

  @Test
  void theTopLevelDoublesTheBlinkAndRefillsTenBubbles() {
    bench.ability("rift", "seaborne", AbilitySlot.FIRST, 3);

    assertThat(blink(10.5D).to().x()).isCloseTo(20.5D, within(1.0E-9D));
    assertThat(bench.player.remainingAir()).isEqualTo(Math.min(300, bench.player.maximumAir()));
  }

  @Test
  void aBlinkDownOntoTheSeabedGoesFurtherAlongIt() {
    bench.ability("rift", "seaborne", AbilitySlot.FIRST, 1);
    RiftArrivalMoves.floor(bench);
    bench.player.moveTo(bench.player.location().add(0D, 1.2D, 0D));
    double travelled = Math.hypot(10D, 1.2D);

    PlayerTeleportEvent e = blink(10.5D);

    assertThat(e.to().x()).isCloseTo(10.5D + (travelled * 0.25D), within(1.0E-9D));
    assertThat(e.to().y()).isCloseTo(SignatureBench.Y, within(1.0E-9D));
  }

  @Test
  void aDiveThroughOpenWaterKeepsItsSlope() {
    bench.ability("rift", "seaborne", AbilitySlot.FIRST, 1);
    bench.player.moveTo(bench.player.location().add(0D, 10D, 0D));

    PlayerTeleportEvent e = blink(10.5D);

    assertThat(e.to().x()).isCloseTo(13D, within(1.0E-9D));
    assertThat(e.to().y()).isCloseTo(SignatureBench.Y - 2.5D, within(1.0E-9D));
  }

  @Test
  void aBlinkStraightDownOntoTheSeabedStaysWhereItLanded() {
    bench.ability("rift", "seaborne", AbilitySlot.FIRST, 1);
    RiftArrivalMoves.floor(bench);
    bench.player.moveTo(bench.player.location().add(0D, 8D, 0D));

    PlayerTeleportEvent e = blink(0.5D);

    assertThat(e.to().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(e.to().y()).isCloseTo(SignatureBench.Y, within(1.0E-9D));
  }

  @Test
  void aBlinkOnDryLandIsUnchanged() {
    bench.ability("rift", "seaborne", AbilitySlot.FIRST, 3);
    bench.player.setInWater(false);

    assertThat(blink(10.5D).to().x()).isCloseTo(10.5D, within(1.0E-9D));
    assertThat(bench.player.remainingAir()).isZero();
  }

  @Test
  void aPearlThrownUnderwaterKeepsItsLaunchSpeedWhileInWater() {
    bench.ability("rift", "seaborne", AbilitySlot.FIRST, 1);
    FakeProjectile pearl = bench.world.add(new FakeProjectile(Id.minecraft("ender_pearl"), bench.player.eyeLocation()));
    pearl.setShooter(bench.player);
    pearl.setInWater(true);
    pearl.setVelocity(new Vec3(1D, 0D, 0D));

    bench.adapt.post(new ProjectileLaunchEvent(pearl));
    pearl.setVelocity(new Vec3(0.2D, -0.1D, 0D));
    bench.advance(1);

    assertThat(pearl.hasGravity()).isFalse();
    assertThat(pearl.velocity()).isEqualTo(new Vec3(1D, 0D, 0D));

    pearl.setInWater(false);
    bench.advance(1);
    assertThat(pearl.hasGravity()).isTrue();
  }

  @Test
  void aPearlInsideWaterStaysLevelBeforeItsOwnWaterFlagIsSet() {
    bench.ability("rift", "seaborne", AbilitySlot.FIRST, 1);
    Loc at = new Loc(bench.world, 0.5D, SignatureBench.Y + 1.5D, 0.5D);
    bench.world.set(0, SignatureBench.Y + 1, 0, "water");
    FakeProjectile pearl = bench.world.add(new FakeProjectile(Id.minecraft("ender_pearl"), at));
    pearl.setShooter(bench.player);
    pearl.setVelocity(new Vec3(1D, 0D, 0D));

    bench.adapt.post(new ProjectileLaunchEvent(pearl));
    bench.advance(1);

    assertThat(pearl.hasGravity()).isFalse();
    assertThat(pearl.velocity()).isEqualTo(new Vec3(1D, 0D, 0D));

    bench.world.set(0, SignatureBench.Y + 1, 0, "air");
    bench.advance(1);
    assertThat(pearl.hasGravity()).isTrue();
  }

  @Test
  void aPearlNotYetInTheWorldAtItsLaunchStillLosesItsGravity() {
    bench.ability("rift", "seaborne", AbilitySlot.FIRST, 1);
    bench.player.setInWater(true);
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), bench.player.eyeLocation());
    pearl.setShooter(bench.player);
    pearl.setInWater(true);
    pearl.setVelocity(new Vec3(1D, 0D, 0D));
    pearl.remove();

    bench.adapt.post(new ProjectileLaunchEvent(pearl));

    assertThat(pearl.hasGravity()).isFalse();
  }

  @Test
  void aPlayerWhoHasNotLearnedItBlinksAsUsual() {
    bench.kit.mutate("rift", "seaborne");

    assertThat(blink(10.5D).to().x()).isCloseTo(10.5D, within(1.0E-9D));
  }

  private void doubleJump() {
    ReportedJumps.reporting(bench.player.uuid(), true);
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    press();
    press();
    bench.advance(1);
  }

  private void press() {
    ReportedJumps.report(bench.player.uuid(), true);
    ReportedJumps.report(bench.player.uuid(), false);
    move();
  }

  private void move() {
    bench.adapt.post(new PlayerMoveEvent(bench.player, bench.player.location(), bench.player.location()));
  }

  private PlayerTeleportEvent blink(double x) {
    Loc to = new Loc(bench.world, x, SignatureBench.Y, 0.5D);
    RiftTeleports.blinking(bench.player, to);
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
  }
}
