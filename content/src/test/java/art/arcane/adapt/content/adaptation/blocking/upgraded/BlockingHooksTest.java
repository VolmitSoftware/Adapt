package art.arcane.adapt.content.adaptation.blocking.upgraded;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingBastionStance;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.BlockingTemper;
import art.arcane.adapt.content.adaptation.blocking.ShieldReflect;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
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
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The accessors and extension points Blocking's adaptations and upgrades give the pair abilities. */
class BlockingHooksTest {
  private static final Id SHIELD = Id.minecraft("shield");
  private static final Id OWNER = Id.adapt("test/blocking-hooks");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Guard", 0.5D, 61D, 0.5D);
    player.inventory().setOffHand(FakeItem.tool("shield", 336));
    adapt = TestAdapt.start(platform, List.of(SkillBlocking.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    subscriptions.forEach(Subscription::cancel);
    TemperedAegis.yieldBash(OWNER, null);
    TemperedAegis.yieldRestore(OWNER, null);
    BlockingBulwarkBash.scaleCooldown(OWNER, null);
    BlockingMirror.onReflect(OWNER, null);
    LivingWall.onPlant(OWNER, null);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void mirrorGuardTellsCancelNegateAndBlockListenersAndLetsReflectListenersScaleTheReturn() {
    mutate();
    MirrorGuard guard = learnUpgrade(MirrorGuard.class, 1);
    AtomicInteger cancels = new AtomicInteger();
    AtomicInteger negates = new AtomicInteger();
    AtomicInteger blocks = new AtomicInteger();
    subscriptions.add(MirrorGuard.onCancel((PlayerRef p, EntityDamageByEntityEvent hit) -> cancels.incrementAndGet()));
    subscriptions.add(MirrorGuard.onNegate((PlayerRef p) -> negates.incrementAndGet()));
    subscriptions.add(MirrorGuard.onBlocked((PlayerRef p, EntityDamageByEntityEvent hit) -> blocks.incrementAndGet()));
    subscriptions.add(MirrorGuard.onReflect((PlayerRef p, LivingRef attacker, double damage) -> damage * 0.5D));
    FakeLiving attacker = zombieAt(0.5D, 2.5D);

    raiseShield();
    EntityDamageByEntityEvent hit = melee(attacker, 6D);
    platform.scheduler().advance(2);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(cancels).hasValue(1);
    assertThat(negates).hasValue(1);
    assertThat(blocks).hasValue(1);
    assertThat(attacker.damageTaken()).isCloseTo(6D * guard.getReflectShare(1) * 0.5D, within(1.0E-9D));
  }

  @Test
  void mirrorGuardWindowIsZeroWithoutItAndItsLevelWindowWithIt() {
    mutate();
    MirrorGuard guard = upgrade(MirrorGuard.class);
    assertThat(guard.windowMillis(player)).isZero();

    learnUpgrade(MirrorGuard.class, 2);

    assertThat(guard.windowMillis(player)).isEqualTo(guard.getWindowMillis(2));
  }

  @Test
  void aReportedRaiseOpensMirrorGuardsWindow() {
    mutate();
    learnUpgrade(MirrorGuard.class, 1);

    MirrorGuard.raisedAt(player, System.currentTimeMillis());
    EntityDamageByEntityEvent hit = melee(zombieAt(0.5D, 2.5D), 6D);

    assertThat(hit.isCancelled()).isTrue();
  }

  @Test
  void blockedRunsMirrorGuardsReturnOnceThenWaitsForItsCooldown() {
    mutate();
    MirrorGuard guard = learnUpgrade(MirrorGuard.class, 1);
    FakeLiving attacker = zombieAt(0.5D, 2.5D);

    guard.blocked(player, unposted(attacker, 6D));
    guard.blocked(player, unposted(attacker, 6D));
    platform.scheduler().advance(3);

    assertThat(attacker.damageTaken()).isCloseTo(6D * guard.getReflectShare(1), within(1.0E-9D));
  }

  @Test
  void reflectNegatesAndReturnsWithoutStartingTheCooldown() {
    mutate();
    MirrorGuard guard = learnUpgrade(MirrorGuard.class, 1);
    FakeLiving attacker = zombieAt(0.5D, 2.5D);
    EntityDamageByEntityEvent first = unposted(attacker, 4D);

    assertThat(guard.reflect(player, first, 0.5D)).isTrue();
    assertThat(guard.reflect(player, unposted(attacker, 4D), 0.5D)).isTrue();
    platform.scheduler().advance(3);

    assertThat(first.isCancelled()).isTrue();
    assertThat(attacker.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aVanillaFullBlockTellsBlockListenersUnlessTheShieldIsOnItsLastPoint() {
    AtomicInteger blocks = new AtomicInteger();
    subscriptions.add(MirrorGuard.onBlocked((PlayerRef p, EntityDamageByEntityEvent hit) -> blocks.incrementAndGet()));
    player.setBlocking(true);
    FakeLiving attacker = zombieAt(0.5D, 2.5D);

    blockedMelee(attacker, 5D);
    assertThat(blocks).hasValue(1);

    ItemRef worn = player.inventory().offHand();
    worn.setDamage(335);
    player.inventory().setOffHand(worn);
    blockedMelee(attacker, 5D);
    assertThat(blocks).hasValue(1);
  }

  @Test
  void notifyBlockedIgnoresAHitWithNoLivingSource() {
    AtomicInteger blocks = new AtomicInteger();
    subscriptions.add(MirrorGuard.onBlocked((PlayerRef p, EntityDamageByEntityEvent hit) -> blocks.incrementAndGet()));
    FakeProjectile stray = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, 62D, 2.5D)));

    MirrorGuard.notifyBlocked(player, new EntityDamageByEntityEvent(player, stray, stray, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));

    assertThat(blocks).hasValue(0);
  }

  @Test
  void bashListenersHearTheirSources() {
    FakeLiving target = zombieAt(0.5D, 2.5D);
    List<BashLanded> heard = new ArrayList<>();
    AtomicInteger anyBash = new AtomicInteger();
    AtomicInteger aegisBash = new AtomicInteger();
    subscriptions.add(BashLanded.listen(heard::add));
    subscriptions.add(BlockingBash.onBash((PlayerRef p, LivingRef t) -> anyBash.incrementAndGet()));
    subscriptions.add(TemperedAegis.onBash((PlayerRef p, LivingRef t) -> aegisBash.incrementAndGet()));

    BashLanded.post(player, target, BashLanded.Source.BULWARK_BASH);
    BashLanded.post(player, target, BashLanded.Source.TEMPERED_AEGIS);

    assertThat(heard).extracting(BashLanded::source)
        .containsExactly(BashLanded.Source.BULWARK_BASH, BashLanded.Source.TEMPERED_AEGIS);
    assertThat(anyBash).hasValue(2);
    assertThat(aegisBash).hasValue(1);
  }

  @Test
  void temperedAegisBashPostsItsLandingAndYieldsWhileAskedTo() {
    mutate();
    learnUpgrade(TemperedAegis.class, 1);
    AtomicInteger bashes = new AtomicInteger();
    subscriptions.add(TemperedAegis.onBash((PlayerRef p, LivingRef t) -> bashes.incrementAndGet()));
    zombieAt(0.5D, 1.5D);
    AtomicBoolean yielding = new AtomicBoolean(true);
    TemperedAegis.yieldBash(OWNER, (PlayerRef p) -> yielding.get());
    player.setBlocking(true);
    player.setSprinting(true);
    player.setOnGround(false);

    sprintJump();
    assertThat(bashes).hasValue(0);

    yielding.set(false);
    sprintJump();
    assertThat(bashes).hasValue(1);
  }

  @Test
  void temperedAegisLeavesTheAxeDisableWhileARestoreYieldHolds() {
    mutate();
    learnUpgrade(TemperedAegis.class, 1);
    TemperedAegis.yieldRestore(OWNER, (PlayerRef p) -> true);
    FakeLiving attacker = zombieAt(0.5D, 2.5D);
    attacker.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));
    player.setBlocking(true);

