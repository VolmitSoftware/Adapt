package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AgilityHooksTest {
  private static final Id OWNER = Id.adapt("test/agility_base_hooks");
  private static final AtomicBoolean SURFACE_ON = new AtomicBoolean();

  static {
    AgilityWallLatch.registerSurface(new AgilityWallLatch.LatchSurface() {
      @Override
      public Box face(PlayerRef player, double reach) {
        return SURFACE_ON.get() ? new Box(1.0D, 64.0D, 0.0D, 2.0D, 66.0D, 1.0D) : null;
      }

      @Override
      public double releaseScale(PlayerRef player) {
        return 2.0D;
      }
    });
  }

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    subscriptions.forEach(Subscription::cancel);
    SURFACE_ON.set(false);
    AgilityAirDash.contributeCharges(OWNER, (PlayerRef p) -> 0);
    AgilityAirDash.excludeLanding(OWNER, (BlockRef block) -> false);
    AgilityRecharge.contribute(OWNER, (PlayerRef p) -> 0D);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void airChargesSpendAndRefundThroughAirDash() {
    AgilityAirDash dash = learn(AgilityAirDash.class, 1);
    sprintJump();

    assertThat(AgilityDash.spendAirCharge(player)).isTrue();
    assertThat(AgilityDash.spendAirCharge(player)).isFalse();
    assertThat(AgilityDash.refundAirCharge(player)).isTrue();
    assertThat(AgilityDash.refundAirCharge(player)).isFalse();
    assertThat(dash.chargesUsed.get(player.uuid())).isZero();
  }

  @Test
  void airDashExtraChargesRefillAndExcludedLandings() {
    AgilityAirDash dash = learn(AgilityAirDash.class, 1);
    AgilityAirDash.contributeCharges(OWNER, (PlayerRef p) -> 1);
    sprintJump();

    assertThat(AgilityDash.spendAirCharge(player)).isTrue();
    assertThat(AgilityDash.spendAirCharge(player)).isTrue();
    dash.refillCharges(player);
    assertThat(dash.chargesUsed.get(player.uuid())).isZero();

    AgilityDash.spendAirCharge(player);
    AgilityAirDash.excludeLanding(OWNER, (BlockRef block) -> true);
    player.setOnGround(true);
    run();
    assertThat(dash.chargesUsed.get(player.uuid())).isEqualTo(1);
  }

  @Test
  void airDashReportsThroughTheSharedDashEvent() {
    learn(AgilityAirDash.class, 1);
    List<AgilityDash.DashStart> dashes = new ArrayList<>();
    AgilityDash.onDash(OWNER, dashes::add);
    sprintJump();

    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, null, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
    AgilityDash.onDash(OWNER, (AgilityDash.DashStart start) -> {
    });

    assertThat(dashes).hasSize(1);
    assertThat(dashes.get(0).skyrunner()).isFalse();
  }

  @Test
  void airDashReportsStartsAndSpentChargeResults() {
    learn(AgilityAirDash.class, 1);
    List<Vec3> starts = new ArrayList<>();
    List<Integer> spent = new ArrayList<>();
    subscriptions.add(AgilityAirDash.onDash((PlayerRef p, Vec3 direction) -> starts.add(direction)));
    List<Integer> cancelled = new ArrayList<>();
    subscriptions.add(AgilityAirDash.onDashed(OWNER, (PlayerRef p, MotionResult result) -> spent.add(result.chargeSpend())));
    AgilityAirDash.onDashed(Id.adapt("test/agility_cancelled_dash"),
        (PlayerRef p, MotionResult result) -> cancelled.add(result.chargeSpend())).cancel();
    sprintJump();

    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, null, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));

    assertThat(cancelled).isEmpty();
    assertThat(starts).hasSize(1);
    assertThat(starts.get(0).length()).isCloseTo(1D, within(1.0E-6D));
    assertThat(spent).containsExactly(1);
  }

  @Test
  void wallJumpResetUsesGivesEveryLatchBack() {
    AgilityWallJump wall = learn(AgilityWallJump.class, 1);
    player.setOnGround(false);
    platform.world().set(1, 64, 0, "stone");
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
    assertThat(wall.latchable(player)).isFalse();

    wall.resetUses(player);

    assertThat(wall.latchable(player)).isTrue();
  }

  @Test
  void catReflexesReportsTheLivingShooter() {
    learn(AgilityCatReflexes.class, 1);
    List<LivingRef> shooters = new ArrayList<>();
    AtomicBoolean listening = new AtomicBoolean(true);
    AgilityCatReflexes.onDodge((PlayerRef p, LivingRef shooter) -> {
      if (listening.get()) {
        shooters.add(shooter);
      }
    });
    FakeLiving skeleton = platform.world().add(new FakeLiving(Id.minecraft("skeleton"), new Loc(platform.world(), 0.5D, 64D, 6.5D)));
    platform.host().track(skeleton);
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, 65D, 4.5D)));
    arrow.setShooter(skeleton);
    player.setSprinting(true);

    for (int shot = 0; shot < 400 && shooters.isEmpty(); shot++) {
      adapt.post(new EntityDamageByEntityEvent(player, arrow, arrow, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D,
          false, FinalDamage.IDENTITY));
    }
    listening.set(false);

    assertThat(shooters).isNotEmpty();
    assertThat(shooters.get(0)).isSameAs(skeleton);
  }

  @Test
  void vaultClearCooldownLeavesAReadyVaultReady() {
    AgilityVault vault = learn(AgilityVault.class, 1);

    vault.clearCooldown(player.uuid());

    assertThat(vault.getActiveLevel(player)).isEqualTo(1);
  }

  @Test
  void wallJumpLatchesRefillAndKicksAreReported() {
    AgilityWallJump wall = learn(AgilityWallJump.class, 1);
    AtomicInteger kicks = new AtomicInteger();
    subscriptions.add(AgilityWallJump.onKick((PlayerRef p) -> kicks.incrementAndGet()));
    player.setOnGround(false);
    platform.world().set(1, 64, 0, "stone");
    assertThat(wall.latchable(player)).isTrue();
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));

    assertThat(kicks.get()).isEqualTo(1);
    assertThat(wall.latchable(player)).isFalse();
    wall.refillLatch(player);
    assertThat(wall.latchable(player)).isTrue();
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
    wall.refillLatches(player);
    assertThat(wall.latchable(player)).isTrue();
  }

  @Test
  void superJumpScalesHeightReportsJumpsAndClearsItsCooldown() {
    learn(AgilitySuperJump.class, 1);
    AtomicInteger jumps = new AtomicInteger();
    subscriptions.add(AgilitySuperJump.onJump((PlayerRef p) -> jumps.incrementAndGet()));
    Subscription scale = AgilitySuperJump.heightScale((PlayerRef p) -> 2D);
    assertThat(AgilitySuperJump.scaledHeight(player, 1.5D)).isCloseTo(3D, within(1.0E-9D));
    scale.cancel();
    assertThat(AgilitySuperJump.scaledHeight(player, 1.5D)).isCloseTo(1.5D, within(1.0E-9D));

    player.setSneaking(true);
    adapt.post(new PlayerJumpEvent(player, player.location()));
    double counted = stat("agility.super-jump.jumps");
    adapt.post(new PlayerJumpEvent(player, player.location()));
    double blocked = stat("agility.super-jump.jumps");
    AgilitySuperJump jump = learn(AgilitySuperJump.class, 1);
    jump.clearCooldown(player.uuid());
    adapt.post(new PlayerJumpEvent(player, player.location()));

    assertThat(jumps.get()).isEqualTo(3);
    assertThat(blocked).isEqualTo(counted);
    assertThat(stat("agility.super-jump.jumps")).isEqualTo(counted + 1D);
  }

  @Test
  void slipstreamSlideReportsItsSlides() {
    AgilitySlipstreamSlide slide = learn(AgilitySlipstreamSlide.class, 1);
    AtomicInteger slides = new AtomicInteger();
    subscriptions.add(AgilitySlipstreamSlide.onSlide((PlayerRef p) -> slides.incrementAndGet()));
    player.setSprinting(true);
    player.setOnGround(true);
    run();

    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(slide.sliding(player)).isTrue();
    assertThat(slides.get()).isEqualTo(1);
  }

  @Test
  void vaultMantlesOntoALedgeInReach() {
    AgilityVault vault = learn(AgilityVault.class, 1);
    AtomicInteger vaults = new AtomicInteger();
    subscriptions.add(AgilityVault.onVault((PlayerRef p) -> vaults.incrementAndGet()));
    Loc top = new Loc(platform.world(), 0.5D, 65D, 1.5D);
    Vec3 launch = AgilityVault.mantleVelocity(player, top);
    assertThat(launch.y()).isGreaterThan(0D);
    assertThat(launch.z()).isGreaterThan(0D);
    assertThat(launch.x()).isCloseTo(0D, within(1.0E-9D));

    platform.world().set(0, 64, 1, "stone");
    BlockRef ledge = platform.world().blockAt(0, 64, 1);
    BlockRef far = platform.world().blockAt(0, 64, 4);

    assertThat(vault.vaultOnto(player, far)).isFalse();
    assertThat(vault.vaultOnto(player, ledge)).isTrue();
    assertThat(player.velocity().y()).isGreaterThan(0D);
    assertThat(vaults.get()).isEqualTo(1);
  }

  @Test
  void armorUpAddsPlatingUpToItsCapPlusBonuses() {
    AgilityArmorUp armor = learn(AgilityArmorUp.class, 1);

    double first = armor.add(player, 1000D, 0D);
    double capped = armor.add(player, 1000D, 0D);
    armor.capBonus(player.uuid(), OWNER, 3D);
    double raised = armor.add(player, 1000D, 0D);
    double extra = armor.add(player, 1000D, 2D);

    assertThat(first).isGreaterThan(0D);
    assertThat(capped).isZero();
    assertThat(raised).isCloseTo(3D, within(1.0E-6D));
    assertThat(extra).isCloseTo(2D, within(1.0E-6D));
    assertThat(player.modifiers(Attributes.ARMOR)).isNotEmpty();
  }

  @Test
  void armorUpHeldDrainKeepsThePlating() {
    AgilityArmorUp armor = learn(AgilityArmorUp.class, 1);
    armor.add(player, 1000D, 0D);
    double before = player.attributeValue(Attributes.ARMOR);
    armor.holdDrain(player.uuid(), System.currentTimeMillis() + 60_000L);

    for (int step = 0; step < 5; step++) {
      run();
    }

    assertThat(player.attributeValue(Attributes.ARMOR)).isEqualTo(before);
  }

  @Test
  void rollLandingQueuesARollOnlyInsideItsWindow() {
    AgilityRollLanding roll = learn(AgilityRollLanding.class, 1);
    assertThat(roll.rollQueued(player)).isFalse();
    player.setOnGround(false);
    player.setVelocity(new Vec3(0D, -0.5D, 0D));
    player.setFallDistance(3F);
    player.setSneaking(true);

    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(roll.rollQueued(player)).isTrue();
  }

  @Test
  void windUpTopSpeedAndHeldRuns() {
    AgilityWindUp wind = learn(AgilityWindUp.class, 1);
    player.setSprinting(true);
    player.setOnGround(true);
    run();
    assertThat(wind.atTopSpeed(player)).isFalse();
    wind.runRamp.states.get(player.uuid()).runningTicks = 1_000_000D;
    assertThat(wind.atTopSpeed(player)).isTrue();

    wind.holdRun(player.uuid(), System.currentTimeMillis() + 60_000L);
    player.setSprinting(false);
    adapt.post(new PlayerToggleSprintEvent(player, false));
    assertThat(wind.runRamp.tracking(player.uuid())).isTrue();
    wind.holdRun(player.uuid(), 0L);
    adapt.post(new PlayerToggleSprintEvent(player, false));
    assertThat(wind.runRamp.tracking(player.uuid())).isFalse();
  }

  @Test
  void dodgeReportsSidestepsAndStepsAwayFromMelee() {
    AgilityCatReflexes cat = learn(AgilityCatReflexes.class, 1);
    List<ProjectileRef> stepped = new ArrayList<>();
    subscriptions.add(AgilityDodge.onSidestep((Adaptation<?> owner, PlayerRef p, ProjectileRef shot) -> stepped.add(shot)));
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, 65D, 4.5D)));
    AgilityDodge.sidestep(cat, player, arrow);
    assertThat(stepped).containsExactly(arrow);

    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 0.5D, 64D, 2.5D)));
    player.setVelocity(Vec3.ZERO);
    AgilityDodge.sidestep(cat, player, zombie);
    assertThat(Math.abs(player.velocity().x())).isGreaterThan(0D);
    assertThat(player.velocity().z()).isCloseTo(0D, within(1.0E-9D));

    player.setVelocity(Vec3.ZERO);
    AgilityDodge.sidestepFrom(cat, player, new Vec3(0D, 0D, -1D), 2D);
    assertThat(player.velocity().z()).isLessThan(0D);
  }

  @Test
  void anArrowSidestepLeavesItsImageAtThePlayerOppositeTheStep() {
    AgilityCatReflexes cat = learn(AgilityCatReflexes.class, 1);
    List<AdaptEffectEvent> cues = new ArrayList<>();
    adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (AgilityMotionIds.CUE_DODGE.equals(event.cue())) {
        cues.add(event);
      }
    });
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, 65D, 4.5D)));
    player.setVelocity(Vec3.ZERO);
    AgilityDodge.sidestep(cat, player, arrow);

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().entity()).isEqualTo(player);
    Vec3 step = cues.getFirst().args().vector("direction", Vec3.ZERO);
    assertThat(step.subtract(player.velocity()).lengthSquared()).isZero();
    assertThat(step.lengthSquared()).isGreaterThan(0D);
  }

  @Test
  void kipUpReportsTheAttacker() {
    learn(AgilityKipUp.class, 1);
    List<PlayerRef> kipped = new ArrayList<>();
    List<Object> attackers = new ArrayList<>();
    AtomicBoolean listening = new AtomicBoolean(true);
    AgilityKipUp.onKipUp((PlayerRef p, LivingRef attacker) -> {
      if (listening.get()) {
        kipped.add(p);
        attackers.add(attacker);
      }
    });
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 64D, 0.5D)));
    platform.host().track(zombie);
    adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        3D, false, FinalDamage.IDENTITY));
    player.setOnGround(true);
    run();
    player.setOnGround(false);
    player.setVelocity(new Vec3(0D, 0.42D, 0D));
    run();
    listening.set(false);

    assertThat(kipped).containsExactly(player);
    assertThat(attackers).containsExactly(zombie);
  }

  @Test
  void rechargeScalesAgilityCooldownsAndFinishesThem() {
    AgilityAirDash dash = learn(AgilityAirDash.class, 1);
    learn(AgilityRollLanding.class, 1);
    AgilityRecharge.contribute(OWNER, (PlayerRef p) -> 0.5D);
    assertThat(AgilityRecharge.scale(dash, player, 1000L)).isEqualTo(500L);
    AgilityRecharge.contribute(OWNER, (PlayerRef p) -> 5D);
    assertThat(AgilityRecharge.scale(dash, player, 1000L)).isEqualTo(100L);

    player.setCooldown(Id.minecraft("hay_block"), 200);
    AgilityRecharge.finishAll(player);
    assertThat(player.hasCooldown(Id.minecraft("hay_block"))).isFalse();
  }

  @Test
  void wallLatchTakesRegisteredSurfacesAndScalesTheirRelease() {
    AgilityWallJump owner = learn(AgilityWallJump.class, 1);
    AgilityWallLatch latch = new AgilityWallLatch(owner, new ConcurrentHashMap<>());
    assertThat(latch.findWall(player)).isNull();
    BlockRef cane = platform.world().blockAt(1, 64, 0);
    assertThat(latch.findWall(player, (BlockRef block) -> block.equals(cane))).isNotNull();

    SURFACE_ON.set(true);
    BlockRef face = latch.findWall(player);
    assertThat(face).isNotNull();
    latch.hold(player, face);
    assertThat(latch.releaseScale(player)).isEqualTo(2D);
    Map<String, Double> scalars = WallJumpKernel.scalars(player);
    assertThat(scalars).containsEntry("surface0x", 1.5D).containsEntry("surface0w", 0.5D).containsEntry("surface0h", 2D);
    latch.release(player);
    assertThat(latch.releaseScale(player)).isEqualTo(1D);
  }

  @Test
  void superJumpChargesWhileTheVanillaSneakIsHeld() {
    learn(AgilitySuperJump.class, 1);

    assertThat(AgilitySuperJump.charging(player)).isFalse();
    player.setSneaking(true);
    assertThat(AgilitySuperJump.charging(player)).isTrue();
  }

  @Test
  void rollFxKicksUpTheBlockUnderTheLanding() {
    AgilityRollLanding roll = learn(AgilityRollLanding.class, 1);
    platform.world().set(0, 63, 0, "stone");

    AgilityRollLanding.rollFx(roll, player, player.location(), 6);

    assertThat(platform.fx().particles()).anyMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("block")));
  }

  @Test
  void airDashSpeedFactorsScaleTheDashAndTheKernelNeedsAGrant() {
    AgilityAirDash dash = learn(AgilityAirDash.class, 1);
    sprintJump();
    player.setVelocity(Vec3.ZERO);
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, null, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
    double plain = Math.hypot(player.velocity().x(), player.velocity().z());

    AgilityAirDash.contributeSpeed(OWNER, (PlayerRef p) -> 2D);
    try {
      dash.finishCooldown(player);
      dash.refundCharge(player);
      player.setVelocity(Vec3.ZERO);
      adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, null, null, null, null,
          UseResult.DENY, UseResult.DEFAULT));
    } finally {
      AgilityAirDash.contributeSpeed(OWNER, (PlayerRef p) -> 1D);
    }

    assertThat(plain).isPositive();
    assertThat(Math.hypot(player.velocity().x(), player.velocity().z())).isCloseTo(plain * 2D, within(1.0E-6D));
    assertThat(dash.rearmKernel(player)).isFalse();
  }

  private void sprintJump() {
    player.setSprinting(true);
    player.setOnGround(true);
    run();
    player.setOnGround(false);
    run();
  }

  private void run() {
    Loc from = player.location();
    Loc to = from.add(0D, 0D, 0.2D);
    player.moveTo(to);
    adapt.post(new PlayerMoveEvent(player, from, to));
  }

  private double stat(String name) {
    return AdaptApi.players().find(player).orElseThrow().stat(name);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("agility");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("agility").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
