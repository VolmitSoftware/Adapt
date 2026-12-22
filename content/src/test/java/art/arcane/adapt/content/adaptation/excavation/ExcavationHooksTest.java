package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.excavation.blocks.ExcavationFuel;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks Excavation's base adaptations and kit give pair abilities. */
class ExcavationHooksTest {
  private static final Vec3 SOUTH = new Vec3(0D, 0D, 1D);

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.items().durability("iron_shovel", 250);
    world = platform.world();
    player = platform.player("Digger", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_shovel", 250));
    adapt = TestAdapt.start(platform, List.of(SkillExcavation.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void softProvidersExtendTheShovelableListButNeverToOres() {
    Id stone = Id.minecraft("stone");
    assertThat(ExcavationBlocks.softFor(player, Id.minecraft("dirt"))).isTrue();
    assertThat(ExcavationBlocks.softFor(player, stone)).isFalse();
    Subscription provider = ExcavationBlocks.addSoftProvider((PlayerRef p, Id type) -> true);
    try {
      assertThat(ExcavationBlocks.softFor(player, stone)).isTrue();
      assertThat(ExcavationBlocks.softFor(player, Id.minecraft("iron_ore"))).isFalse();
    } finally {
      provider.cancel();
    }
    assertThat(ExcavationBlocks.softFor(player, stone)).isFalse();

    Id source = Id.adapt("test/source");
    ExcavationBlocks.contributeShovelable(source, (PlayerRef p, Id type) -> type.equals(stone));
    try {
      assertThat(ExcavationBlocks.softFor(player, stone)).isTrue();
    } finally {
      ExcavationBlocks.contributeShovelable(source, (PlayerRef p, Id type) -> false);
    }
  }

  @Test
  void naturalRockIsTheHardList() {
    assertThat(ExcavationBlocks.isNaturalRock(Id.minecraft("deepslate"))).isTrue();
    assertThat(ExcavationBlocks.isNaturalRock(Id.minecraft("cyan_terracotta"))).isTrue();
    assertThat(ExcavationBlocks.isNaturalRock(Id.minecraft("cyan_glazed_terracotta"))).isFalse();
    assertThat(ExcavationBlocks.isNaturalRock(Id.minecraft("dirt"))).isFalse();
    assertThat(ExcavationBlocks.isNaturalRock(Id.minecraft("stone_bricks"))).isFalse();
  }

  @Test
  void everyPlaneCarveReachesTheGlobalListener() {
    learn(ExcavationTunneler.class, 3);
    for (int x = -1; x <= 1; x++) {
      for (int y = 59; y <= 61; y++) {
        world.set(x, y, 2, "dirt");
      }
    }
    List<Integer> carved = new ArrayList<>();
    subscriptions.add(ExcavationPlane.onCarvedAny(Id.adapt("test/carved"),
        (PlayerRef p, List<BlockRef> blocks) -> carved.add(blocks.size())));
    player.setSneaking(true);

    adapt.post(new BlockBreakEvent(player, world.blockAt(0, 60, 2), true, 0));
    world.set(0, 60, 2, "air");
    platform.scheduler().advance(4);

    assertThat(carved).hasSize(1);
    assertThat(carved.getFirst()).isPositive();
  }

  @Test
  void scaledDamageTakesTheBestHotbarShovel() {
    assertThat(ExcavationEarthMover.scaledDamage(player, 2D)).isEqualTo(9D);
    player.inventory().setItem(4, FakeItem.tool("diamond_shovel", 1561));
    assertThat(ExcavationEarthMover.scaledDamage(player, 1D)).isEqualTo(5.5D);
    player.inventory().clear(4);
    player.holding(FakeItem.of("stick"));
    assertThat(ExcavationEarthMover.scaledDamage(player, 1D)).isEqualTo(3.5D);
  }

  @Test
  void eruptLaunchesNearbyHostilesWithContributedDamage() {
    ExcavationEarthMover earthMover = adaptation(ExcavationEarthMover.class);
    Loc at = new Loc(world, 5.5D, 61D, 5.5D);
    FakeLiving near = MutationKit.zombie(world, 6.5D, 61D, 5.5D);
    FakeLiving far = MutationKit.zombie(world, 15.5D, 61D, 5.5D);
    assertThat(earthMover.erupt(player, at, 3D, 0.8D)).isZero();
    learn(ExcavationEarthMover.class, 1);
    subscriptions.add(ExcavationEarthMover.contributeDamage(Id.adapt("test/double"),
        (PlayerRef p, LivingRef target) -> 2D));

    assertThat(earthMover.erupt(player, at, 3D, 0.8D)).isEqualTo(1);

    assertThat(near.damageTaken()).isPositive();
    assertThat(near.velocity().y()).isEqualTo(0.8D);
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void waveFromRunsALineWaveAndReportsItsEnd() {
    ExcavationEarthMover earthMover = adaptation(ExcavationEarthMover.class);
    learn(ExcavationEarthMover.class, 1);
    for (int z = 0; z <= 6; z++) {
      world.set(0, 60, z, "sand");
    }
    FakeLiving held = MutationKit.zombie(world, 0.5D, 61D, 3.5D);
    FakeLiving aside = MutationKit.zombie(world, 5.5D, 61D, 3.5D);
    List<ExcavationEarthMover.Wave> ends = new ArrayList<>();
    List<Integer> hits = new ArrayList<>();
    ExcavationEarthMover.onWaveEnd(Id.adapt("test/end"), ends::add);
    subscriptions.add(ExcavationEarthMover.onHit((PlayerRef p, List<LivingRef> hit) -> hits.add(hit.size())));
    subscriptions.add(ExcavationEarthMover.onWaveHit((PlayerRef p, LivingRef target) -> ExcavationEarthMover.WaveHit.HOLD));
    player.setFoodLevel(20);
    try {
      assertThat(earthMover.waveFrom(player, player.location(), SOUTH, 5D, false)).isTrue();
    } finally {
      ExcavationEarthMover.onWaveEnd(Id.adapt("test/end"), (ExcavationEarthMover.Wave ignored) -> {
      });
    }

    assertThat(held.damageTaken()).isPositive();
    assertThat(held.velocity().lengthSquared()).isZero();
    assertThat(aside.damageTaken()).isZero();
    assertThat(player.foodLevel()).isEqualTo(20);
    assertThat(hits).containsExactly(1);
    assertThat(ends).hasSize(1);
    assertThat(ends.getFirst().soil()).contains(Id.minecraft("sand"));
    assertThat(ends.getFirst().end().z()).isEqualTo(5.5D);
  }

  @Test
  void aCastIsAnnouncedOnceItsCostIsPaid() {
    learn(ExcavationEarthMover.class, 1);
    List<Loc> casts = new ArrayList<>();
    ExcavationEarthMover.onCast(Id.adapt("test/cast"), (PlayerRef p, Loc at) -> casts.add(at));
    try {
      player.setSneaking(true);
      player.setFoodLevel(20);
      adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
          player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    } finally {
      ExcavationEarthMover.onCast(Id.adapt("test/cast"), (PlayerRef p, Loc at) -> {
      });
    }
    assertThat(casts).hasSize(1);
  }

  @Test
  void aConjuredClodFlingHitsWithItsOwnDamage() {
    ExcavationClodHurler hurler = adaptation(ExcavationClodHurler.class);
    assertThat(hurler.damageMultiplier(0D)).isEqualTo(hurler.getConfig().damageMultiplierBase);
    FakeLiving target = MutationKit.zombie(world, 0.5D, 61D, 6.5D);
    List<LivingRef> impacts = new ArrayList<>();

    boolean flung = hurler.fling(player, player.eyeLocation(), target, 3D, impacts::add);
    platform.scheduler().advance(40);

    assertThat(flung).isTrue();
    assertThat(world.items()).isEmpty();
  }

  @Test
  void levelReadsAreZeroWithoutTheAdaptation() {
    ExcavationMudlark mudlark = adaptation(ExcavationMudlark.class);
    ExcavationTunneler tunneler = adaptation(ExcavationTunneler.class);
    assertThat(mudlark.bonusChance(player)).isZero();
    assertThat(tunneler.spread(player)).isZero();
    learn(ExcavationMudlark.class, 2);
    learn(ExcavationTunneler.class, 2);
    assertThat(mudlark.bonusChance(player)).isPositive();
    assertThat(tunneler.spread(player)).isEqualTo(tunneler.getBonusBlocks(2));
  }

  @Test
  void fuelPaysAChosenAmountFromTheInventoryThenTheSources() {
    ExcavationFuel fuel = (ExcavationFuel) SkillHost.of(registry.getSkill(SkillExcavation.ID)).getFuel();
    player.inventory().setItem(10, new FakeItem(Id.minecraft("dirt"), 3));
    int[] stored = {4};
    assertThat(fuel.payAmount(player, fuel, 5)).isFalse();
    subscriptions.add(ExcavationFuel.addSource(new ExcavationFuel.SoilSource() {
      @Override
      public int available(PlayerRef p) {
        return stored[0];
      }

      @Override
      public int take(PlayerRef p, int amount) {
        int taken = Math.min(amount, stored[0]);
        stored[0] -= taken;
        return taken;
      }
    }));

    assertThat(ExcavationFuel.available(player)).isEqualTo(7);
    assertThat(fuel.payAmount(player, fuel, 5)).isTrue();
    assertThat(stored[0]).isEqualTo(2);
    assertThat(ExcavationFuel.takeFromSources(player, 1)).isEqualTo(1);
    assertThat(stored[0]).isEqualTo(1);
    stored[0] = 2;
    assertThat(fuel.spend(player, fuel, 2)).isTrue();
    assertThat(ExcavationFuel.available(player)).isZero();
  }

  @Test
  void theShovelInHandIsTheMainHandOrALentVirtualShovel() {
    assertThat(ShovelInHand.resolve(player)).isNotNull();
    player.holding(FakeItem.of("air"));
    assertThat(ShovelInHand.resolve(player)).isNull();
    ItemRef virtual = FakeItem.tool("stone_shovel", 131);
    subscriptions.add(ShovelInHand.bareHands((PlayerRef p) -> virtual));
    assertThat(ShovelInHand.resolve(player)).isSameAs(virtual);
    player.holding(FakeItem.of("stick"));
    assertThat(ShovelInHand.resolve(player)).isNull();
    assertThat(ShovelInHand.virtual(player)).isSameAs(virtual);
    assertThat(ShovelInHand.bare(FakeItem.of("air"))).isTrue();
    assertThat(ShovelInHand.bare(FakeItem.of("stick"))).isFalse();
  }

  @Test
  void bareHandsWithALentShovelCarveATunnelerFace() {
    learn(ExcavationTunneler.class, 3);
    for (int x = -1; x <= 1; x++) {
      for (int y = 59; y <= 61; y++) {
        world.set(x, y, 2, "dirt");
      }
    }
    player.holding(FakeItem.of("air"));
    player.setSneaking(true);
    adapt.post(new BlockBreakEvent(player, world.blockAt(0, 60, 2), true, 0));
    world.set(0, 60, 2, "air");
    platform.scheduler().advance(4);
    assertThat(world.blockAt(1, 60, 2).isAir()).isFalse();

    subscriptions.add(ShovelInHand.bareHands((PlayerRef p) -> FakeItem.tool("iron_shovel", 250)));
    world.set(0, 60, 2, "dirt");
    adapt.post(new BlockBreakEvent(player, world.blockAt(0, 60, 2), true, 0));
    world.set(0, 60, 2, "air");
    platform.scheduler().advance(4);

    assertThat(world.blockAt(1, 60, 2).isAir()).isTrue();
    assertThat(player.inventory().mainHand().isEmpty() || player.inventory().mainHand().type().isAir()).isTrue();
  }

  @Test
  void theSpadeBindingIsSwapHands() {
    assertThat(ExcavationDeclarations.SPADE.follows()).isEqualTo(art.arcane.adapt.api.input.VanillaAction.SWAP_HANDS);
  }

  @Test
  void aShaftBreakReportsItsDropsAndATakenDropLeavesTheWorld() {
    Id key = Id.adapt("test/drops");
    List<Integer> offered = new ArrayList<>();
    ExcavationBatches.onDrops(key, (PlayerRef p, List<ItemEntityRef> items) -> {
      offered.add(items.size());
      items.clear();
    });
    try {
      world.set(0, 60, 3, "dirt");
      assertThat(ExcavationBatches.breakNaturally(player, world.blockAt(0, 60, 3), player.inventory().mainHand()))
          .isTrue();
      assertThat(world.blockAt(0, 60, 3).isAir()).isTrue();
      assertThat(offered).containsExactly(1);
      assertThat(world.items()).isEmpty();
      assertThat(ExcavationBatches.breakNaturally(player, world.blockAt(0, 60, 3), player.inventory().mainHand()))
          .isFalse();
    } finally {
      ExcavationBatches.stop(key);
    }
    world.set(0, 60, 4, "dirt");
    ExcavationBatches.breakNaturally(player, world.blockAt(0, 60, 4), player.inventory().mainHand());
    assertThat(offered).containsExactly(1);
    assertThat(world.items()).hasSize(1);
  }

  @Test
  void planeBreakDropsAndOnlyDropEventsInsideABatchReachTheListeners() {
    Id key = Id.adapt("test/plane_drops");
    List<Integer> offered = new ArrayList<>();
    ExcavationBatches.onDrops(key, (PlayerRef p, List<ItemEntityRef> items) -> offered.add(items.size()));
    try {
      learn(ExcavationTunneler.class, 3);
      for (int x = -1; x <= 1; x++) {
        for (int y = 59; y <= 61; y++) {
          world.set(x, y, 2, "dirt");
        }
      }
      player.setSneaking(true);
      adapt.post(new BlockBreakEvent(player, world.blockAt(0, 60, 2), true, 0));
      world.set(0, 60, 2, "air");
      platform.scheduler().advance(4);
      assertThat(offered).isNotEmpty().allMatch((Integer size) -> size == 1);
      offered.clear();

      BlockRef at = world.blockAt(0, 60, 5);
      assertThat(dropEvent(at).items()).hasSize(1);
      assertThat(offered).isEmpty();
      boolean[] seen = {false};
      assertThat(ExcavationBatches.breaking(player, () -> {
        seen[0] = dropEvent(at).items().size() == 1;
        return true;
      })).isTrue();
      assertThat(seen[0]).isTrue();
      assertThat(offered).containsExactly(1);
    } finally {
      ExcavationBatches.stop(key);
    }
  }

  private BlockDropItemEvent dropEvent(BlockRef at) {
    List<ItemEntityRef> entities = new ArrayList<>();
    entities.add(world.createItemEntity(at.center().position(), FakeItem.of("dirt")));
    return adapt.post(new BlockDropItemEvent(player, at, FakeBlockState.of("dirt"), entities));
  }

  private <A extends Adaptation<?>> A adaptation(Class<A> type) {
    for (Adaptation<?> adaptation : registry.getSkill("excavation").getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private void learn(Class<? extends Adaptation<?>> type, int level) {
    profile.getData().getSkillLine("excavation").setAdaptation(adaptation(type), level);
  }
}