    melee(attacker, 6D);
    player.setCooldown(SHIELD, 100);
    platform.scheduler().advance(3);

    assertThat(player.cooldownTicks(SHIELD)).isEqualTo(100);
  }

  @Test
  void aRepairMultiplierScalesWhatABlockedHitGivesBack() {
    mutate();
    TemperedAegis aegis = learnUpgrade(TemperedAegis.class, 1);
    subscriptions.add(TemperedAegis.repairMultiplier((PlayerRef p, LivingRef attacker) -> 2D));
    ItemRef shield = player.inventory().offHand();
    shield.setDamage(100);
    player.inventory().setOffHand(shield);
    player.setBlocking(true);
    int wear = aegis.getShieldRepair(1) + 1;

    melee(zombieAt(0.5D, 2.5D), 6D);
    adapt.post(new PlayerItemDamageEvent(player, player.inventory().offHand(), wear, wear));
    platform.scheduler().advance(2);

    assertThat(player.inventory().offHand().damage()).isEqualTo(100 - (2 * aegis.getShieldRepair(1)));
  }

  @Test
  void temperedAegisRepairsForAHitAnotherAbilityBlocked() {
    mutate();
    TemperedAegis aegis = learnUpgrade(TemperedAegis.class, 1);
    ItemRef shield = player.inventory().offHand();
    shield.setDamage(100);
    player.inventory().setOffHand(shield);

    aegis.blocked(player, unposted(zombieAt(0.5D, 2.5D), 6D));
    platform.scheduler().advance(2);

    assertThat(player.inventory().offHand().damage()).isEqualTo(100 - aegis.getShieldRepair(1));
  }

  @Test
  void livingWallTellsWallListenersAndShowsItsSpanAndReduction() {
    mutate();
    LivingWall wall = learnUpgrade(LivingWall.class, 1);
    List<List<BlockRef>> planted = new ArrayList<>();
    List<Boolean> lifted = new ArrayList<>();
    subscriptions.add(LivingWall.onWall(new LivingWall.WallListener() {
      @Override
      public void planted(PlayerRef owner, List<BlockRef> glass) {
        planted.add(glass);
      }

      @Override
      public void lifted(PlayerRef owner, boolean pickedUp) {
        lifted.add(pickedUp);
      }
    }));

    plantWall();

    LivingWall.Span span = wall.span(player.uuid());
    assertThat(span).isNotNull();
    assertThat(planted).hasSize(1);
    assertThat(planted.get(0)).isEqualTo(span.blocks());
    assertThat(wall.reduction(player, player.location().add(0, 0, -1D))).isEqualTo(wall.getDamageReduction(1));
    assertThat(wall.reduction(player, player.location().add(0, 0, 8D))).isZero();

    pickUp(span.blocks().get(0));
    assertThat(lifted).containsExactly(true);
    assertThat(wall.span(player.uuid())).isNull();
  }

  @Test
  void reduceCooldownCutsTheNextPlantCooldownOnlyUpToItsShare() {
    mutate();
    LivingWall wall = learnUpgrade(LivingWall.class, 1);
    plantWall();
    pickUp(wall.span(player.uuid()).blocks().get(0));
    platform.scheduler().advance(2);
    player.inventory().setOffHand(FakeItem.tool("shield", 336));

    wall.reduceCooldown(player, Long.MAX_VALUE / 4L, 0.5D);
    plantWall();
    assertThat(wall.span(player.uuid())).isNull();

    wall.reduceCooldown(player, Long.MAX_VALUE / 4L, 1D);
    plantWall();
    assertThat(wall.span(player.uuid())).isNotNull();
  }

  @Test
  void aPlantHandlerReplacesTheGlassWallAndLivingWallStillCoolsDown() {
    mutate();
    LivingWall wall = learnUpgrade(LivingWall.class, 1);
    AtomicInteger built = new AtomicInteger();
    LivingWall.onPlant(OWNER, (PlayerRef p, Loc origin, Vec3 facing, int level) -> built.incrementAndGet() > 0);

    plantWall();
    assertThat(built).hasValue(1);
    assertThat(wall.span(player.uuid())).isNull();

    LivingWall.onPlant(OWNER, null);
    plantWall();
    assertThat(wall.span(player.uuid())).isNull();
  }

  @Test
  void aPlantShaperRaisesItsOwnCellsAndCanReturnTheShield() {
    mutate();
    LivingWall wall = learnUpgrade(LivingWall.class, 1);
    BlockRef stone = platform.world().blockAt(3, 61, 3);
    BlockRef refused = platform.world().blockAt(4, 61, 3);
    BlockRef glass = platform.world().blockAt(5, 61, 3);
    subscriptions.add(LivingWall.shapePlant((PlayerRef p, int level) -> new LivingWall.Plan(List.of(stone, refused, glass),
        Map.of(stone, Id.minecraft("stone"), refused, Id.minecraft("sand")), 100, true)));

    plantWall();

    LivingWall.Span span = wall.span(player.uuid());
    assertThat(span).isNotNull();
    assertThat(span.blocks()).hasSize(2);
    assertThat(stone.type()).isEqualTo(Id.minecraft("stone"));
    assertThat(refused.type().isAir()).isTrue();
    assertThat(glass.type()).isEqualTo(Id.minecraft("tinted_glass"));
    assertThat(player.inventory().offHand().type()).isEqualTo(SHIELD);
    assertThat(player.inventory().offHand().damage()).isPositive();

    assertThat(wall.openCell(player.uuid(), stone)).isTrue();
    platform.scheduler().advance(1);
    assertThat(stone.type().isAir()).isTrue();
    assertThat(wall.openCell(player.uuid(), stone)).isFalse();
    assertThat(wall.span(player.uuid()).blocks()).hasSize(1);

    pickUp(glass);
    platform.scheduler().advance(1);
    assertThat(glass.type().isAir()).isTrue();
    assertThat(wall.span(player.uuid())).isNull();
    assertThat(player.inventory().offHand().type()).isEqualTo(SHIELD);
  }

  @Test
  void aShapeProviderBuildsTheWallOfOneBlockAndStoresTheShield() {
    mutate();
    LivingWall wall = learnUpgrade(LivingWall.class, 1);
    BlockRef left = platform.world().blockAt(2, 61, 4);
    BlockRef right = platform.world().blockAt(3, 61, 4);
    Subscription provider = LivingWall.shapeProvider("test", (PlayerRef p) -> new LivingWall.Shape(List.of(left, right),
        Id.minecraft("dirt")));
    subscriptions.add(provider);

    plantWall();

    assertThat(left.type()).isEqualTo(Id.minecraft("dirt"));
    assertThat(right.type()).isEqualTo(Id.minecraft("dirt"));
    assertThat(player.inventory().offHand().isEmpty()).isTrue();
    assertThat(wall.openCell(player.uuid(), platform.world().blockAt(9, 61, 9))).isFalse();
    pickUp(left);
    platform.scheduler().advance(1);
    assertThat(left.type().isAir()).isTrue();
    assertThat(player.inventory().offHand().type()).isEqualTo(SHIELD);
  }

  @Test
  void aCancelledShaperLeavesTheGlassWall() {
    mutate();
    LivingWall wall = learnUpgrade(LivingWall.class, 1);
    BlockRef cell = platform.world().blockAt(3, 61, 3);
    Subscription shaper = LivingWall.shapePlant((PlayerRef p, int level) -> new LivingWall.Plan(List.of(cell),
        Map.of(), 0, false));
    shaper.cancel();

    plantWall();

    assertThat(cell.type().isAir()).isTrue();
    assertThat(wall.span(player.uuid())).isNotNull();
    assertThat(wall.openCell(player.uuid(), wall.span(player.uuid()).blocks().get(0))).isFalse();
  }

  @Test
  void perfectGuardListenersHearAnOpenedWindowsGuard() {
    BlockingPerfectGuard guard = learnBase(BlockingPerfectGuard.class, 1);
    List<EntityDamageByEntityEvent> guarded = new ArrayList<>();
    subscriptions.add(BlockingPerfectGuard.onPerfectGuard((PlayerRef p, EntityDamageByEntityEvent hit) -> guarded.add(hit)));
    FakeLiving attacker = zombieAt(0.5D, 2.5D);

    EntityDamageByEntityEvent plain = melee(attacker, 6D);
    guard.openWindow(player, 1_000L);
    EntityDamageByEntityEvent opened = melee(attacker, 6D);

    assertThat(plain.isCancelled()).isFalse();
    assertThat(opened.isCancelled()).isTrue();
    assertThat(guarded).containsExactly(opened);
  }

  @Test
  void anExtendedWindowStillGuardsAfterTheNormalWindowCloses() throws InterruptedException {
    BlockingPerfectGuard guard = learnBase(BlockingPerfectGuard.class, 1);
    FakeLiving attacker = zombieAt(0.5D, 2.5D);
    long late = guard.getWindowMillis(1) + 60L;

    raiseShield();
    Thread.sleep(late);
    assertThat(melee(attacker, 6D).isCancelled()).isFalse();

    guard.extendWindow(player, 4D, 40);
    raiseShield();
    Thread.sleep(late);
    assertThat(melee(attacker, 6D).isCancelled()).isTrue();
  }

  @Test
  void bastionStanceHoldsOnlyWithItsLevelAndAHeldShield() {
    BlockingBastionStance stance = learnBase(BlockingBastionStance.class, 1);
    player.setBlocking(true);
    player.setSneaking(true);

    assertThat(stance.holds(player, 1)).isTrue();
    assertThat(stance.isBastionStance(player)).isTrue();
    assertThat(stance.holds(player, 0)).isFalse();

    player.inventory().setOffHand(FakeItem.of("air"));
    assertThat(stance.isBastionStance(player)).isFalse();
  }

  @Test
  void bulwarkBashPostsItsLandingAndItsCooldownFollowsTheRegisteredScales() {
    BlockingBulwarkBash bash = learnBase(BlockingBulwarkBash.class, 1);
    AtomicInteger landed = new AtomicInteger();
    subscriptions.add(BashLanded.listen((BashLanded b) -> landed.incrementAndGet()));
    FakeLiving target = zombieAt(0.5D, 1.5D);
    player.setSprinting(true);
    player.setOnGround(false);
    player.setFallDistance(0.5F);

    strike(target);
    strike(target);
    assertThat(landed).hasValue(1);

    BlockingBulwarkBash.scaleCooldown(OWNER, (PlayerRef p) -> 0D);
    strike(target);
    assertThat(landed).hasValue(2);
    assertThat(bash.getKnockback(3)).isGreaterThan(bash.getKnockback(1));
  }

  @Test
  void shovePushesAndSlowsAHarmableTargetAwayFromTheStriker() {
    BlockingBulwarkBash bash = learnBase(BlockingBulwarkBash.class, 1);
    FakeLiving target = zombieAt(0.5D, 2.5D);

    BlockingBulwarkBash.shove(bash, player, target, 3D, 20);

    assertThat(target.velocity().z()).isPositive();
    assertThat(target.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void inFrontFollowsTheShieldsFrontArc() {
    assertThat(BlockingShields.inFront(player, zombieAt(1.5D, 2.5D))).isTrue();
    assertThat(BlockingShields.inFront(player, zombieAt(0.5D, -2.5D))).isFalse();
  }

  @Test
  void aVirtualGuardBlocksAFrontalHitAndReportsTheBlocker() {
    BlockingBulwarkBash owner = learnBase(BlockingBulwarkBash.class, 1);
    EntityDamageByEntityEvent hit = unposted(zombieAt(0.5D, 2.5D), 5D);

    assertThat(BlockingShields.virtualGuard(owner, player, hit, 90D)).isTrue();

    assertThat(hit.damage()).isZero();
    assertThat(BlockingShields.blocker(owner, hit)).isSameAs(player);
    assertThat(player.inventory().offHand().damage()).isEqualTo(5);
  }

  @Test
  void aVirtualGuardRefusesAHitFromBehindAndAShieldOnCooldown() {
    BlockingBulwarkBash owner = learnBase(BlockingBulwarkBash.class, 1);

    assertThat(BlockingShields.virtualGuard(owner, player, unposted(zombieAt(0.5D, -2.5D), 5D), 90D)).isFalse();
    player.setCooldown(SHIELD, 100);
    assertThat(BlockingShields.virtualGuard(owner, player, unposted(zombieAt(0.5D, 2.5D), 5D), 90D)).isFalse();
  }

  @Test
  void blockAsRunsTheShieldChainForAnotherItem() {
    mutate();
    MirrorGuard guard = learnUpgrade(MirrorGuard.class, 1);
    AtomicInteger blocks = new AtomicInteger();
    subscriptions.add(MirrorGuard.onBlocked((PlayerRef p, EntityDamageByEntityEvent hit) -> blocks.incrementAndGet()));
    FakeItem trident = FakeItem.tool("trident", 250);
    player.inventory().setMainHand(trident);
    FakeLiving attacker = zombieAt(0.5D, 2.5D);
    EntityDamageByEntityEvent hit = unposted(attacker, 4D);

    assertThat(BlockingShields.blockAs(guard, player, hit, trident, System.currentTimeMillis())).isTrue();
    platform.scheduler().advance(3);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(player.inventory().mainHand().damage()).isEqualTo(4);
    assertThat(blocks).hasValue(1);
    assertThat(attacker.damageTaken()).isCloseTo(4D * guard.getReflectShare(1), within(1.0E-9D));
  }

  @Test
  void mirrorBlocksStaticReturnSendsTheShotBackAndTellsReflectListeners() {
    BlockingMirrorBlock owner = learnBase(BlockingMirrorBlock.class, 1);
    List<ProjectileRef> reflected = new ArrayList<>();
    BlockingMirror.onReflect(OWNER, (PlayerRef p, ProjectileRef shot) -> reflected.add(shot));
    FakeLiving shooter = zombieAt(0.5D, 8.5D);
    FakeProjectile arrow = arrowFrom(shooter);

    assertThat(BlockingMirrorBlock.reflect(owner, player, arrow, 1)).isTrue();
    platform.scheduler().advance(2);

    assertThat(arrow.shooter()).isSameAs(player);
    assertThat(BlockingMirror.reflected(arrow)).isTrue();
    assertThat(reflected).containsExactly(arrow);
    assertThat(player.inventory().offHand().damage()).isEqualTo(1);
    assertThat(BlockingMirrorBlock.reflect(owner, player, arrow, 1)).isFalse();
  }

  @Test
  void repairShieldItemRestoresTheGivenShieldOnly() {
    Adaptation<?> owner = learnBase(BlockingMirrorBlock.class, 1);
    FakeItem shield = FakeItem.tool("shield", 336);
    shield.setDamage(50);
    FakeItem sword = FakeItem.tool("iron_sword", 250);
    sword.setDamage(50);

    assertThat(BlockingTemper.repairShieldItem(owner, shield, 10)).isEqualTo(10);
    assertThat(shield.damage()).isEqualTo(40);
    assertThat(BlockingTemper.repairShieldItem(owner, sword, 10)).isZero();
    assertThat(sword.damage()).isEqualTo(50);
  }

  @Test
  void launchUnownedReplacesTheShotWithAnUncreditedReflectedCopy() {
    FakeProjectile arrow = arrowFrom(zombieAt(0.5D, 8.5D));
    Loc from = new Loc(platform.world(), 0.5D, 62.5D, 2D);

    ProjectileRef copy = ShieldReflect.launchUnowned(arrow, from, new Vec3(0, 0, 1D));

    assertThat(copy).isNotNull();
    assertThat(copy.shooter()).isNull();
    assertThat(copy.velocity().z()).isEqualTo(1D);
    assertThat(BlockingMirror.reflected(copy)).isTrue();
    assertThat(arrow.isValid()).isFalse();
    assertThat(ShieldReflect.launchUnowned(arrow, from, Vec3.UP)).isNull();
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("blocking", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("blocking"), registry.getSkill("stealth"), "Bulwark"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learnUpgrade(Class<A> type, int level) {
    A upgrade = upgrade(type);
    profile.getData().getSkillLine("blocking").setAdaptation(upgrade, level);
    return upgrade;
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type) {
    return SkillHost.of(registry.getSkill("blocking")).getUpgrades().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
  }

  private <A extends Adaptation<?>> A learnBase(Class<A> type, int level) {
    A adaptation = registry.getSkill("blocking").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("blocking").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void raiseShield() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, null, player.inventory().offHand(), null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void sprintJump() {
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0, 0.1D, 0.1D)));
  }

  private void strike(FakeLiving target) {
    adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, true, FinalDamage.IDENTITY));
  }

  private void plantWall() {
    player.setBlocking(true);
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(25);
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
  }

  private void pickUp(BlockRef block) {
    platform.scheduler().advance(11);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, null, player.inventory().mainHand(), block,
        BlockFace.NORTH, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private FakeLiving zombieAt(double x, double z) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return platform.world().add(zombie);
  }

  private FakeProjectile arrowFrom(FakeLiving shooter) {
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(platform.world(), 0.5D, 62.5D, 1.5D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0, 0, -2D));
    return arrow;
  }

  private EntityDamageByEntityEvent melee(FakeLiving attacker, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private EntityDamageByEntityEvent blockedMelee(FakeLiving attacker, double damage) {
    BlockedDamage blocked = (double base) -> base;
    return adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY, blocked));
  }

  private EntityDamageByEntityEvent unposted(FakeLiving attacker, double damage) {
    return new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        damage, false, FinalDamage.IDENTITY);
  }
}
