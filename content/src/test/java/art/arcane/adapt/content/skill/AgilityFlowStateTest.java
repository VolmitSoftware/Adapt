package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.agility.AgilityHighJump;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.input.ReportedJumps;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AgilityFlowStateTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillAgility agility;
  private Adaptation<?> superJump;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class, SkillRift.class));
    profile = adapt.join(player);
    agility = (SkillAgility) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("agility");
    superJump = agility.getAdaptations().stream().filter(AgilitySuperJump.class::isInstance).findFirst().orElseThrow();
  }

  @AfterEach
  void stop() {
    ReportedJumps.reporting(player.uuid(), false);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void eachDifferentMoveAddsAStackAndSixPercentSpeed() {
    masterwork();
    double base = player.attributeValue(Attributes.MOVEMENT_SPEED);

    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");
    agility.flow(player, "vault");

    assertThat(agility.flowStacks(player)).isEqualTo(3);
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(base * 1.18D, within(1.0E-9D));
  }

  @Test
  void theSameMoveAgainAddsNothing() {
    masterwork();

    agility.flow(player, "vault");
    agility.flow(player, "vault");

    assertThat(agility.flowStacks(player)).isEqualTo(1);
  }

  @Test
  void fullFlowTakesTheCooldownOffAgilityMoves() {
    masterwork();
    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");
    agility.flow(player, "vault");
    agility.flow(player, "kip-up");
    assertThat(SkillAgility.flowCooldown(superJump, player, 1000L)).isEqualTo(1000L);

    agility.flow(player, "super-jump");
    agility.flow(player, "roll-landing");

    assertThat(agility.flowStacks(player)).isEqualTo(5);
    assertThat(SkillAgility.flowCooldown(superJump, player, 1000L)).isZero();
  }

  @Test
  void flowStopsGrowingAtItsMostStacks() {
    masterwork();
    double base = player.attributeValue(Attributes.MOVEMENT_SPEED);

    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");
    agility.flow(player, "vault");
    agility.flow(player, "kip-up");
    agility.flow(player, "super-jump");
    agility.flow(player, "roll-landing");
    agility.flow(player, "slide");

    assertThat(agility.flowStacks(player)).isEqualTo(5);
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(base * 1.30D, within(1.0E-9D));
  }

  @Test
  void movesBuildNoFlowWithoutMasterwork() {
    double base = player.attributeValue(Attributes.MOVEMENT_SPEED);

    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");

    assertThat(agility.flowStacks(player)).isZero();
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(base);
  }

  @Test
  void fullFlowLetsSuperJumpFireAgainAtOnce() {
    masterwork();
    profile.getData().getSkillLine("agility").setAdaptation(superJump, 1);
    player.setSneaking(true);
    superJumpNow();
    superJumpNow();
    assertThat(profile.getData().getStat("agility.super-jump.jumps")).isEqualTo(1D);

    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");
    agility.flow(player, "vault");
    agility.flow(player, "kip-up");
    superJumpNow();
    superJumpNow();

    assertThat(profile.getData().getStat("agility.super-jump.jumps")).isEqualTo(3D);
  }

  @Test
  void aDifferentMoveAfterTheWindowAddsNoStack() throws InterruptedException {
    masterwork();
    agility.getConfig().masterworkFlowMillis = 400L;
    agility.flow(player, "wall-jump");

    keepStepping(600L);
    assertThat(agility.flowStacks(player)).isEqualTo(1);
    agility.flow(player, "vault");

    assertThat(agility.flowStacks(player)).isEqualTo(1);
  }

  @Test
  void steppingKeepsFlowPastItsWindow() throws InterruptedException {
    masterwork();
    agility.getConfig().masterworkFlowMillis = 400L;
    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");

    keepStepping(600L);

    assertThat(agility.flowStacks(player)).isEqualTo(2);
  }

  @Test
  void ridingDoesNotKeepFlowPastItsWindow() throws InterruptedException {
    masterwork();
    agility.getConfig().masterworkFlowMillis = 400L;
    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");
    platform.world().add(new FakeEntity(Id.minecraft("minecart"), player.location())).addPassenger(player);

    keepStepping(600L);

    assertThat(agility.flowStacks(player)).isZero();
  }

  @Test
  void aRiderGetsNoAirJump() {
    masterwork();
    platform.world().add(new FakeEntity(Id.minecraft("minecart"), player.location())).addPassenger(player);
    player.setVelocity(Vec3.ZERO);

    doubleJump();

    assertThat(player.velocity().y()).isZero();
  }

  @Test
  void flowEndsAWindowAfterTheLastStepAndTakesItsSpeedBack() throws InterruptedException {
    masterwork();
    agility.getConfig().masterworkFlowMillis = 100L;
    double base = player.attributeValue(Attributes.MOVEMENT_SPEED);
    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isGreaterThan(base);

    Thread.sleep(250L);
    step();

    assertThat(agility.flowStacks(player)).isZero();
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(base);
  }

  @Test
  void aMasterworkedDoubleJumpLaunchesOnceInTheAir() {
    masterwork();

    doubleJump();

    assertThat(player.velocity().y()).isCloseTo(airJumpVelocity(), within(1.0E-9D));
    assertThat(player.fallDistance()).isZero();
    assertThat(player.velocity().withY(0D)).isEqualTo(Vec3.ZERO);
    assertThat(agility.flowStacks(player)).isEqualTo(1);

    player.setVelocity(Vec3.ZERO);
    press();
    press();

    assertThat(player.velocity().y()).isZero();
  }

  @Test
  void doubleJumpKeepsDiagonalMovementEvenWhenServerVelocityIsZero() {
    masterwork();
    player.setVelocity(Vec3.ZERO);
    player.setMovement(new Vec3(-0.23D, -0.29D, 0.31D));

    doubleJump();

    assertThat(player.velocity()).isEqualTo(new Vec3(-0.23D, airJumpVelocity(), 0.31D));
    assertThat(player.verticalMotions()).containsExactly(airJumpVelocity());
  }

  @Test
  void doubleJumpKeepsAStrafeWithoutAddingForwardSpeed() {
    masterwork();
    player.setMovement(new Vec3(0.28D, 0.1D, 0D));

    doubleJump();

    assertThat(player.velocity()).isEqualTo(new Vec3(0.28D, airJumpVelocity(), 0D));
  }

  @Test
  void landingGivesTheAirJumpBack() {
    masterwork();
    doubleJump();
    player.setVelocity(Vec3.ZERO);

    doubleJump();

    assertThat(player.velocity().y()).isCloseTo(airJumpVelocity(), within(1.0E-9D));
  }

  @Test
  void aWallJumpKickGivesTheAirJumpBack() {
    masterwork();
    Adaptation<?> wallJump = agility.getAdaptations().stream().filter(AgilityWallJump.class::isInstance).findFirst()
        .orElseThrow();
    profile.getData().getSkillLine("agility").setAdaptation(wallJump, 1);
    doubleJump();
    platform.world().set(1, 61, 0, "stone");
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
    assertThat(profile.getData().getStat("agility.wall-jump.air-jumps")).isEqualTo(1D);
    player.setVelocity(Vec3.ZERO);

    press();
    press();

    assertThat(player.velocity().y()).isCloseTo(airJumpVelocity(), within(1.0E-9D));
  }

  @Test
  void aRiftBlinkOnTheDoubleJumpKeepsTheAirJumpForLater() {
    masterwork();
    RiftBlink blink = (RiftBlink) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftBlink.ID);
    PlayerSkillLine rift = profile.getData().getSkillLine("rift");
    rift.setAdaptation(blink, 1);
    assertThat(RiftBlink.ownsManualTrigger(player)).isTrue();

    doubleJump();
    assertThat(agility.flowStacks(player)).isZero();

    rift.setAdaptation(blink, 0);
    assertThat(RiftBlink.ownsManualTrigger(player)).isFalse();
    player.setVelocity(Vec3.ZERO);
    press();
    press();

    assertThat(agility.flowStacks(player)).isEqualTo(1);
    assertThat(player.velocity().y()).isCloseTo(airJumpVelocity(), within(1.0E-9D));
  }

  @Test
  void aDoubleJumpWithoutMasterworkLaunchesNothing() {
    player.setVelocity(Vec3.ZERO);

    doubleJump();

    assertThat(player.velocity().y()).isZero();
  }

  private double airJumpVelocity() {
    return AgilityHighJump.launchVelocity(agility.getConfig().masterworkAirJumpHeight);
  }

  /** Leaves the ground and presses jump twice, the client reporting each press. */
  private void doubleJump() {
    ReportedJumps.reporting(player.uuid(), true);
    player.setOnGround(true);
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location()));
    player.setOnGround(false);
    player.setFallDistance(2F);
    press();
    press();
  }

  private void press() {
    ReportedJumps.report(player.uuid(), true);
    ReportedJumps.report(player.uuid(), false);
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location()));
  }

  private void superJumpNow() {
    adapt.post(new PlayerJumpEvent(player, player.location()));
  }

  private void step() {
    Loc from = player.location();
    Loc to = from.add(0.1D, 0D, 0D);
    player.moveTo(to);
    adapt.post(new PlayerMoveEvent(player, from, to));
  }

  private void keepStepping(long millis) throws InterruptedException {
    long until = System.currentTimeMillis() + millis;
    while (System.currentTimeMillis() < until) {
      step();
      Thread.sleep(25L);
    }
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("agility");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), agility)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
