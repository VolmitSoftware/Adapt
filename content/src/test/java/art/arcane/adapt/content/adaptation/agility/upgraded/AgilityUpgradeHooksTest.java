package art.arcane.adapt.content.adaptation.agility.upgraded;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.AgilityRunRamp;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AgilityUpgradeHooksTest {
  private static final Id OWNER = Id.adapt("test/agility_hooks");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();
  private long lastRun;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    subscriptions.forEach(Subscription::cancel);
    Skyrunner.holdLatch(OWNER, null);
    Skyrunner.yieldLatch(OWNER, null);
    Skyrunner.grappleHook(OWNER, null);
    AgilityDash.yieldTo(OWNER, null);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void skyrunnerRefundGivesOneChargeBackUpToFullAndNeverOnTheGround() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    takeOff();
    assertThat(dash()).isTrue();

    assertThat(sky.refundCharge(player)).isTrue();
    assertThat(sky.refundCharge(player)).isFalse();
    player.setOnGround(true);
    assertThat(sky.refundCharge(player)).isFalse();
  }

  @Test
  void skyrunnerRefreshFillsEveryChargeAndSetChargesSetsThem() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 3);
    int full = sky.getMidAirCharges(3);
    takeOff();
    assertThat(sky.charges.get(player.uuid())).isEqualTo(full);
    assertThat(sky.refreshCharge(player)).isFalse();

    sky.setCharges(player, 0, full);
    assertThat(sky.charges.get(player.uuid())).isZero();
    assertThat(sky.refreshCharge(player)).isTrue();
    assertThat(sky.charges.get(player.uuid())).isEqualTo(full);
    assertThat(sky.getMidAirCharges(3)).isGreaterThanOrEqualTo(sky.getMidAirCharges(1));

    sky.setCharges(player, 0, full);
    player.setOnGround(true);
    assertThat(sky.refreshCharge(player)).isFalse();
  }

  @Test
  void skyrunnerLatchGivesWayWhileAYieldHolds() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    Skyrunner.yieldLatch(OWNER, (PlayerRef p) -> true);
    takeOff();
    platform.world().set(1, 64, 0, "stone");
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    assertThat(sky.latch.latched(player.uuid())).isFalse();

    Skyrunner.yieldLatch(OWNER, null);
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    assertThat(sky.latch.latched(player.uuid())).isTrue();
  }

  @Test
  void skyrunnerBankedChargesComeOnTheNextTakeOffOnly() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    sky.bonusCharges(player, 2, System.currentTimeMillis() + 60_000L);

    takeOff();

    assertThat(sky.charges.get(player.uuid())).isEqualTo(3);
    player.setOnGround(true);
    run();
    takeOff();
    assertThat(sky.charges.get(player.uuid())).isEqualTo(1);
  }

  @Test
  void skyrunnerChargeSourcesCountAtEveryTakeOffUntilCancelled() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    int full = sky.getMidAirCharges(1);
    AtomicInteger extra = new AtomicInteger(2);
    Subscription source = Skyrunner.chargeSource(OWNER, (PlayerRef p) -> extra.get());
    subscriptions.add(source);
    takeOff();
    assertThat(sky.charges.get(player.uuid())).isEqualTo(full + 2);

    extra.set(1);
    AgilityDash.extraChargesChanged(player);
    assertThat(sky.charges.get(player.uuid())).isEqualTo(full + 1);

    source.cancel();
    player.setOnGround(true);
    run();
    takeOff();
    assertThat(sky.charges.get(player.uuid())).isEqualTo(full);
  }

  @Test
  void skyrunnerWallLatchLeavesExtraChargesAlone() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    int full = sky.getMidAirCharges(1);
    subscriptions.add(Skyrunner.chargeSource(OWNER, (PlayerRef p) -> 2));
    takeOff();

    latch();

    assertThat(sky.latch.latched(player.uuid())).isTrue();
    assertThat(sky.charges.get(player.uuid())).isEqualTo(full + 2);
  }

  @Test
  void skyrunnerKeepsAWallsChargeWhenTheExtraThatHidItEnds() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    AtomicInteger extra = new AtomicInteger(1);
    subscriptions.add(Skyrunner.chargeSource(OWNER, (PlayerRef p) -> extra.get()));
    takeOff();
    assertThat(AgilityDash.spendAirCharge(player)).isTrue();
    latch();
    assertThat(sky.charges.get(player.uuid())).isEqualTo(1);

    extra.set(0);
    AgilityDash.extraChargesChanged(player);

    assertThat(sky.charges.get(player.uuid())).isEqualTo(1);
  }

  @Test
  void skyrunnerKeepsARefundWhenTheExtraWasAlreadySpent() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    AtomicInteger extra = new AtomicInteger(1);
    subscriptions.add(Skyrunner.chargeSource(OWNER, (PlayerRef p) -> extra.get()));
    takeOff();
    assertThat(AgilityDash.spendAirCharge(player)).isTrue();
    assertThat(AgilityDash.spendAirCharge(player)).isTrue();
    assertThat(sky.refundCharge(player)).isTrue();

    extra.set(0);
    AgilityDash.extraChargesChanged(player);

    assertThat(sky.charges.get(player.uuid())).isEqualTo(1);
  }

  @Test
  void skyrunnerSpentExtrasAreNeitherGivenAgainNorTakenBelowZero() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    AtomicInteger extra = new AtomicInteger(2);
    subscriptions.add(Skyrunner.chargeSource(OWNER, (PlayerRef p) -> extra.get()));
    takeOff();
    while (AgilityDash.spendAirCharge(player)) {
      assertThat(sky.charges.get(player.uuid())).isNotNegative();
    }

    AgilityDash.extraChargesChanged(player);
    assertThat(sky.charges.get(player.uuid())).isZero();

    extra.set(3);
    AgilityDash.extraChargesChanged(player);
    assertThat(sky.charges.get(player.uuid())).isEqualTo(1);

    extra.set(0);
    AgilityDash.extraChargesChanged(player);
    assertThat(sky.charges.get(player.uuid())).isZero();
  }

  @Test
  void skyrunnerFreeHungerSkipsTheDashCost() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    sky.freeHunger(player.uuid(), System.currentTimeMillis() + 60_000L);
    float saturation = player.saturation();
    takeOff();

    assertThat(dash()).isTrue();
    assertThat(player.saturation()).isEqualTo(saturation);
  }

  @Test
  void skyrunnerMovesReachWatchersAndTheSharedDashEvent() {
    mutate();
    learn(Skyrunner.class, 1);
    List<Skyrunner.Move> moves = new ArrayList<>();
    List<AgilityDash.DashStart> dashes = new ArrayList<>();
    subscriptions.add(Skyrunner.onMove((PlayerRef p, Skyrunner.Move move) -> moves.add(move)));
    AgilityDash.onDash(OWNER, dashes::add);
    takeOff();

    dash();

    assertThat(moves).containsExactly(Skyrunner.Move.DASH);
    assertThat(dashes).hasSize(1);
    assertThat(dashes.get(0).skyrunner()).isTrue();
    AgilityDash.onDash(OWNER, (AgilityDash.DashStart start) -> {
    });
  }

  @Test
  void skyrunnerDashWatchersSeeEachAirDashAndGrantGivesOneChargeBack() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    AtomicInteger dashes = new AtomicInteger();
    subscriptions.add(Skyrunner.onDash((PlayerRef p) -> dashes.incrementAndGet()));
    takeOff();
    assertThat(sky.grantCharge(player)).isFalse();

    assertThat(dash()).isTrue();

    assertThat(dashes.get()).isEqualTo(1);
    assertThat(sky.grantCharge(player)).isTrue();
    assertThat(sky.grantCharge(player)).isFalse();
  }

  @Test
  void skyrunnerDashGivesWayToAYieldOwner() {
    mutate();
    learn(Skyrunner.class, 1);
    AgilityDash.yieldTo(OWNER, (PlayerRef p) -> true);
    takeOff();

    assertThat(dash()).isFalse();
  }

  @Test
  void skyrunnerLatchReleaseAndClaimedWallJump() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    AtomicInteger released = new AtomicInteger();
    subscriptions.add(Skyrunner.onLatchRelease((PlayerRef p) -> released.incrementAndGet()));
    subscriptions.add(Skyrunner.claimWallJump(OWNER, (PlayerRef p) -> true));
    takeOff();
    platform.world().set(1, 64, 0, "stone");
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    assertThat(sky.latch.latched(player.uuid())).isTrue();

    player.setSneaking(false);
    player.setVelocity(Vec3.ZERO);
    adapt.post(new PlayerToggleSneakEvent(player, false));

    assertThat(released.get()).isEqualTo(1);
    assertThat(player.velocity().y()).isZero();
    assertThat(sky.charges.get(player.uuid())).isEqualTo(1);
  }

  @Test
  void skyrunnerLatchSourcesAddSurfacesAndHeldLatchesSpendNothing() {
    mutate();
    Skyrunner sky = learn(Skyrunner.class, 1);
    subscriptions.add(Skyrunner.latchSource((PlayerRef p, BlockRef block) -> block.type().equals(Id.minecraft("sugar_cane"))));
    Skyrunner.holdLatch(OWNER, (PlayerRef p) -> true);
    takeOff();
    assertThat(dash()).isTrue();
    platform.world().set(1, 64, 0, "sugar_cane");
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    assertThat(sky.latch.latched(player.uuid())).isTrue();
    int left = sky.charges.get(player.uuid());

    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));

    assertThat(sky.charges.get(player.uuid())).isEqualTo(left);
  }

  @Test
  void grappleHookAddsReachAndSeesTheReelStart() {
    mutate();
    learn(Skyrunner.class, 1);
    List<Loc> arrivals = new ArrayList<>();
    Skyrunner.grappleHook(OWNER, new Skyrunner.GrappleHook() {
      @Override
      public double reachBonus(PlayerRef p) {
        return 4D;
      }

      @Override
      public boolean freeHook(PlayerRef p) {
        return true;
      }

      @Override
      public void reelStarted(PlayerRef p, Loc arrival) {
        arrivals.add(arrival);
      }
    });

    assertThat(Skyrunner.reachBonus(player)).isEqualTo(4D);
    assertThat(Skyrunner.freeHook(player)).isTrue();
    assertThat(Skyrunner.skipDurability(player, player.inventory().mainHand())).isFalse();
    Skyrunner.reelStarted(player, player.location());
    assertThat(arrivals).hasSize(1);
  }

  @Test
  void slipstreamBonusShareAndHolds() {
    mutate();
    Slipstream stream = learn(Slipstream.class, 1);
    player.setSprinting(true);
    player.setOnGround(true);
    run();
    stream.raiseBonus(player.uuid(), 0.3D);
    run();

    assertThat(stream.bonus(player)).isGreaterThanOrEqualTo(0.3D - 1.0E-6D);
    assertThat(Slipstream.bonusShare(player)).isCloseTo(stream.bonus(player) / stream.getMaximumSpeedBonus(1), within(1.0E-9D));

    stream.holdRun(player.uuid(), System.currentTimeMillis() + 60_000L);
    player.setSprinting(false);
    adapt.post(new PlayerToggleSprintEvent(player, false));
    run();
    assertThat(stream.bonus(player)).isGreaterThan(0D);

    stream.holdRun(player.uuid(), 0L);
    adapt.post(new PlayerToggleSprintEvent(player, false));
    assertThat(stream.bonus(player)).isZero();
  }

  @Test
  void slipstreamHoldKeepsAFastEnoughRunThroughASprintStop() {
    mutate();
    Slipstream stream = learn(Slipstream.class, 1);
    player.setSprinting(true);
    player.setOnGround(true);
    run();
    assertThat(stream.runBonus(player)).isEqualTo(stream.bonus(player));

    stream.hold(player, 60_000L);
    player.setSprinting(false);
    adapt.post(new PlayerToggleSprintEvent(player, false));
    assertThat(stream.bonus(player)).isZero();

    player.setSprinting(true);
    run();
    stream.raiseBonus(player.uuid(), 0.3D);
    run();
    stream.hold(player, 60_000L);
    player.setSprinting(false);
    adapt.post(new PlayerToggleSprintEvent(player, false));
    assertThat(stream.runBonus(player)).isGreaterThan(0D);
  }

  @Test
  void slipstreamIsAtFullSpeedOnlyAtItsTopBonus() {
    mutate();
    Slipstream stream = learn(Slipstream.class, 1);
    player.setSprinting(true);
    player.setOnGround(true);
    run();
    assertThat(stream.atFullSpeed(player)).isFalse();

    stream.fill(player.uuid(), 60_000L);
    run();

    assertThat(stream.bonus(player)).isCloseTo(stream.getMaximumSpeedBonus(1), within(1.0E-9D));
    assertThat(stream.atFullSpeed(player)).isTrue();
  }

  @Test
  void slipstreamCarryKeepsTheRunBuildingWithoutSprint() {
    mutate();
    Slipstream stream = learn(Slipstream.class, 1);
    player.setSprinting(true);
    run();
    stream.carry(player, 60_000L);
    player.setSprinting(false);
    adapt.post(new PlayerToggleSprintEvent(player, false));
    run();

    assertThat(stream.runRamp.tracking(player.uuid())).isTrue();
  }

  @Test
  void slipstreamSeedFillBumpAndCeiling() {
    mutate();
    Slipstream stream = learn(Slipstream.class, 1);
    stream.seed(player.uuid(), 0.2D);
    player.setSprinting(true);
    run();
    assertThat(stream.bonus(player)).isCloseTo(0.2D, within(0.01D));

    AgilityRunRamp.State state = stream.runRamp.states.get(player.uuid());
    double before = state.runningTicks;
    stream.bump(player, 1);
    assertThat(state.runningTicks - before).isCloseTo(stream.getConfig().ticksPerStep, within(1.0E-6D));

    stream.ceilingBonus(player.uuid(), OWNER, 0.3D);
    stream.rampRate(player.uuid(), OWNER, 2D);
    stream.fill(player.uuid(), 60_000L);
    run();
    assertThat(stream.bonus(player)).isCloseTo(stream.getMaximumSpeedBonus(1) + 0.3D, within(0.01D));
  }

  @Test
  void slipstreamReportsTheBonusAtResetAndKeepsRunsThroughKeptTeleports() {
    mutate();
    Slipstream stream = learn(Slipstream.class, 1);
    List<Double> banked = new ArrayList<>();
    subscriptions.add(Slipstream.onReset((PlayerRef p, Double bonus) -> banked.add(bonus)));
    subscriptions.add(Slipstream.keepOnRiftTeleport((PlayerTeleportEvent e) -> true));
    player.setSprinting(true);
    run();
    stream.raiseBonus(player.uuid(), 0.2D);
    run();
    adapt.post(new PlayerTeleportEvent(player, player.location(), player.location().add(0D, 0D, 3D),
        TeleportCause.PLUGIN));
    player.setSprinting(false);
    adapt.post(new PlayerToggleSprintEvent(player, false));

    assertThat(banked).hasSize(1);
    assertThat(banked.get(0)).isGreaterThan(0D);
  }

  @Test
  void slipstreamResetSlideReadiesTheNextSlide() {
    mutate();
    Slipstream stream = learn(Slipstream.class, 1);
    player.setSprinting(true);
    player.setOnGround(true);
    run();
    adapt.post(new PlayerToggleSneakEvent(player, true));
    assertThat(stream.sliding(player)).isTrue();
    stream.slide.stop(player);

    stream.resetSlide(player.uuid());
    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(stream.sliding(player)).isTrue();
  }

  @Test
  void untouchableBurstGivesSpeedWithoutAHit() {
    mutate();
    Untouchable guard = learn(Untouchable.class, 1);

    guard.burst(player);

    assertThat(player.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  @Test
  void untouchableExtraDodgeFiresWhileWalkingAndReportsIt() {
    mutate();
    learn(Untouchable.class, 1);
    List<Untouchable.Dodge> dodges = new ArrayList<>();
    subscriptions.add(Untouchable.onDodge((PlayerRef p, Untouchable.Dodge dodge) -> dodges.add(dodge)));
    player.setSprinting(false);
    Untouchable.extraDodge(OWNER, (PlayerRef p, ProjectileRef shot) -> 1D);

    boolean dodged = adapt.post(projectileHit()).isCancelled();
    Untouchable.extraDodge(OWNER, (PlayerRef p, ProjectileRef shot) -> 0D);

    assertThat(dodged).isTrue();
    assertThat(dodges).containsExactly(Untouchable.Dodge.PROJECTILE);
  }

  @Test
  void untouchableReportsTheProjectileItSidesteps() {
    mutate();
    learn(Untouchable.class, 1);
    List<ProjectileRef> shots = new ArrayList<>();
    subscriptions.add(Untouchable.onSidestep((PlayerRef p, ProjectileRef shot) -> shots.add(shot)));
    player.setSprinting(false);
    Untouchable.extraDodge(OWNER, (PlayerRef p, ProjectileRef shot) -> 1D);
    EntityDamageByEntityEvent hit = projectileHit();

    adapt.post(hit);
    Untouchable.extraDodge(OWNER, (PlayerRef p, ProjectileRef shot) -> 0D);

    assertThat(shots).containsExactly((ProjectileRef) hit.damager());
  }

  @Test
  void untouchableRollBonusRaisesTheRollHeight() {
    mutate();
    Untouchable guard = learn(Untouchable.class, 1);
    assertThat(guard.getMaxRolledFall(0)).isZero();
    assertThat(guard.getMaxRolledFall(1)).isPositive().isLessThan(16D);
    assertThat(guard.getDodgeChance(1)).isBetween(0D, 1D);
    player.setFallDistance(16F);
    assertThat(adapt.post(fall(13D)).isCancelled()).isFalse();

    guard.rollBonus(player.uuid(), OWNER, 0.5D);
    player.setFallDistance(16F);

    assertThat(adapt.post(fall(13D)).isCancelled()).isTrue();
  }

  private void takeOff() {
    player.setOnGround(true);
    run();
    player.setOnGround(false);
    run();
  }

  private void latch() {
    platform.world().set(1, 64, 0, "stone");
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
  }

  private boolean dash() {
    player.setVelocity(Vec3.ZERO);
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, null, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
    return player.velocity().lengthSquared() > 0D;
  }

  private void run() {
    // The run ramp drops a move posted in the same millisecond as the previous one.
    long now = System.currentTimeMillis();
    while (now <= lastRun) {
      Thread.onSpinWait();
      now = System.currentTimeMillis();
    }
    Loc from = player.location();
    Loc to = from.add(0D, 0D, 0.2D);
    player.moveTo(to);
    adapt.post(new PlayerMoveEvent(player, from, to));
    // Taken after the post: the ramp stamps its own clock inside the handler, which can run a millisecond later.
    lastRun = System.currentTimeMillis();
  }

  private EntityDamageByEntityEvent projectileHit() {
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, 65D, 4.5D)));
    return new EntityDamageByEntityEvent(player, arrow, arrow, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false,
        FinalDamage.IDENTITY);
  }

  private EntityDamageEvent fall(double damage) {
    return new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), damage, FinalDamage.IDENTITY);
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("agility", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("agility"), registry.getSkill("stealth"), "Runner"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = SkillHost.of(registry.getSkill("agility")).getUpgrades().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("agility").setAdaptation(upgrade, level);
    return upgrade;
  }
}
