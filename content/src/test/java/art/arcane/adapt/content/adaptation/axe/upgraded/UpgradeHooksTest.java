package art.arcane.adapt.content.adaptation.axe.upgraded;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The hooks Sundering Cleave, Worldsplitter and Timberfall give the Axes pair abilities. */
class UpgradeHooksTest {
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id IRON_AXE = Id.minecraft("iron_axe");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();
  private final AtomicBoolean live = new AtomicBoolean(true);
  private final List<Runnable> cleanups = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Reaver", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_axe", 250));
    adapt = TestAdapt.start(platform, List.of(SkillAxes.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    live.set(false);
    subscriptions.forEach(Subscription::cancel);
    cleanups.forEach(Runnable::run);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void stacksResetAndRefreshFollowTheShred() {
    mutate();
    SunderingCleave cleave = learn(SunderingCleave.class, 1);
    FakeLiving target = zombie(0.5D, 2.5D);

    assertThat(cleave.shred(player, target, 2)).isTrue();
    assertThat(cleave.stacks(player, target)).isEqualTo(2);
    cleave.refresh(player, target);
    assertThat(cleave.stacks(player, target)).isEqualTo(2);

    cleave.reset(target);

    assertThat(cleave.stacks(player, target)).isZero();
    assertThat(target.attributeValue(Attributes.ARMOR)).isEqualTo(4D);
  }

  @Test
  void applyStacksBringsTheTargetUpToTheCountWithinTheCap() {
    mutate();
    SunderingCleave cleave = learn(SunderingCleave.class, 1);
    FakeLiving target = zombie(0.5D, 2.5D);

    assertThat(cleave.applyStacks(player, target, 99, 40L)).isTrue();

    assertThat(cleave.stacks(player, target)).isEqualTo(cleave.getMaxStacks(1));
    platform.scheduler().advance(41);
    assertThat(cleave.stacks(player, target)).isZero();
  }

  @Test
  void shredAtUsesTheFallbackValuesWithoutTheUpgrade() {
    mutate();
    SunderingCleave cleave = upgrade(SunderingCleave.class);
    FakeLiving target = zombie(0.5D, 2.5D);

    assertThat(cleave.shredAt(player, target, 5, 1D, 2)).isTrue();

    assertThat(cleave.stacks(player, target)).isEqualTo(2);
    assertThat(target.attributeValue(Attributes.ARMOR)).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void onCleaveHearsEverySwingWithItsArcAndOnShredHearsTheStacks() {
    mutate();
    SunderingCleave cleave = learn(SunderingCleave.class, 1);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving bystander = zombie(1.0D, 3.0D);
    List<SunderingCleave.Cleave> swings = new ArrayList<>();
    List<Integer> afters = new ArrayList<>();
    subscriptions.add(SunderingCleave.onCleave((PlayerRef attacker, SunderingCleave.Cleave swing) -> swings.add(swing)));
    subscriptions.add(SunderingCleave.onShred((PlayerRef attacker, LivingRef target, int before, int after, int cap,
                                               double armor) -> afters.add(after)));

    hit(primary, 10D);
    platform.scheduler().advance(4);

    assertThat(swings).hasSize(1);
    assertThat(swings.get(0).primary()).isSameAs(primary);
    assertThat(swings.get(0).arcTargets()).containsExactly(bystander);
    assertThat(swings.get(0).arcDamage()).isCloseTo(10D * cleave.getDamageShare(1), within(1.0E-9D));
    assertThat(afters).containsExactly(1, 1);
  }

  @Test
  void suppressArcSkipsTheArcForThisTickOnly() {
    mutate();
    learn(SunderingCleave.class, 1);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving bystander = zombie(1.0D, 3.0D);
    SunderingCleave cleave = upgrade(SunderingCleave.class);

    cleave.suppressArc(player);
    hit(primary, 10D);
    platform.scheduler().advance(4);

    assertThat(bystander.damageTaken()).isZero();
    hit(primary, 10D);
    platform.scheduler().advance(4);
    assertThat(bystander.damageTaken()).isPositive();
  }

  @Test
  void cleaveStrikesTheArcForAHitNotMadeWithAnAxe() {
    mutate();
    SunderingCleave cleave = upgrade(SunderingCleave.class);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving bystander = zombie(1.0D, 3.0D);

    int struck = cleave.cleave(player, primary, 10D, 1, 0.5D, 4);
    platform.scheduler().advance(4);

    assertThat(struck).isEqualTo(1);
    assertThat(bystander.damageTaken()).isCloseTo(5D, within(1.0E-9D));
    assertThat(cleave.stacks(player, primary)).isEqualTo(1);
  }

  @Test
  void sweepStrikesAFullTurnAroundThePrimary() {
    mutate();
    SunderingCleave cleave = learn(SunderingCleave.class, 1);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving behind = zombie(0.5D, -1.5D);

    int struck = cleave.sweep(player, primary, 10D, 5D, 180D, 0.4D, (LivingRef target) -> 2);
    platform.scheduler().advance(4);

    assertThat(struck).isEqualTo(1);
    assertThat(behind.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(cleave.stacks(player, behind)).isEqualTo(2);
  }

  @Test
  void ignoresPassiveFollowsThePreference() {
    mutate();
    SunderingCleave cleave = learn(SunderingCleave.class, 1);

    assertThat(cleave.ignoresPassive(player)).isFalse();
  }

  @Test
  void worldsplitterReportsTheThrowTheHitsTheLandingAndTheReturn() {
    mutate();
    learn(Worldsplitter.class, 1);
    FakeLiving struck = zombie(0.5D, 12.5D);
    FakeLiving near = zombie(0.5D, 3.5D);
    List<UUID> thrown = new ArrayList<>();
    List<Worldsplitter.Phase> phases = new ArrayList<>();
    List<Loc> landings = new ArrayList<>();
    List<List<LivingRef>> returns = new ArrayList<>();
    subscriptions.add(Worldsplitter.onThrown(Id.adapt("test/thrown"),
        (PlayerRef p, UUID axe, art.arcane.adapt.platform.value.Vec3 direction, int slot) -> thrown.add(axe)));
    subscriptions.add(Worldsplitter.onHit((PlayerRef owner, LivingRef target, Worldsplitter.Phase phase, boolean killed) ->
        phases.add(phase)));
    subscriptions.add(Worldsplitter.onImpact(new Worldsplitter.ThrowListener() {
      @Override
      public void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
        landings.add(impact);
      }

      @Override
      public void returned(PlayerRef owner, List<LivingRef> passed) {
        returns.add(passed);
      }
    }));

    ProjectileRef axe = throwAxe();
    axe.teleport(new Loc(world, 0.5D, 61D, 12.5D), TeleportCause.PLUGIN);
    adapt.post(new ProjectileHitEvent(axe, struck, null, null));
    platform.scheduler().advance(6);

    assertThat(thrown).containsExactly(axe.uuid());
    assertThat(phases).contains(Worldsplitter.Phase.OUTBOUND, Worldsplitter.Phase.SMASH, Worldsplitter.Phase.RETURN);
    assertThat(landings).hasSize(1);
    assertThat(returns).hasSize(1);
    assertThat(returns.get(0)).contains(near);
  }

  @Test
  void shapeSmashCanShrinkTheSmashToNothing() {
    mutate();
    learn(Worldsplitter.class, 1);
    FakeLiving bystander = zombie(0.5D, 2.5D);
    Worldsplitter.shapeSmash(Id.adapt("test/shape"), (PlayerRef thrower, UUID axe, Worldsplitter.Smash smash) ->
        live.get() ? new Worldsplitter.Smash(0D, 0D, 0.01D) : smash);

    ProjectileRef axe = throwAxe();
    adapt.post(new ProjectileHitEvent(axe, null, world.blockAt(0, 60, 1), BlockFace.UP));
    platform.scheduler().advance(6);

    assertThat(bystander.damageTaken()).isZero();
  }

  @Test
  void extraReturnTargetsAreStruckOnTheWayBack() {
    mutate();
    learn(Worldsplitter.class, 1);
    FakeLiving aside = zombie(6.5D, 4.5D);
    subscriptions.add(Worldsplitter.extraReturnTargets((PlayerRef owner, List<LivingRef> path) -> List.of(aside)));

    ProjectileRef axe = throwAxe();
    axe.teleport(new Loc(world, 0.5D, 61D, 12.5D), TeleportCause.PLUGIN);
    adapt.post(new ProjectileHitEvent(axe, null, world.blockAt(0, 60, 12), BlockFace.UP));
    platform.scheduler().advance(6);

    assertThat(aside.damageTaken()).isPositive();
  }

  @Test
  void clearCooldownLetsTheNextThrowGoAtOnce() {
    mutate();
    Worldsplitter splitter = learn(Worldsplitter.class, 1);
    throwAxe();
    assertThat(player.cooldownTicks(IRON_AXE)).isPositive();

    splitter.clearCooldown(player);

    assertThat(player.cooldownTicks(IRON_AXE)).isZero();
  }

  @Test
  void worldsplitterNumbersArePublic() {
    mutate();
    Worldsplitter splitter = learn(Worldsplitter.class, 2);

    assertThat(splitter.getDamageMultiplier(2)).isGreaterThan(splitter.getDamageMultiplier(1));
    assertThat(splitter.getSmashRadius(2)).isGreaterThan(splitter.getSmashRadius(1));
    assertThat(splitter.getSmashDamage(2)).isGreaterThan(splitter.getSmashDamage(1));
  }

  @Test
  void treeScansANaturalTreeAndDeliverFellsIt() {
    mutate();
    learn(Timberfall.class, 1);
    plantTree();

    Timberfall.Tree tree = Timberfall.tree(player, world.blockAt(3, 61, 3), 32);

    assertThat(tree).isNotNull();
    assertThat(tree.logs()).hasSize(6);
    assertThat(tree.leaves()).isNotEmpty();
    Timberfall.deliver(player, tree);
    platform.scheduler().advance(10);
    assertThat(world.blockAt(3, 64, 3).type()).isNotEqualTo(OAK_LOG);
  }

  @Test
  void onFelledHearsATimberfallFell() {
    mutate();
    learn(Timberfall.class, 1);
    plantTree();
    AtomicInteger logs = new AtomicInteger();
    AxeFelling.onFelled(Id.adapt("test/felled"), (PlayerRef p, Adaptation<?> by, BlockRef base, List<BlockRef> natural) -> {
      if (live.get() && by instanceof Timberfall) {
        logs.addAndGet(natural.size());
      }
    });
    player.setSneaking(true);

    adapt.post(new BlockBreakEvent(player, world.blockAt(3, 61, 3), true, 0));
    world.set(3, 61, 3, "air");
    platform.scheduler().advance(10);

    assertThat(logs.get()).isEqualTo(5);
  }

  @Test
  void steerTurnsAFlyingAxeTowardItsTarget() {
    mutate();
    learn(Worldsplitter.class, 1);
    FakeLiving aside = zombie(8.5D, 6.5D);
    Id key = Id.adapt("test/steer");
    AxeThrow.steer(key, new AxeThrow.Steer() {
      @Override
      public EntityRef target(PlayerRef thrower, UUID axe) {
        return aside;
      }

      @Override
      public double degreesPerTick(PlayerRef thrower) {
        return 10D;
      }
    });
    cleanups.add(() -> AxeThrow.steer(key, null));

    ProjectileRef axe = throwAxe();
    Vec3 toward = aside.location().position().add(0D, aside.height() * 0.5D, 0D).subtract(axe.location().position());
    double before = angle(axe.velocity(), toward);
    double speed = axe.velocity().length();
    platform.scheduler().advance(1);

    assertThat(angle(axe.velocity(), toward)).isLessThan(before);
    assertThat(before - angle(axe.velocity(), toward)).isLessThanOrEqualTo(10.0001D);
    assertThat(axe.velocity().length()).isCloseTo(speed, within(1.0E-6D));
  }

  @Test
  void contributePiercePassesThroughTheFirstCreatures() {
    mutate();
    learn(Worldsplitter.class, 1);
    FakeLiving first = zombie(0.5D, 6.5D);
    FakeLiving second = zombie(0.5D, 9.5D);
    subscriptions.add(Worldsplitter.contributePierce(Id.adapt("test/pierce"), (PlayerRef p) -> live.get() ? 1 : 0));

    ProjectileRef axe = throwAxe();
    ProjectileHitEvent through = adapt.post(new ProjectileHitEvent(axe, first, null, null));
    platform.scheduler().advance(2);

    assertThat(through.isCancelled()).isTrue();
    assertThat(first.damageTaken()).isPositive();
    assertThat(AxesKit.inFlight(player)).isTrue();
    assertThat(adapt.post(new ProjectileHitEvent(axe, first, null, null)).isCancelled()).isTrue();

    ProjectileHitEvent stop = adapt.post(new ProjectileHitEvent(axe, second, null, null));
    platform.scheduler().advance(6);

    assertThat(stop.isCancelled()).isFalse();
    assertThat(second.damageTaken()).isPositive();
    assertThat(AxesKit.inFlight(player)).isFalse();
  }

  @Test
  void throwSpareFliesAndCrumblesWithoutTouchingTheInventory() {
    mutate();
    Worldsplitter splitter = learn(Worldsplitter.class, 1);
    FakeLiving struck = zombie(0.5D, 12.5D);
    ItemRef held = FakeItem.tool("iron_axe", 250);
    player.holding(held);

    assertThat(splitter.throwing.throwSpare(player, FakeItem.tool("iron_axe", 250), 0.5D)).isTrue();
    ProjectileRef spare = flying();
    UUID id = spare.uuid();
    assertThat(AxeThrow.smashScale(id)).isEqualTo(0.5D);
    spare.teleport(new Loc(world, 0.5D, 61D, 12.5D), TeleportCause.PLUGIN);
    adapt.post(new ProjectileHitEvent(spare, struck, null, null));
    platform.scheduler().advance(8);

    assertThat(struck.damageTaken()).isPositive();
    assertThat(player.inventory().mainHand()).isSameAs(held);
    assertThat(axeCount()).isEqualTo(1);
    assertThat(drops()).isEmpty();
    assertThat(AxeThrow.smashScale(id)).isEqualTo(1D);
    assertThat(AxesKit.inFlight(player)).isFalse();
  }

  @Test
  void throwFromLaunchesTheSlotAxeAndReturnsItThere() {
    mutate();
    Worldsplitter splitter = learn(Worldsplitter.class, 1);
    player.holding(FakeItem.of("stick"));
    player.inventory().setItem(3, FakeItem.tool("iron_axe", 250));

    assertThat(splitter.throwing.throwFrom(player, 3, new Vec3(0D, 0D, 1D), true)).isTrue();
    ProjectileRef axe = flying();
    assertThat(player.inventory().item(3).isEmpty()).isTrue();
    assertThat(player.cooldownTicks(IRON_AXE)).isZero();
    adapt.post(new ProjectileHitEvent(axe, null, world.blockAt(0, 60, 4), BlockFace.UP));
    platform.scheduler().advance(6);

    assertThat(player.inventory().item(3).type()).isEqualTo(IRON_AXE);
    assertThat(player.inventory().mainHand().type()).isEqualTo(Id.minecraft("stick"));
  }

  @Test
  void throwFromRefusesASlotWithoutAnAxe() {
    mutate();
    Worldsplitter splitter = learn(Worldsplitter.class, 1);
    player.inventory().setItem(3, FakeItem.of("stick"));

    assertThat(splitter.throwing.throwFrom(player, 3, new Vec3(0D, 0D, 1D), true)).isFalse();
  }

  @Test
  void throwItemThrowsAPickaxeAndReportsTheBlockItStruck() {
    mutate();
    Worldsplitter splitter = learn(Worldsplitter.class, 1);
    FakeLiving bystander = zombie(0.5D, 4.5D);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    List<AxeThrow.ItemHit> hits = new ArrayList<>();

    assertThat(splitter.throwing.throwItem(player, FakeItem.tool("iron_pickaxe", 250),
        new AxeThrow.Toss(1_000L, 4D, 2D, true, 2, 40), (PlayerRef p, AxeThrow.ItemHit hit) -> hits.add(hit))).isTrue();
    ProjectileRef pick = flying();
    assertThat(player.inventory().mainHand().isEmpty()).isTrue();
    adapt.post(new ProjectileHitEvent(pick, null, world.blockAt(0, 60, 4), BlockFace.UP));
    platform.scheduler().advance(6);

    assertThat(hits).hasSize(1);
    assertThat(hits.get(0).block()).isEqualTo(world.blockAt(0, 60, 4));
    assertThat(hits.get(0).entity()).isNull();
    assertThat(bystander.damageTaken()).isZero();
    assertThat(player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_pickaxe"));
    assertThat(player.cooldownTicks(Id.minecraft("iron_pickaxe"))).isPositive();
  }

  @Test
  void throwItemDamagesACreatureThenReportsIt() {
    mutate();
    Worldsplitter splitter = learn(Worldsplitter.class, 1);
    FakeLiving struck = zombie(0.5D, 6.5D);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    List<AxeThrow.ItemHit> hits = new ArrayList<>();

    splitter.throwing.throwItem(player, FakeItem.tool("iron_pickaxe", 250), new AxeThrow.Toss(0L, 4D, 2D, true, 2, 40),
        (PlayerRef p, AxeThrow.ItemHit hit) -> hits.add(hit));
    adapt.post(new ProjectileHitEvent(flying(), struck, null, null));
    platform.scheduler().advance(6);

    assertThat(struck.damageTaken()).isEqualTo(4D);
    assertThat(hits).hasSize(1);
    assertThat(hits.get(0).entity()).isSameAs(struck);
  }

  @Test
  void onImpactRelaysTheSameThrowOnUntilNoHandlerTakesIt() {
    mutate();
    learn(Worldsplitter.class, 1);
    FakeLiving first = zombie(0.5D, 8.5D);
    AtomicInteger relays = new AtomicInteger();
    Id key = Id.adapt("test/relay");
    AxeThrow.onImpact(key, (PlayerRef owner, EntityRef axe, ItemRef item, Loc at, LivingRef hit) ->
        relays.getAndIncrement() == 0 ? new AxeThrow.Relay(at.add(0D, 1D, 0D), new Vec3(1D, 0D, 0D), 20) : null);
    cleanups.add(() -> AxeThrow.onImpact(key, null));

    ProjectileRef axe = throwAxe();
    adapt.post(new ProjectileHitEvent(axe, first, null, null));
    platform.scheduler().advance(2);

    ProjectileRef relayed = flying();
    assertThat(relayed.uuid()).isNotEqualTo(axe.uuid());
    assertThat(player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(AxesKit.inFlight(player)).isTrue();

    adapt.post(new ProjectileHitEvent(relayed, null, world.blockAt(0, 60, 9), BlockFace.UP));
    platform.scheduler().advance(6);

    assertThat(player.inventory().mainHand().type()).isEqualTo(IRON_AXE);
    assertThat(axeCount()).isEqualTo(1);
    assertThat(drops()).isEmpty();
  }

  @Test
  void onReturnReportsTheDirectAndTheSmashVictims() {
    mutate();
    learn(Worldsplitter.class, 1);
    FakeLiving struck = zombie(0.5D, 12.5D);
    FakeLiving near = zombie(1.5D, 12.5D);
    List<AxeThrow.ReturnStart> starts = new ArrayList<>();
    Id key = Id.adapt("test/return");
    AxeThrow.onReturn(key, (PlayerRef owner, AxeThrow.ReturnStart start) -> starts.add(start));
    cleanups.add(() -> AxeThrow.onReturn(key, null));

    ProjectileRef axe = throwAxe();
    axe.teleport(new Loc(world, 0.5D, 61D, 12.5D), TeleportCause.PLUGIN);
    adapt.post(new ProjectileHitEvent(axe, struck, null, null));
    platform.scheduler().advance(25);

    assertThat(starts).hasSize(1);
    assertThat(starts.get(0).projectile()).isEqualTo(axe.uuid());
    assertThat(starts.get(0).struck()).contains(struck, near);
  }

  @Test
  void displayFlightStrikesTheTargetWithoutAnItemLeavingTheHand() {
    mutate();
    Worldsplitter splitter = learn(Worldsplitter.class, 1);
    FakeLiving target = zombie(0.5D, 6.5D);
    ItemRef sword = FakeItem.tool("iron_sword", 250);
    player.holding(sword);
    List<LivingRef> hits = new ArrayList<>();

    AxeThrow.displayFlight(splitter, player, sword, target, 2D, hits::add);
    platform.scheduler().advance(12);

    assertThat(hits).containsExactly(target);
    assertThat(player.inventory().mainHand()).isSameAs(sword);
    assertThat(drops()).isEmpty();
  }

  @Test
  void displayFlightStopsAtAWall() {
    mutate();
    Worldsplitter splitter = learn(Worldsplitter.class, 1);
    FakeLiving target = zombie(0.5D, 6.5D);
    for (int x = -2; x <= 2; x++) {
      for (int y = 60; y <= 64; y++) {
        world.set(x, y, 3, "stone");
      }
    }
    List<LivingRef> hits = new ArrayList<>();

    AxeThrow.displayFlight(splitter, player, FakeItem.tool("iron_sword", 250), target, 2D, hits::add);
    platform.scheduler().advance(20);

    assertThat(hits).isEmpty();
  }

  @Test
  void fellSendsEveryDropToTheSink() {
    mutate();
    Timberfall timberfall = learn(Timberfall.class, 1);
    plantTree();
    List<ItemRef> caught = new ArrayList<>();

    assertThat(timberfall.fell(player, world.blockAt(3, 61, 3), caught::addAll)).isTrue();
    platform.scheduler().advance(12);

    assertThat(world.blockAt(3, 64, 3).type()).isNotEqualTo(OAK_LOG);
    assertThat(caught).anyMatch((ItemRef item) -> item.type().equals(OAK_LOG));
    assertThat(player.inventory().contains(OAK_LOG, 1)).isFalse();
    assertThat(drops()).isEmpty();
  }

  @Test
  void fellRefusesAPlacedLog() {
    mutate();
    Timberfall timberfall = learn(Timberfall.class, 1);

    assertThat(timberfall.fell(player, world.blockAt(9, 61, 9), (List<ItemRef> drops) -> { })).isFalse();
  }

  @Test
  void onFellTakesTheLogsSoTheyDropNothing() {
    mutate();
    learn(Timberfall.class, 1);
    plantTree();
    AtomicInteger taken = new AtomicInteger();
    Id key = Id.adapt("test/take");
    Timberfall.onFell(key, (PlayerRef p, BlockRef origin, Set<BlockRef> logs) -> {
      taken.set(logs.size());
      return true;
    });
    cleanups.add(() -> Timberfall.onFell(key, null));
    player.setSneaking(true);

    adapt.post(new BlockBreakEvent(player, world.blockAt(3, 61, 3), true, 0));
    world.set(3, 61, 3, "air");
    platform.scheduler().advance(12);

    assertThat(taken.get()).isEqualTo(5);
    assertThat(world.blockAt(3, 64, 3).type()).isNotEqualTo(OAK_LOG);
    assertThat(player.inventory().contains(OAK_LOG, 1)).isFalse();
    assertThat(drops()).noneMatch((FakeItemEntity item) -> item.item().type().equals(OAK_LOG));
  }

  private ProjectileRef flying() {
    for (EntityRef entity : world.entities()) {
      if (entity instanceof ProjectileRef projectile && projectile.isValid() && SNOWBALL.equals(projectile.type())) {
        return projectile;
      }
    }
    throw new AssertionError("Nothing is flying");
  }

  private List<FakeItemEntity> drops() {
    return world.items().stream().filter(FakeItemEntity::isValid).toList();
  }

  private int axeCount() {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && IRON_AXE.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  private static double angle(Vec3 a, Vec3 b) {
    return Math.toDegrees(Math.acos(Math.max(-1D, Math.min(1D, a.normalize().dot(b.normalize())))));
  }

  private ProjectileRef throwAxe() {
    ItemRef held = FakeItem.tool("iron_axe", 250);
    player.holding(held);
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
    for (EntityRef entity : world.entities()) {
      if (entity instanceof ProjectileRef projectile && SNOWBALL.equals(projectile.type())) {
        return projectile;
      }
    }
    throw new AssertionError("No axe was thrown");
  }

  private void plantTree() {
    for (int y = 61; y <= 66; y++) {
      world.set(3, y, 3, "oak_log");
    }
    for (int x = 2; x <= 4; x++) {
      for (int z = 2; z <= 4; z++) {
        world.set(x, 67, z, "oak_leaves");
        if (x != 3 || z != 3) {
          world.set(x, 66, z, "oak_leaves");
        }
      }
    }
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("axes", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("axes"), registry.getSkill("stealth"), "Reaver"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type) {
    return SkillHost.of(registry.getSkill("axes")).getUpgrades().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = upgrade(type);
    profile.getData().getSkillLine("axes").setAdaptation(upgrade, level);
    return upgrade;
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.trait(EntityTrait.ZOMBIE);
    zombie.setAttributeBase(Attributes.ARMOR, 4D);
    return zombie;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
