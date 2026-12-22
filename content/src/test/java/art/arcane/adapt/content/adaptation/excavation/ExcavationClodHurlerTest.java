package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.AdaptCore;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.api.input.Subscription;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class ExcavationClodHurlerTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final String PROBE_ROUTE = ExcavationClodHurlerTest.class.getName();
  private static final Id EXTRA = Id.adapt("test/extra_clods");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Digger", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_shovel", 250));
    adapt = TestAdapt.start(platform, List.of(SkillExcavation.class));
    profile = adapt.join(player);
    hurler = adaptation();
  }

  @AfterEach
  void stop() {
    ExcavationClods.route(PROBE_ROUTE, (ExcavationClods.Strike ignored) -> {
    });
    ExcavationClodHurler.contributeTargets(EXTRA, (PlayerRef owner) -> 0);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void shovelDamageFollowsTierAndSharpness() {
    assertThat(ExcavationClodHurler.shovelDamage(Id.minecraft("wooden_shovel"), 0)).isEqualTo(2.5D);
    assertThat(ExcavationClodHurler.shovelDamage(Id.minecraft("stone_shovel"), 0)).isEqualTo(3.5D);
    assertThat(ExcavationClodHurler.shovelDamage(Id.minecraft("iron_shovel"), 0)).isEqualTo(4.5D);
    assertThat(ExcavationClodHurler.shovelDamage(Id.minecraft("diamond_shovel"), 0)).isEqualTo(5.5D);
    assertThat(ExcavationClodHurler.shovelDamage(Id.minecraft("netherite_shovel"), 0)).isEqualTo(6.5D);
    assertThat(ExcavationClodHurler.shovelDamage(Id.minecraft("netherite_shovel"), 5)).isEqualTo(9.5D);
  }

  @Test
  void heavierSoftBlocksHitHarder() {
    double clay = ExcavationClodHurler.heft(Id.minecraft("clay"));
    double gravel = ExcavationClodHurler.heft(Id.minecraft("gravel"));
    double dirt = ExcavationClodHurler.heft(DIRT);
    double sand = ExcavationClodHurler.heft(Id.minecraft("sand"));
    double snow = ExcavationClodHurler.heft(Id.minecraft("snow_block"));

    assertThat(clay).isGreaterThan(gravel);
    assertThat(gravel).isGreaterThan(dirt);
    assertThat(dirt).isGreaterThan(sand);
    assertThat(sand).isGreaterThan(snow);
    for (String path : List.of("clay", "dirt", "coarse_dirt", "rooted_dirt", "farmland", "grass_block", "dirt_path",
        "gravel", "mycelium", "podzol", "sand", "red_sand", "soul_sand", "soul_soil", "snow", "snow_block", "mud",
        "muddy_mangrove_roots")) {
      assertThat(ExcavationBlocks.isShovelable(Id.minecraft(path))).isTrue();
      assertThat(ExcavationClodHurler.heft(Id.minecraft(path))).isBetween(0.4D, 1.25D);
    }
  }

  @Test
  void damageRisesWithDistanceToTheSweetSpotThenHolds() {
    ExcavationClodHurler.Config config = new ExcavationClodHurler.Config();

    assertThat(ExcavationClodHurler.distanceFactor(0D, config)).isEqualTo(0.6D);
    assertThat(ExcavationClodHurler.distanceFactor(4D, config)).isCloseTo(0.8D, within(1.0E-9D));
    assertThat(ExcavationClodHurler.distanceFactor(8D, config)).isEqualTo(1.0D);
    assertThat(ExcavationClodHurler.distanceFactor(20D, config)).isEqualTo(1.0D);
    assertThat(ExcavationClodHurler.damage(5.5D, 1.15D, 8D, 1D, config)).isCloseTo(8.855D, within(1.0E-9D));
    assertThat(ExcavationClodHurler.damage(2.5D, 0.7D, 2D, 0.2D, config)).isCloseTo(1.127D, within(1.0E-9D));
    assertThat(ExcavationClodHurler.damage(9.5D, 1.25D, 10D, 1D, config)).isEqualTo(config.maxDamage);
  }

  @Test
  void levelsWidenRangeAndRaiseDamage() {
    assertThat(hurler.range(hurler.getLevelPercent(1))).isLessThan(hurler.range(hurler.getLevelPercent(5)));
    assertThat(hurler.damageMultiplier(hurler.getLevelPercent(1))).isLessThan(hurler.damageMultiplier(hurler.getLevelPercent(5)));
    assertThat(hurler.range(hurler.getLevelPercent(1))).isEqualTo(12D);
    assertThat(hurler.range(hurler.getLevelPercent(5))).isEqualTo(32D);
  }

  @Test
  void aDigFlingsTheBlockAtTheNearestHostileAndItsDropFliesBackIntoTheInventory() {
    learn(5);
    FakeLiving far = zombie(0.5D, 61D, 12.5D);
    FakeLiving near = zombie(0.5D, 61D, 9.5D);

    dig(0, 60, 1);

    ProjectileRef ball = onlyBall();
    assertThat(ball.velocity().z()).isPositive();
    assertThat(world.items()).isEmpty();
    assertThat(count(DIRT)).isZero();
    assertThat(ball.isPersistent()).isFalse();
    assertThat(ball.data().has(AxeThrow.FLUNG_KEY)).isTrue();

    adapt.post(new ProjectileHitEvent(ball, near, null, null));
    platform.scheduler().advance(20);

    assertThat(near.damageTaken()).isCloseTo(4.5D * 0.8D * 1.4D, within(1.0E-6D));
    assertThat(far.damageTaken()).isZero();
    assertThat(count(DIRT)).isEqualTo(1);
    assertThat(world.items()).isEmpty();
    assertThat(profile.getData().getStat("excavation.clod-hurler.hits")).isEqualTo(1D);
    assertThat(XpPaid.by(profile, hurler)).isPositive();
  }

  @Test
  void withNobodyInRangeTheDigDropsAsUsual() {
    learn(5);
    zombie(0.5D, 61D, 40.5D);

    dig(0, 60, 1);

    assertThat(balls()).isEmpty();
    assertThat(world.items()).hasSize(1);
    assertThat(world.items().get(0).item().type()).isEqualTo(DIRT);
  }

  @Test
  void aMobOutOfSightIsNotATarget() {
    learn(5);
    zombie(0.5D, 61D, 6.5D);
    player.setLineOfSight(false);

    dig(0, 60, 1);

    assertThat(balls()).isEmpty();
    assertThat(world.items()).hasSize(1);
  }

  @Test
  void passiveMobsPlayersAndPetsAreNeverTargets() {
    learn(5);
    FakeLiving cow = world.add(new FakeLiving(Id.minecraft("cow"), new Loc(world, 0.5D, 61D, 5.5D)));
    platform.player("Friend", 0.5D, 61D, 6.5D);
    FakeLiving pet = zombie(0.5D, 61D, 7.5D);
    pet.setTameOwner(UUID.randomUUID());
    FakeLiving neutral = world.add(new FakeLiving(Id.minecraft("enderman"), new Loc(world, 0.5D, 61D, 8.5D)));
    neutral.trait(EntityTrait.ENEMY);

    dig(0, 60, 1);

    assertThat(balls()).isEmpty();
    assertThat(cow.damageTaken()).isZero();
    assertThat(world.items()).hasSize(1);
  }

  @Test
  void multiBlockDigsAndBuildBatchesNeverThrow() {
    learn(5);
    zombie(0.5D, 61D, 6.5D);
    BlockRef block = world.set(0, 60, 1, "dirt").blockAt(0, 60, 1);

    assertThat(BonusBreaks.breakBlock(player, block, 0)).isTrue();

    assertThat(balls()).isEmpty();
    assertThat(world.items()).hasSize(1);
  }

  @Test
  void playerPlacedBlocksAreDugNormally() {
    learn(5);
    zombie(0.5D, 61D, 6.5D);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      dig(0, 60, 1);
    }

    assertThat(balls()).isEmpty();
    assertThat(world.items()).hasSize(1);
  }

  @Test
  void itDoesNothingWithoutTheAdaptation() {
    zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);

    assertThat(balls()).isEmpty();
    assertThat(world.items()).hasSize(1);
  }

  @Test
  void backToBackDigsEachThrow() {
    learn(5);
    zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);
    dig(1, 60, 1);

    assertThat(balls()).hasSize(2);
  }

  @Test
  void theServerCapsBlocksInTheAir() {
    learn(5);
    hurler.getConfig().maxInFlight = 1;
    zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);
    dig(1, 60, 1);

    assertThat(balls()).hasSize(1);
    assertThat(world.items()).hasSize(1);
  }

  @Test
  void farmedMobsTakeTheHitButPayNoXp() {
    learn(5);
    FakeLiving zombie = zombie(0.5D, 61D, 6.5D);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    dig(0, 60, 1);
    adapt.post(new ProjectileHitEvent(onlyBall(), zombie, null, null));
    platform.scheduler().advance(20);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(XpPaid.by(profile, hurler)).isZero();
    assertThat(count(DIRT)).isEqualTo(1);
  }

  @Test
  void aMissComesBackOnceAndTouchesNoBlock() {
    learn(5);
    zombie(0.5D, 61D, 6.5D);
    BlockRef wall = world.set(0, 61, 4, "stone").blockAt(0, 61, 4);

    dig(0, 60, 1);
    ProjectileRef ball = onlyBall();
    adapt.post(new ProjectileHitEvent(ball, null, wall, BlockFace.NORTH));
    adapt.post(new ProjectileHitEvent(ball, null, wall, BlockFace.NORTH));
    platform.scheduler().advance(40);

    assertThat(count(DIRT)).isEqualTo(1);
    assertThat(world.items()).isEmpty();
    assertThat(wall.type()).isEqualTo(Id.minecraft("stone"));
    assertThat(world.blockAt(0, 61, 3).isAir()).isTrue();
  }

  @Test
  void aThrowThatTimesOutStillComesBackOnce() {
    learn(5);
    zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);
    platform.scheduler().advance(200);

    assertThat(count(DIRT)).isEqualTo(1);
    assertThat(world.items()).isEmpty();
  }

  @Test
  void quittingMidFlightReturnsTheDropOnce() {
    learn(5);
    FakeLiving zombie = zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);
    ProjectileRef ball = onlyBall();
    adapt.post(new PlayerQuitEvent(player));
    adapt.post(new ProjectileHitEvent(ball, zombie, null, null));
    platform.scheduler().advance(200);

    assertThat(count(DIRT)).isEqualTo(1);
    assertThat(world.items()).isEmpty();
    assertThat(ball.isValid()).isFalse();
  }

  @Test
  void aChunkUnloadReturnsTheDropOnce() {
    learn(5);
    zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);
    ProjectileRef ball = onlyBall();
    adapt.post(new EntityRemoveEvent(ball, EntityRemoveEvent.Cause.UNLOAD));
    adapt.post(new ProjectileHitEvent(ball, null, null, null));
    platform.scheduler().advance(200);

    assertThat(count(DIRT)).isEqualTo(1);
    assertThat(world.items()).isEmpty();
  }

  @Test
  void stoppingTheServerReturnsTheDropOnce() {
    learn(5);
    zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);
    hurler.unregister();
    platform.scheduler().advance(200);

    assertThat(count(DIRT)).isEqualTo(1);
    assertThat(world.items()).isEmpty();
  }

  @Test
  void anOwnerWhoDiedBeforeTheReturnFindsTheDropWhereTheBlockLanded() {
    learn(5);
    FakeLiving zombie = zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);
    adapt.post(new ProjectileHitEvent(onlyBall(), zombie, null, null));
    player.setHealth(0D);
    platform.scheduler().advance(40);

    assertThat(count(DIRT)).isZero();
    assertThat(world.items()).hasSize(1);
    assertThat(world.items().get(0).item().type()).isEqualTo(DIRT);
  }

  @Test
  void aHitInsideProtectedLandDealsNothingButTheDropStillComesBack() {
    learn(5);
    FakeLiving zombie = zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);
    Protector protector = new NoFighting();
    AdaptApi.protection().register(protector);
    try {
      adapt.post(new ProjectileHitEvent(onlyBall(), zombie, null, null));
      platform.scheduler().advance(40);
    } finally {
      AdaptApi.protection().unregister(protector);
    }

    assertThat(zombie.damageTaken()).isZero();
    assertThat(count(DIRT)).isEqualTo(1);
    assertThat(world.items()).isEmpty();
  }

  @Test
  void strayFlungEntitiesFromACrashAreRemovedWhenTheirChunkLoads() {
    EntityRef stray = world.spawn(SNOWBALL, new Loc(world, 3D, 62D, 3D), (EntityRef entity) ->
        entity.data().set(AxeThrow.FLUNG_KEY, (byte) 1));
    EntityRef plain = world.spawn(SNOWBALL, new Loc(world, 4D, 62D, 3D), (EntityRef entity) -> {
    });

    adapt.post(new ChunkEntitiesEvent(world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD, List.of(stray, plain)));

    assertThat(stray.isValid()).isFalse();
    assertThat(plain.isValid()).isTrue();
  }

  @Test
  void exploitDiggingForDuplicatesNeverYieldsMoreThanOneDropPerBlock() {
    learn(5);
    FakeLiving zombie = zombie(0.5D, 61D, 6.5D);
    int dug = 0;
    for (int x = 0; x < 6; x++) {
      dig(x, 60, 1);
      dug++;
    }
    List<ProjectileRef> thrown = balls();
    assertThat(thrown).hasSize(6);
    adapt.post(new ProjectileHitEvent(thrown.get(0), zombie, null, null));
    adapt.post(new ProjectileHitEvent(thrown.get(0), zombie, null, null));
    adapt.post(new EntityRemoveEvent(thrown.get(1), EntityRemoveEvent.Cause.UNLOAD));
    adapt.post(new PlayerQuitEvent(player));
    adapt.post(new ProjectileHitEvent(thrown.get(2), null, null, null));
    platform.scheduler().advance(200);
    hurler.unregister();
    platform.scheduler().advance(20);

    int dropped = 0;
    for (ItemEntityRef item : world.items()) {
      dropped += item.item().amount();
    }
    assertThat(count(DIRT) + dropped).isEqualTo(dug);
  }

  @Test
  void aMasterworkedClodBouncesOntoASecondHostileWithoutThrownBlocks() {
    learn(5);
    masterwork();
    FakeLiving first = zombie(0.5D, 61D, 6.5D);
    FakeLiving second = zombie(0.5D, 61D, 9.5D);

    dig(0, 60, 1);
    adapt.post(new ProjectileHitEvent(onlyBall(), first, null, null));
    platform.scheduler().advance(1);
    ProjectileRef bounce = onlyBall();
    assertThat(bounce.velocity().z()).isPositive();
    adapt.post(new ProjectileHitEvent(bounce, second, null, null));
    platform.scheduler().advance(40);

    assertThat(first.damageTaken()).isPositive();
    assertThat(second.damageTaken()).isCloseTo(first.damageTaken() * hurler.getConfig().masterworkBounceShare,
        within(1.0E-6D));
    assertThat(profile.getData().getStat("excavation.clod-hurler.hits")).isEqualTo(1D);
    assertThat(count(DIRT)).isEqualTo(1);
    assertThat(world.items()).isEmpty();
    assertThat(balls()).isEmpty();
  }

  @Test
  void aClodHitCutsAMasterworkedEarthMoverCooldownWithoutThrownBlocks() {
    learn(5);
    masterwork();
    ExcavationEarthMover mover = sibling(ExcavationEarthMover.class);
    profile.getData().getSkillLine("excavation").setAdaptation(mover, 1);
    mover.getConfig().masterworkClodCooldownCutMillis = 3_600_000L;
    platform.items().durability("iron_shovel", 250);
    world.set(0, 60, 0, "dirt");
    world.set(0, 59, 0, "dirt");
    player.setFoodLevel(20);
    wave();
    assertThat(profile.getData().getStat("excavation.earth-mover.waves-unleashed")).isEqualTo(1D);
    FakeLiving zombie = zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);
    adapt.post(new ProjectileHitEvent(onlyBall(), zombie, null, null));
    platform.scheduler().advance(40);
    player.setFoodLevel(20);
    wave();

    assertThat(profile.getData().getStat("excavation.earth-mover.waves-unleashed")).isEqualTo(2D);
  }

  @Test
  void aClodRouteHearsEachHitOnceWithoutThrownBlocks() {
    learn(5);
    List<ExcavationClods.Strike> strikes = new ArrayList<>();
    ExcavationClods.route(PROBE_ROUTE, strikes::add);
    FakeLiving zombie = zombie(0.5D, 61D, 6.5D);

    dig(0, 60, 1);
    adapt.post(new ProjectileHitEvent(onlyBall(), zombie, null, null));
    platform.scheduler().advance(40);

    assertThat(strikes).hasSize(1);
    assertThat(strikes.get(0).target()).isSameAs(zombie);
    assertThat(strikes.get(0).block()).isEqualTo(DIRT);
    assertThat(strikes.get(0).owner()).isSameAs(player);
  }

  @Test
  void aThrownBlockClodIsHeardOnceAndNeverAlsoFlung() {
    learn(5);
    List<ExcavationClods.Strike> strikes = new ArrayList<>();
    ExcavationClods.route(PROBE_ROUTE, strikes::add);
    FakeLiving zombie = zombie(0.5D, 61D, 6.5D);
    AtomicReference<ThrownSpec> spec = new AtomicReference<>();
    Thrown clod = mock(Thrown.class);
    AdaptPorts.install(ThrownPort.class, new ThrownPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Thrown> throwBlock(EntityRef thrower, BlockStateRef state, Loc from, Vec3 velocity,
                                         ThrownSpec thrown) {
        spec.set(thrown);
        return Optional.of(clod);
      }
    });
    try {
      dig(0, 60, 1);
      spec.get().onHit().accept(new ThrownHit(clod, zombie, null, zombie.location(), new Vec3(0D, 0D, 1D)));
      platform.scheduler().advance(40);
    } finally {
      AdaptPorts.uninstall(ThrownPort.class);
    }

    assertThat(balls()).isEmpty();
    assertThat(strikes).hasSize(1);
    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void aThrowHookClaimTakesTheDigAndTheBlockDropsOnce() {
    learn(5);
    FakeLiving zombie = zombie(0.5D, 61D, 6.5D);
    AtomicReference<LivingRef> offered = new AtomicReference<>();
    Subscription claim = ExcavationClodHurler.onThrow(new ExcavationClodHurler.ThrowHook() {
      @Override
      public boolean claim(PlayerRef owner, BlockRef dug, @Nullable LivingRef target) {
        offered.set(target);
        return true;
      }
    });
    try {
      dig(0, 60, 1);
    } finally {
      claim.cancel();
    }

    assertThat(offered.get()).isSameAs(zombie);
    assertThat(balls()).isEmpty();
    assertThat(world.items()).hasSize(1);
  }

  @Test
  void aLaunchIsHeardWithTheClodItsSourceBlockAndTarget() {
    learn(5);
    FakeLiving zombie = zombie(0.5D, 61D, 6.5D);
    List<EntityRef> clods = new ArrayList<>();
    List<BlockRef> sources = new ArrayList<>();
    List<EntityRef> thrown = new ArrayList<>();
    Subscription launch = ExcavationClodHurler.onLaunch((PlayerRef owner, EntityRef clod, BlockRef source,
                                                         @Nullable LivingRef target) -> {
      assertThat(target).isSameAs(zombie);
      clods.add(clod);
      sources.add(source);
    });
    Subscription hook = ExcavationClodHurler.onThrow(new ExcavationClodHurler.ThrowHook() {
      @Override
      public void thrown(PlayerRef owner, EntityRef clod) {
        thrown.add(clod);
      }
    });
    try {
      dig(0, 60, 1);
    } finally {
      launch.cancel();
      hook.cancel();
    }

    assertThat(clods).containsExactly(onlyBall());
    assertThat(thrown).containsExactly(onlyBall());
    assertThat(sources.get(0).x()).isZero();
    assertThat(sources.get(0).y()).isEqualTo(60);
    assertThat(sources.get(0).z()).isEqualTo(1);
  }

  @Test
  void extraTargetsGetDisplayCopiesThatDropNothing() {
    learn(5);
    FakeLiving near = zombie(0.5D, 61D, 6.5D);
    FakeLiving next = zombie(2.5D, 61D, 8.5D);
    zombie(0.5D, 61D, 60.5D);
    ExcavationClodHurler.contributeTargets(EXTRA, (PlayerRef owner) -> 2);
    assertThat(ExcavationClodHurler.extraTargets(player)).isEqualTo(2);

    dig(0, 60, 1);

    List<ProjectileRef> flying = balls();
    assertThat(flying).hasSize(2);
    adapt.post(new ProjectileHitEvent(flying.get(0), near, null, null));
    adapt.post(new ProjectileHitEvent(flying.get(1), next, null, null));
    platform.scheduler().advance(40);
    assertThat(near.damageTaken()).isPositive();
    assertThat(next.damageTaken()).isPositive();
    assertThat(count(DIRT)).isEqualTo(1);
    assertThat(world.items()).isEmpty();
  }

  @Test
  void aYieldedDigThrowsNothingAndHandsItsDropBackOnce() {
    learn(5);
    zombie(0.5D, 61D, 6.5D);
    BlockRef block = world.set(0, 60, 1, "dirt").blockAt(0, 60, 1);
    AtomicReference<ExcavationClodHurler.Return> handed = new AtomicReference<>();
    ExcavationClodHurler.yield(player, block, handed::set);

    platform.protection().attemptBreak(player, block);

    assertThat(balls()).isEmpty();
    assertThat(world.items()).isEmpty();
    assertThat(handed.get().items()).hasSize(1);
    assertThat(handed.get().items().get(0).type()).isEqualTo(DIRT);
    handed.get().land(new Loc(world, 0.5D, 61D, 6.5D));
    handed.get().land(new Loc(world, 0.5D, 61D, 6.5D));
    platform.scheduler().advance(40);
    assertThat(count(DIRT)).isEqualTo(1);

    dig(0, 60, 2);
    assertThat(balls()).hasSize(1);
  }

  /** A claim where nobody may hurt anything. */
  static final class NoFighting implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim,
                          Id adaptation) {
      return check != ProtectionCheck.PVE && check != ProtectionCheck.PVP;
    }
  }

  private void learn(int level) {
    profile.getData().getSkillLine("excavation").setAdaptation(hurler, level);
  }

  private ExcavationClodHurler adaptation() {
    return sibling(ExcavationClodHurler.class);
  }

  private <T extends Adaptation<?>> T sibling(Class<T> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("excavation");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return type.cast(adaptation);
      }
    }
    throw new AssertionError(type.getSimpleName() + " is not registered");
  }

  private void masterwork() {
    PlayerProfile owner = AdaptApi.players().require(player);
    owner.skill(SkillExcavation.ID).setLevel(100);
    owner.masterwork(SkillExcavation.ID);
    assertThat(hurler.masterworked(player)).isTrue();
  }

  private void wave() {
    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    player.setSneaking(false);
  }

  private FakeLiving zombie(double x, double y, double z) {
    AbilityHitLiving zombie = new AbilityHitLiving(adapt, hurler, Id.minecraft("zombie"), new Loc(world, x, y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return world.add(zombie);
  }

  private void dig(int x, int y, int z) {
    BlockRef block = world.set(x, y, z, "dirt").blockAt(x, y, z);
    platform.protection().attemptBreak(player, block);
  }

  private List<ProjectileRef> balls() {
    List<ProjectileRef> found = new ArrayList<>();
    for (EntityRef entity : world.entities()) {
      if (entity instanceof ProjectileRef ball && SNOWBALL.equals(ball.type()) && ball.isValid()) {
        found.add(ball);
      }
    }
    return found;
  }

  private ProjectileRef onlyBall() {
    List<ProjectileRef> found = balls();
    assertThat(found).hasSize(1);
    return found.get(0);
  }

  private int count(Id type) {
    int total = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && type.equals(item.type())) {
        total += item.amount();
      }
    }
    return total;
  }
}
