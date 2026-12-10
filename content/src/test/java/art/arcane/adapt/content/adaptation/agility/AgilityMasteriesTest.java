package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AgilityMasteriesTest {
  @TempDir
  Path data;
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillAgility agility;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    profile = adapt.join(player);
    agility = (SkillAgility) adapt.core().getAdaptServer().getSkillRegistry().getSkill("agility");
    PlayerSkillLine line = profile.getData().getSkillLine("agility");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), agility)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void agilityDeclaresThreeMasteriesOverTenAdaptationsAndACapstone() {
    assertThat(agility.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(LongStride.ID, Freerunner.ID, MomentumLine.ID);
    assertThat(agility.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(agility, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> agility.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(agility.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(10);
    assertThat(Masteries.perk(agility, Masteries.group(agility, LongStride.ID))).contains("2s");
    assertThat(Masteries.perk(agility, Masteries.group(agility, Freerunner.ID))).contains("2 more wall grabs");
    assertThat(Masteries.perk(agility, Masteries.group(agility, MomentumLine.ID))).contains("2 dashes", "1 back");
    assertThat(Masteries.capstoneText(agility)).contains("7 (was 5)", "5s (was 3s)");
  }

  @Test
  void longStrideKeepsArmorUpPlatingAfterTheSprintStops() throws InterruptedException {
    buy(LongStride.ID);
    learn(AgilityArmorUp.class, 3);
    double built = sprintThenStop(Attributes.ARMOR);

    assertThat(total(Attributes.ARMOR)).isPositive().isEqualTo(built);
  }

  @Test
  void armorUpPlatingStartsDrainingAsTheSprintStopsWithoutLongStride() throws InterruptedException {
    learn(AgilityArmorUp.class, 3);
    double built = sprintThenStop(Attributes.ARMOR);

    assertThat(built).isPositive();
    assertThat(total(Attributes.ARMOR)).isLessThan(built);
  }

  @Test
  void longStrideKeepsWindUpSpeedAfterTheSprintStops() throws InterruptedException {
    buy(LongStride.ID);
    learn(AgilityWindUp.class, 3);
    double built = sprintThenStop(Attributes.MOVEMENT_SPEED);

    assertThat(built).isPositive();
    assertThat(total(Attributes.MOVEMENT_SPEED)).isPositive();
  }

  @Test
  void windUpSpeedIsLostOnceTheSprintStopsWithoutLongStride() throws InterruptedException {
    learn(AgilityWindUp.class, 3);
    double built = sprintThenStop(Attributes.MOVEMENT_SPEED);

    assertThat(built).isPositive();
    assertThat(total(Attributes.MOVEMENT_SPEED)).isZero();
  }

  @Test
  void freerunnerGivesTwoMoreWallGrabsBeforeLanding() {
    buy(Freerunner.ID);
    AgilityWallJump wallJump = learn(AgilityWallJump.class, 1);

    assertThat(wallKicks(8)).isEqualTo(wallJump.getMaxJumps(wallJump.getActiveLevel(player)) + 2);
  }

  @Test
  void wallJumpKeepsItsOwnGrabsWithoutFreerunner() {
    AgilityWallJump wallJump = learn(AgilityWallJump.class, 1);

    assertThat(wallKicks(8)).isEqualTo(wallJump.getMaxJumps(wallJump.getActiveLevel(player)));
  }

  @Test
  void momentumLineHoldsTwoDashes() throws InterruptedException {
    buy(MomentumLine.ID);
    learn(AgilityAirDash.class, 1);
    takeOff();

    assertThat(dashes(4)).isEqualTo(2);
  }

  @Test
  void airDashHoldsOneDashAtLevelOneWithoutMomentumLine() throws InterruptedException {
    learn(AgilityAirDash.class, 1);
    takeOff();

    assertThat(dashes(4)).isEqualTo(1);
  }

  @Test
  void momentumLineSlideGivesOneDashBackForTheNextTakeOff() throws InterruptedException {
    buy(MomentumLine.ID);
    learn(AgilityAirDash.class, 1);
    learn(AgilitySlipstreamSlide.class, 1);
    slide();
    takeOff();

    assertThat(dashes(5)).isEqualTo(3);
  }

  @Test
  void aSlideGivesNoDashBackWithoutMomentumLine() throws InterruptedException {
    learn(AgilityAirDash.class, 1);
    learn(AgilitySlipstreamSlide.class, 1);
    slide();
    takeOff();

    assertThat(dashes(4)).isEqualTo(1);
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndStacksFlowToSeven() {
    assertThat(Masteries.buyCapstone(profile.getData(), agility)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    sevenMoves();
    assertThat(agility.flowStacks(player)).isEqualTo(5);

    capstone();
    sevenMoves();

    assertThat(agility.flowStacks(player)).isEqualTo(7);
  }

  @Test
  void theCapstoneFlowOutlastsTheMasterworkWindow() throws InterruptedException {
    capstone();
    agility.flow(player, "vault");
    agility.flow(player, "air-dash");

    Thread.sleep(3300L);

    assertThat(agility.flowStacks(player)).isEqualTo(2);
  }

  @Test
  void flowEndsAfterThreeSecondsWithoutTheCapstone() throws InterruptedException {
    agility.flow(player, "vault");
    agility.flow(player, "air-dash");

    Thread.sleep(3300L);

    assertThat(agility.flowStacks(player)).isZero();
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), agility, Masteries.group(agility, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(LongStride.ID);
    buy(Freerunner.ID);
    buy(MomentumLine.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), agility)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = agility.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("agility").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void sevenMoves() {
    for (String move : List.of("wall-jump", "air-dash", "vault", "kip-up", "super-jump", "roll-landing", "slipstream-slide")) {
      agility.flow(player, move);
    }
  }

  /** Sprints long enough to build up, stops sprinting, and moves on a moment later; returns what the sprint built. */
  private double sprintThenStop(Id attribute) throws InterruptedException {
    player.setOnGround(true);
    player.setSprinting(true);
    adapt.post(new PlayerToggleSprintEvent(player, true));
    for (int step = 0; step < 6; step++) {
      Thread.sleep(60L);
      run();
    }
    double built = total(attribute);
    player.setSprinting(false);
    adapt.post(new PlayerToggleSprintEvent(player, false));
    Thread.sleep(400L);
    run();
    return built;
  }

  private double total(Id attribute) {
    return player.modifiers(attribute).stream().mapToDouble(AttributeMod::amount).sum();
  }

  private int wallKicks(int attempts) {
    player.setOnGround(true);
    run();
    player.setOnGround(false);
    platform.world().set(1, 61, 0, "stone");
    int kicks = 0;
    for (int attempt = 0; attempt < attempts; attempt++) {
      player.setSneaking(true);
      adapt.post(new PlayerToggleSneakEvent(player, true));
      player.setVelocity(Vec3.ZERO);
      player.setSneaking(false);
      adapt.post(new PlayerToggleSneakEvent(player, false));
      if (player.velocity().y() > 0D) {
        kicks++;
      }
    }
    return kicks;
  }

  private void slide() {
    player.setOnGround(true);
    player.setSprinting(true);
    run();
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
  }

  private void takeOff() {
    player.setOnGround(true);
    player.setSprinting(true);
    run();
    player.setOnGround(false);
    run();
  }

  private int dashes(int attempts) throws InterruptedException {
    int dashes = 0;
    for (int attempt = 0; attempt < attempts; attempt++) {
      player.setVelocity(Vec3.ZERO);
      adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, null, null, null, null, UseResult.DENY, UseResult.DEFAULT));
      if (player.velocity().lengthSquared() > 0D) {
        dashes++;
      }
      Thread.sleep(270L);
    }
    return dashes;
  }

  private void run() {
    Loc from = player.location();
    Loc to = from.add(0D, 0D, 0.2D);
    player.moveTo(to);
    adapt.post(new PlayerMoveEvent(player, from, to));
  }
}
