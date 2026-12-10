package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.engine.integration.ReactSuperStackPort;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.content.golem.ChannelMask;
import art.arcane.adapt.content.golem.GolemActResult;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneEffects;
import art.arcane.adapt.content.golem.GolemRuneLayout;
import art.arcane.adapt.content.golem.GolemRunes;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.golem.GolemTestItems;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeCuboid;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.content.golem.node.NodeService;
import art.arcane.adapt.content.golem.node.RedstoneMode;
import art.arcane.adapt.engine.protection.ProtectionProbes;
import art.arcane.adapt.engine.world.EntityMarkerPort;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class GathererWorkTest extends AdaptTestBase {
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000d2");
  private static final UUID STRANGER = UUID.fromString("00000000-0000-0000-0000-0000000000d3");
  private static final long FIVE_MINUTES = 300_000L;

  private final List<EntityRef> nearby = new ArrayList<>();
  private final Map<EntityRef, AtomicReference<Loc>> positions = new HashMap<>();
  private final Set<EntityRef> removed = new HashSet<>();
  private final Map<EntityRef, Vec3> velocities = new HashMap<>();
  private final Set<UUID> skipped = new HashSet<>();
  private final List<NodeIndex.Entry> nodes = new ArrayList<>();
  private final List<Double> workXp = new ArrayList<>();
  private final List<Integer> probedRemaining = new ArrayList<>();
  private final AtomicLong clock = new AtomicLong(100_000L);
  private final AtomicInteger level = new AtomicInteger(1);
  private final AtomicInteger capacity = new AtomicInteger(64);
  private final AtomicInteger carried = new AtomicInteger();
  private final AtomicReference<Double> essence = new AtomicReference<>(0D);
  private final AtomicReference<EntityRef> target = new AtomicReference<>();
  private final AtomicBoolean probe = new AtomicBoolean(true);
  private final AtomicReference<Predicate<Loc>> interact = new AtomicReference<>(location -> true);
  private final AtomicReference<Predicate<Loc>> breakable = new AtomicReference<>(location -> true);
  private final List<EntityRef> probedEntities = new ArrayList<>();
  private final List<ItemRef> carriedStacks = new ArrayList<>();
  private final List<ItemRef> dropped = new ArrayList<>();
  private final AtomicBoolean reactEnabled = new AtomicBoolean(true);
  private final Set<EntityRef> shopItems = new HashSet<>();
  private final List<ItemEntityRef> probedItems = new ArrayList<>();
  private final AtomicReference<Double> workRadius = new AtomicReference<>(24D);
  private final AtomicReference<GolemAnchor> home = new AtomicReference<>(GolemAnchor.of(WORLD, 0, 64, 0));
  private final GolemGathererCore.Config config = new GolemGathererCore.Config();
  private final GatherDeathSites deathSites = new GatherDeathSites();
  private final List<GolemRunes.Augments> augments = new ArrayList<>();
  private final SorterItems items = new SorterItems();
  private MockedStatic<AdaptApi> scheduling;
  private final AdaptScheduler adaptScheduler = mock(AdaptScheduler.class);
  private MockedStatic<GolemancyRuntime> runtime;
  private MockedStatic<ProtectionProbes> probes;
  private WorldRef world;
  private WorldRef nether;
  private PlayerRef owner;
  private GolemGathererCore core;
  private GathererWork work;
  private MobRef body;
  private GolemHandle handle;
  private GolemContext golem;
  private NodeIndex index;

  @BeforeEach
  void setUp() {
    scheduling = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    scheduling.when(AdaptApi::scheduler).thenReturn(adaptScheduler);
    when(adaptScheduler.owns(any(Loc.class))).thenReturn(true);
    when(adaptScheduler.owns(any(EntityRef.class))).thenReturn(true);
    AdaptPorts.install(ReactSuperStackPort.class, ReactBundles.port(reactEnabled::get));
    AdaptPorts.install(EntityMarkerPort.class, new EntityMarkerPort() {
      @Override
      public boolean marked(EntityRef entity, String marker) {
        return "shopitem".equals(marker) && shopItems.contains(entity);
      }
    });
    world = world(WORLD);
    nether = world(UUID.fromString("00000000-0000-0000-0000-0000000000d4"));
    index = mock(NodeIndex.class);
    lenient().when(index.near(eq(WORLD), anyDouble(), anyDouble(), anyDouble(), anyDouble())).thenAnswer(invocation -> List.copyOf(nodes));
    NodeService service = mock(NodeService.class);
    lenient().when(service.index()).thenReturn(index);
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::nodes).thenReturn(Optional.of(service));
    probes = mockStatic(ProtectionProbes.class);
    probes.when(() -> ProtectionProbes.attemptEntityItemPickup(any(LivingRef.class), any(ItemEntityRef.class), anyInt())).thenAnswer(invocation -> {
      probedEntities.add(invocation.getArgument(0));
      probedItems.add(invocation.getArgument(1));
      probedRemaining.add(invocation.getArgument(2));
      return probe.get();
    });
    core = mock(GolemGathererCore.class);
    lenient().when(core.config()).thenReturn(config);
    lenient().when(core.ownerEffectLevel(OWNER)).thenAnswer(invocation -> level.get());
    lenient().when(core.magnets(OWNER)).thenReturn(true);
    lenient().when(core.absorbsOrbs(OWNER)).thenReturn(true);
    work = new GathererWork(core, deathSites);
    owner = mock(PlayerRef.class, withSettings().strictness(Strictness.LENIENT));
    when(owner.uuid()).thenReturn(OWNER);
    when(owner.world()).thenReturn(world);
    body = mock(MobRef.class, withSettings().strictness(Strictness.LENIENT));
    AtomicReference<Loc> golemAt = new AtomicReference<>(at(0.5D, 64D, 0.5D));
    positions.put(body, golemAt);
    when(body.location()).thenAnswer(invocation -> golemAt.get());
    when(body.world()).thenReturn(world);
    handle = handle();
    golem = context();
  }

  @AfterEach
  void close() {
    for (GolemRunes.Augments registered : augments) {
      GolemRunes.unregister(registered);
    }
    probes.close();
    runtime.close();
    AdaptPorts.uninstall(EntityMarkerPort.class);
    AdaptPorts.uninstall(ReactSuperStackPort.class);
    scheduling.close();
  }

  @Test
  void itActsForTheGathererCoreAdaptation() {
    assertThat(work.policy()).isSameAs(core);
  }

  @Test
  void withOverflowLinesAGathererEmptiesAHopperInItsAreaAndMovesEveryItemItTakes() {
    when(core.overflowLines(OWNER)).thenReturn(true);
    InventoryRef hopper = hopper(2, 64, 0, items.item(Id.minecraft("wheat"), 10));

    Optional<GolemTask> found = work.seek(golem);

    assertThat(found).hasValueSatisfying(task -> {
      assertThat(task.type()).isEqualTo(GathererWork.DRAIN);
      assertThat(task.target().kind()).isEqualTo(GolemTarget.Kind.BLOCK);
    });
    assertThat(work.act(golem, found.orElseThrow())).isEqualTo(GolemActResult.DONE);
    assertThat(SorterItems.count(hopper, Id.minecraft("wheat"))).isZero();
    assertThat(carried.get()).isEqualTo(10);
    assertThat(workXp).hasSize(1);
  }

  @Test
  void aCargoThatFillsMidwayLeavesTheRestInTheHopperSoNoItemIsLostOrCopied() {
    when(core.overflowLines(OWNER)).thenReturn(true);
    carried.set(60);
    InventoryRef hopper = hopper(2, 64, 0, items.item(Id.minecraft("wheat"), 10), items.item(Id.minecraft("carrot"), 5));

    GolemTask task = work.seek(golem).orElseThrow();
    assertThat(work.act(golem, task)).isEqualTo(GolemActResult.DONE);

    int taken = carriedStacks.stream().mapToInt(ItemRef::amount).sum();
    assertThat(taken).isEqualTo(4);
    assertThat(SorterItems.count(hopper, Id.minecraft("wheat")) + SorterItems.count(hopper, Id.minecraft("carrot")) + taken).isEqualTo(15);
    assertThat(SorterItems.count(hopper, Id.minecraft("carrot"))).isEqualTo(5);
  }

  @Test
  void drainingGivesBackWhateverTheCargoRefuses() {
    InventoryRef source = items.inventory(2, items.item(Id.minecraft("wheat"), 30));
    GolemContext refusing = mock(GolemContext.class, withSettings().strictness(Strictness.LENIENT));
    when(refusing.room()).thenReturn(30);
    when(refusing.carry(any(ItemRef.class))).thenAnswer(invocation -> {
      ItemRef offered = invocation.getArgument(0);
      return Optional.of(offered.copyWithAmount(offered.amount() - 12));
    });

    assertThat(GathererWork.drain(refusing, source, stack -> true)).isEqualTo(12);
    assertThat(SorterItems.count(source, Id.minecraft("wheat"))).isEqualTo(18);
  }

  @Test
  void aHopperTheOwnerMayNotOpenIsBlockedAndKeepsItsItems() {
    when(core.overflowLines(OWNER)).thenReturn(true);
    InventoryRef hopper = hopper(2, 64, 0, items.item(Id.minecraft("wheat"), 10));
    GolemTask task = work.seek(golem).orElseThrow();
    when(golem.container(any(BlockRef.class))).thenReturn(Optional.empty());

    assertThat(work.act(golem, task)).isEqualTo(GolemActResult.BLOCKED);
    assertThat(SorterItems.count(hopper, Id.minecraft("wheat"))).isEqualTo(10);
    assertThat(carried.get()).isZero();
  }

  @Test
  void withoutOverflowLinesHoppersAndChestMinecartsAreLeftAlone() {
    hopper(2, 64, 0, items.item(Id.minecraft("wheat"), 10));
    chestMinecart(at(1.5D, 64D, 0.5D), items.item(Id.minecraft("wheat"), 10));

    assertThat(work.seek(golem)).isEmpty();
  }

  @Test
  void aChestMinecartIsEmptiedOnlyWhereTheOwnerMayOpenContainers() {
    when(core.overflowLines(OWNER)).thenReturn(true);
    EntityRef cart = chestMinecart(at(1.5D, 64D, 0.5D), items.item(Id.minecraft("wheat"), 10));
    InventoryRef storage = cart.storage();
    GolemTask task = work.seek(golem).orElseThrow();
    assertThat(task.type()).isEqualTo(GathererWork.DRAIN);
    target.set(cart);

    when(golem.canAccessChest(any(Loc.class))).thenReturn(false);
    assertThat(work.act(golem, task)).isEqualTo(GolemActResult.BLOCKED);
    assertThat(SorterItems.count(storage, Id.minecraft("wheat"))).isEqualTo(10);

    when(golem.canAccessChest(any(Loc.class))).thenReturn(true);
    assertThat(work.act(golem, task)).isEqualTo(GolemActResult.DONE);
    assertThat(SorterItems.count(storage, Id.minecraft("wheat"))).isZero();
    assertThat(carried.get()).isEqualTo(10);
  }

  @Test
  void withoutACollectionNodeItSeeksTheNearestCollectableItemWithinThePickupRadiusOfHome() {
    item(Id.minecraft("wheat"), 4, at(3.4D, 64D, 0.5D));
    ItemEntityRef nearest = item(Id.minecraft("wheat"), 4, at(2.5D, 64D, 0.5D));
    item(Id.minecraft("wheat"), 4, at(5.5D, 64D, 0.5D));

    Optional<GolemTask> found = work.seek(golem);

    assertThat(found).hasValueSatisfying(task -> {
      assertThat(task.type()).isEqualTo(GathererWork.PICKUP);
      assertThat(task.node()).isEmpty();
      assertThat(task.target().kind()).isEqualTo(GolemTarget.Kind.ITEM);
      assertThat(task.target().entity()).isEqualTo(nearest.uuid());
    });
  }

  @Test
  void seekingPassesOverItemsTheGolemMayNotTakeYet() {
    item(Id.minecraft("wheat"), 1, at(1.5D, 64D, 0.5D)).setPickupDelay(10);
    ItemEntityRef thrown = item(Id.minecraft("wheat"), 1, at(1.6D, 64D, 0.5D));
    when(thrown.thrower()).thenReturn(STRANGER);
    when(thrown.ticksLived()).thenReturn(100);
    ItemEntityRef owned = item(Id.minecraft("wheat"), 1, at(1.7D, 64D, 0.5D));
    when(owned.owner()).thenReturn(STRANGER);
    ItemEntityRef display = item(Id.minecraft("wheat"), 1, at(1.8D, 64D, 0.5D));
    when(display.canPlayerPickup()).thenReturn(false);
    ItemEntityRef shop = item(Id.minecraft("wheat"), 1, at(1.85D, 64D, 0.5D));
    shopItems.add(shop);
    ItemEntityRef reserved = item(Id.minecraft("wheat"), 1, at(1.9D, 64D, 0.5D));
    skipped.add(reserved.uuid());
    ItemEntityRef old = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    when(old.thrower()).thenReturn(STRANGER);
    when(old.ticksLived()).thenReturn(600);

    assertThat(work.seek(golem)).hasValueSatisfying(task -> assertThat(task.target().entity()).isEqualTo(old.uuid()));
  }

  @Test
  void itemsAroundARecentPlayerDeathAreLeftAlone() {
    item(Id.minecraft("diamond"), 1, at(2.5D, 64D, 0.5D));
    deathSites.record(WORLD, 2.5D, 64D, 2.5D, clock.get(), FIVE_MINUTES);

    assertThat(work.seek(golem)).isEmpty();

    clock.addAndGet(FIVE_MINUTES);
    assertThat(work.seek(golem)).isPresent();
  }

  @Test
  void thePickupRadiusGrowsWithLevelAndTheTideRune() {
    item(Id.minecraft("wheat"), 1, at(7.5D, 64D, 0.5D));

    assertThat(work.seek(golem)).isEmpty();

    level.set(3);
    clock.addAndGet(GathererWork.AREA_CACHE_MILLIS);
    assertThat(work.seek(golem)).isPresent();

    level.set(1);
    tide(4D);
    clock.addAndGet(GathererWork.AREA_CACHE_MILLIS);
    assertThat(work.seek(golem)).isPresent();
  }

  @Test
  void itemsBeyondTheWorkRadiusOfHomeAreIgnored() {
    level.set(5);
    workRadius.set(6D);
    item(Id.minecraft("wheat"), 1, at(9.5D, 64D, 0.5D));

    assertThat(work.seek(golem)).isEmpty();
  }

  @Test
  void aGolemWithNoRoomSeeksNoItems() {
    item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    carried.set(64);

    assertThat(work.seek(golem)).isEmpty();
  }

  @Test
  void gatheringGoesOnWhileTheOwnerIsInAnotherWorld() {
    ItemEntityRef item = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    when(owner.world()).thenReturn(nether);
    target.set(item);

    assertThat(work.seek(golem)).isPresent();
    assertThat(work.act(golem, pickup(item))).isEqualTo(GolemActResult.DONE);
  }

  @Test
  void itemsMobsMayNotPickUpAreSkipped() {
    ItemEntityRef locked = item(Id.minecraft("wheat"), 1, at(1.5D, 64D, 0.5D));
    when(locked.canMobPickup()).thenReturn(false);
    ItemEntityRef open = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));

    assertThat(work.seek(golem)).hasValueSatisfying(task -> assertThat(task.target().entity()).isEqualTo(open.uuid()));
    target.set(locked);
    assertThat(work.act(golem, pickup(locked))).isEqualTo(GolemActResult.FAILED);
  }

  @Test
  void itemsAnotherPlayerOwnsAreNeverTakenButThrownItemsWaitOnlyThirtySeconds() {
    ItemEntityRef owned = item(Id.minecraft("wheat"), 1, at(1.5D, 64D, 0.5D));
    when(owned.owner()).thenReturn(STRANGER);
    when(owned.ticksLived()).thenReturn(72_000);
    ItemEntityRef thrown = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    when(thrown.thrower()).thenReturn(STRANGER);
    when(thrown.ticksLived()).thenReturn(600);

    assertThat(work.seek(golem)).hasValueSatisfying(task -> assertThat(task.target().entity()).isEqualTo(thrown.uuid()));
  }

  @Test
  void withACollectionNodeItemsComeOnlyFromTheBoard() {
    item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    item(Id.minecraft("wheat"), 1, at(10.5D, 65D, 0.5D));
    collectionNode(new NodeKey(WORLD, 10, 64, 0, BlockFace.UP), NodeRecord.builder(OWNER, NodeType.COLLECTION, BlockFace.UP).build());

    assertThat(work.seek(golem)).isEmpty();
    verify(world, never()).entitiesIn(any(Box.class), any());
  }

  @Test
  void nodesOfOtherOwnersOtherChannelsOrOtherTypesLeaveTheGolemGatheringAroundHome() {
    item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    collectionNode(new NodeKey(WORLD, 10, 64, 0, BlockFace.UP), NodeRecord.builder(STRANGER, NodeType.COLLECTION, BlockFace.UP).build());
    collectionNode(new NodeKey(WORLD, 11, 64, 0, BlockFace.UP), NodeRecord.builder(OWNER, NodeType.COLLECTION, BlockFace.UP).channel(DyeColor.RED).build());
    collectionNode(new NodeKey(WORLD, 12, 64, 0, BlockFace.UP), NodeRecord.builder(OWNER, NodeType.DEPOSIT, BlockFace.UP).build());

    assertThat(work.seek(golem)).isPresent();
  }

  @Test
  void essenceOrbsAreSoughtFromLevelTwo() {
    ExperienceOrbRef orb = orb(7, 1, at(2.5D, 64D, 0.5D));

    assertThat(work.seek(golem)).isEmpty();

    level.set(2);
    clock.addAndGet(GathererWork.AREA_CACHE_MILLIS);
    assertThat(work.seek(golem)).hasValueSatisfying(task -> {
      assertThat(task.type()).isEqualTo(GathererWork.ABSORB);
      assertThat(task.target().entity()).isEqualTo(orb.uuid());
    });
  }

  @Test
  void aFullEssenceStoreSeeksNoOrbsUntilTheCapGrows() {
    level.set(2);
    essence.set(500D);
    orb(7, 1, at(2.5D, 64D, 0.5D));

    assertThat(work.seek(golem)).isEmpty();

    level.set(3);
    clock.addAndGet(GathererWork.AREA_CACHE_MILLIS);
    assertThat(work.seek(golem)).isPresent();
  }

  @Test
  void theNearestOfItemsAndOrbsComesFirst() {
    level.set(2);
    ExperienceOrbRef orb = orb(7, 1, at(1.5D, 64D, 0.5D));
    item(Id.minecraft("wheat"), 1, at(3.5D, 64D, 0.5D));

    assertThat(work.seek(golem)).hasValueSatisfying(task -> assertThat(task.target().entity()).isEqualTo(orb.uuid()));
  }

  @Test
  void withACollectionNodeOrbsAreSoughtInsideItsArea() {
    level.set(2);
    orb(7, 1, at(2.5D, 64D, 0.5D));
    ExperienceOrbRef inside = orb(7, 1, at(10.5D, 65D, 0.5D));
    collectionNode(new NodeKey(WORLD, 10, 64, 0, BlockFace.UP), NodeRecord.builder(OWNER, NodeType.COLLECTION, BlockFace.UP).area(NodeCuboid.symmetric(1, 1, 1)).build());

    assertThat(work.seek(golem)).hasValueSatisfying(task -> assertThat(task.target().entity()).isEqualTo(inside.uuid()));
  }

  @Test
  void theAreaIsCachedBrieflyAndRefreshedWhenHomeMoves() {
    work.seek(golem);
    work.seek(golem);
    verify(index, times(1)).near(eq(WORLD), anyDouble(), anyDouble(), anyDouble(), anyDouble());

    home.set(GolemAnchor.of(WORLD, 1, 64, 0));
    work.seek(golem);
    verify(index, times(2)).near(eq(WORLD), anyDouble(), anyDouble(), anyDouble(), anyDouble());

    clock.addAndGet(GathererWork.AREA_CACHE_MILLIS);
    work.seek(golem);
    verify(index, times(3)).near(eq(WORLD), anyDouble(), anyDouble(), anyDouble(), anyDouble());
    assertThat(work.pending()).isTrue();

    work.sweep(clock.get() + GathererWork.AREA_CACHE_MILLIS);
    assertThat(work.pending()).isFalse();
  }

  @Test
  void pickingUpCarriesTheWholeStackRemovesTheItemAndPaysWorkXp() {
    ItemEntityRef item = item(Id.minecraft("wheat"), 16, at(2.5D, 64D, 0.5D));
    target.set(item);

    assertThat(work.act(golem, pickup(item))).isEqualTo(GolemActResult.DONE);

    assertThat(carried.get()).isEqualTo(16);
    assertThat(removed).contains(item);
    assertThat(probedRemaining).containsExactly(0);
    assertThat(probedEntities).containsExactly(body);
    probes.verify(() -> ProtectionProbes.attemptItemPickup(any(), any(), anyInt()), never());
    probes.verify(() -> ProtectionProbes.attemptBlockDropPickup(any(), any(), anyInt(), any()), never());
    assertThat(workXp).containsExactly(0.5D);
  }

  @Test
  void aGolemWithLittleRoomTakesPartOfTheStackAndLeavesTheRest() {
    capacity.set(10);
    ItemEntityRef item = item(Id.minecraft("wheat"), 16, at(2.5D, 64D, 0.5D));
    target.set(item);

    assertThat(work.act(golem, pickup(item))).isEqualTo(GolemActResult.DONE);

    assertThat(carried.get()).isEqualTo(10);
    assertThat(removed).doesNotContain(item);
    assertThat(item.item().amount()).isEqualTo(6);
    assertThat(probedRemaining).containsExactly(6);
  }

  @Test
  void theOwnersItemPickupProtectionCanBlockAPickup() {
    probe.set(false);
    ItemEntityRef item = item(Id.minecraft("wheat"), 16, at(2.5D, 64D, 0.5D));
    target.set(item);

    assertThat(work.act(golem, pickup(item))).isEqualTo(GolemActResult.BLOCKED);

    assertThat(carried.get()).isZero();
    assertThat(removed).doesNotContain(item);
    assertThat(workXp).isEmpty();
  }

  @Test
  void theGathererCoresProtectionPolicyCanBlockAPickupBeforeAnyPickupEventFires() {
    interact.set(location -> false);
    ItemEntityRef item = item(Id.minecraft("wheat"), 16, at(2.5D, 64D, 0.5D));
    target.set(item);

    assertThat(work.act(golem, pickup(item))).isEqualTo(GolemActResult.BLOCKED);

    interact.set(location -> true);
    breakable.set(location -> false);
    assertThat(work.act(golem, pickup(item))).isEqualTo(GolemActResult.BLOCKED);

    assertThat(probedRemaining).isEmpty();
    assertThat(carried.get()).isZero();
    assertThat(removed).doesNotContain(item);
  }

  @Test
  void anItemChangedByAPickupListenerIsLeftAlone() {
    ItemEntityRef item = item(Id.minecraft("wheat"), 16, at(2.5D, 64D, 0.5D));
    target.set(item);
    probes.when(() -> ProtectionProbes.attemptEntityItemPickup(any(LivingRef.class), any(ItemEntityRef.class), anyInt())).thenAnswer(invocation -> {
      item.item().setAmount(3);
      return true;
    });

    assertThat(work.act(golem, pickup(item))).isEqualTo(GolemActResult.FAILED);

    assertThat(carried.get()).isZero();
    assertThat(removed).doesNotContain(item);
  }

  @Test
  void pickingUpFailsForItemsThatAreGoneMovedAwayOrNoLongerCollectable() {
    ItemEntityRef gone = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    assertThat(work.act(golem, pickup(gone))).isEqualTo(GolemActResult.FAILED);

    ItemEntityRef drifted = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    positions.get(drifted).set(at(6.5D, 64D, 0.5D));
    target.set(drifted);
    assertThat(work.act(golem, pickup(drifted))).isEqualTo(GolemActResult.FAILED);

    ItemEntityRef thrown = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    when(thrown.thrower()).thenReturn(STRANGER);
    target.set(thrown);
    assertThat(work.act(golem, pickup(thrown))).isEqualTo(GolemActResult.FAILED);

    ItemEntityRef fine = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    target.set(fine);
    carried.set(64);
    assertThat(work.act(golem, pickup(fine))).isEqualTo(GolemActResult.FAILED);
    assertThat(work.act(golem, absorbTask(fine))).isEqualTo(GolemActResult.FAILED);
    assertThat(probedRemaining).isEmpty();
  }

  @Test
  void absorbingAnOrbAddsItsExperienceToEssenceAndRemovesIt() {
    level.set(2);
    ExperienceOrbRef orb = orb(7, 2, at(2.5D, 64D, 0.5D));
    target.set(orb);

    assertThat(work.act(golem, absorbTask(orb))).isEqualTo(GolemActResult.DONE);

    assertThat(essence.get()).isEqualTo(14D);
    assertThat(removed).contains(orb);
    assertThat(workXp).isEmpty();
  }

  @Test
  void anOrbHoldingMoreThanTheRoomLeftKeepsTheRest() {
    level.set(2);
    essence.set(495D);
    ExperienceOrbRef orb = orb(7, 2, at(2.5D, 64D, 0.5D));
    target.set(orb);

    assertThat(work.act(golem, absorbTask(orb))).isEqualTo(GolemActResult.DONE);

    assertThat(essence.get()).isEqualTo(500D);
    assertThat(removed).doesNotContain(orb);
    verify(orb).setCount(1);
    verify(orb).setExperience(9);
  }

  @Test
  void protectionCanBlockAbsorbingAndOrbsNeedLevelTwoAndRoom() {
    ExperienceOrbRef orb = orb(7, 1, at(2.5D, 64D, 0.5D));
    target.set(orb);
    assertThat(work.act(golem, absorbTask(orb))).isEqualTo(GolemActResult.FAILED);

    level.set(2);
    clock.addAndGet(GathererWork.AREA_CACHE_MILLIS);
    interact.set(location -> false);
    assertThat(work.act(golem, absorbTask(orb))).isEqualTo(GolemActResult.BLOCKED);

    essence.set(500D);
    assertThat(work.act(golem, absorbTask(orb))).isEqualTo(GolemActResult.FAILED);
    interact.set(location -> true);
    assertThat(work.act(golem, absorbTask(orb))).isEqualTo(GolemActResult.FAILED);
    assertThat(removed).doesNotContain(orb);

    essence.set(0D);
    deathSites.record(WORLD, 2.5D, 64D, 0.5D, clock.get(), FIVE_MINUTES);
    assertThat(work.act(golem, absorbTask(orb))).isEqualTo(GolemActResult.FAILED);
    assertThat(essence.get()).isZero();
  }

  @Test
  void absorbingNeedsPermissionToBreakBlocksAtTheOrbsBlock() {
    level.set(2);
    ExperienceOrbRef orb = orb(7, 1, at(2.5D, 64D, 0.5D));
    target.set(orb);
    List<Loc> checked = new ArrayList<>();
    breakable.set(location -> !checked.add(location));

    assertThat(work.act(golem, absorbTask(orb))).isEqualTo(GolemActResult.BLOCKED);

    assertThat(checked).containsExactly(at(2D, 64D, 0D));
    assertThat(essence.get()).isZero();
    assertThat(removed).doesNotContain(orb);
  }

  @Test
  void theMagnetPullsCollectableItemsWithinThreeBlocksTowardTheGolemFromLevelFour() {
    ItemEntityRef near = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    ItemEntityRef far = item(Id.minecraft("wheat"), 1, at(4.0D, 64D, 0.5D));
    ItemEntityRef waiting = item(Id.minecraft("wheat"), 1, at(0.5D, 64D, 2.5D));
    waiting.setPickupDelay(20);

    level.set(3);
    work.tick(golem);
    assertThat(velocities).isEmpty();

    level.set(4);
    clock.addAndGet(GathererWork.AREA_CACHE_MILLIS);
    work.tick(golem);

    assertThat(velocities).containsOnlyKeys(near);
    Vec3 pull = velocities.get(near);
    assertThat(pull.x()).isNegative();
    assertThat(pull.length()).isCloseTo(GathererWork.PULL_SPEED, offset(1.0E-6));
    assertThat(velocities).doesNotContainKeys(far, waiting);
    assertThat(carried.get()).isZero();
  }

  @Test
  void theMagnetPullsNothingWhileTheOwnerHasItSwitchedOff() {
    when(core.magnets(OWNER)).thenReturn(false);
    ItemEntityRef near = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    level.set(4);

    work.tick(golem);

    assertThat(velocities).isEmpty();
    assertThat(removed).doesNotContain(near);

    when(core.magnets(OWNER)).thenReturn(true);
    work.tick(golem);

    assertThat(velocities).containsOnlyKeys(near);
  }

  @Test
  void orbsAreLeftForTheOwnerWhileTheyHaveAbsorbingSwitchedOff() {
    when(core.absorbsOrbs(OWNER)).thenReturn(false);
    level.set(5);
    ExperienceOrbRef close = orb(5, 1, at(0.5D, 64D, 1.0D));
    ExperienceOrbRef farther = orb(7, 1, at(2.5D, 64D, 0.5D));

    assertThat(work.seek(golem)).isEmpty();
    work.tick(golem);
    target.set(farther);
    assertThat(work.act(golem, absorbTask(farther))).isEqualTo(GolemActResult.FAILED);

    assertThat(removed).doesNotContain(close, farther);
    assertThat(essence.get()).isZero();

    when(core.absorbsOrbs(OWNER)).thenReturn(true);
    assertThat(work.act(golem, absorbTask(farther))).isEqualTo(GolemActResult.DONE);
    assertThat(removed).contains(farther);
  }

  @Test
  void theMagnetLeavesItemsAloneWhereTheOwnerMayNotInteractOrWhenTheGolemIsFull() {
    level.set(4);
    item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    interact.set(location -> false);

    work.tick(golem);
    assertThat(velocities).isEmpty();

    interact.set(location -> true);
    carried.set(64);
    work.tick(golem);
    assertThat(velocities).isEmpty();
  }

  @Test
  void theMagnetLeavesItemsAloneWhereTheOwnerMayNotBreakBlocksAtTheItemsBlock() {
    level.set(4);
    ItemEntityRef guarded = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    ItemEntityRef open = item(Id.minecraft("wheat"), 1, at(0.5D, 64D, 2.5D));
    breakable.set(location -> location.x() != 2D || location.z() != 0D);

    work.tick(golem);

    assertThat(velocities).containsOnlyKeys(open).doesNotContainKey(guarded);
  }

  @Test
  void levelFivePicksUpItemsWithinOneAndAHalfBlocksAtOnce() {
    level.set(5);
    ItemEntityRef close = item(Id.minecraft("wheat"), 8, at(1.5D, 64D, 0.5D));
    ItemEntityRef pulled = item(Id.minecraft("wheat"), 8, at(3.0D, 64D, 0.5D));

    work.tick(golem);

    assertThat(removed).contains(close);
    assertThat(carried.get()).isEqualTo(8);
    assertThat(velocities).containsOnlyKeys(pulled);
    assertThat(workXp).containsExactly(0.5D);
  }

  @Test
  void instantPickupTakesAFewItemsPerPulseAndAbsorbsNearbyOrbs() {
    level.set(5);
    for (int i = 0; i < GathererWork.PICKUPS_PER_TICK + 2; i++) {
      item(Id.minecraft("wheat"), 1, at(0.5D + i * 0.1D, 64D, 1.5D));
    }
    ExperienceOrbRef orb = orb(5, 1, at(0.5D, 64D, 1.0D));

    work.tick(golem);

    assertThat(carried.get()).isEqualTo(GathererWork.PICKUPS_PER_TICK);
    assertThat(removed).contains(orb);
    assertThat(essence.get()).isEqualTo(5D);
  }

  @Test
  void aFullGathererWithAFullEssenceStoreLooksForNothingWhileTicking() {
    level.set(5);
    item(Id.minecraft("wheat"), 1, at(1.5D, 64D, 0.5D));
    carried.set(64);
    essence.set(1500D);

    work.tick(golem);

    verify(world, never()).entitiesIn(any(Box.class), any());
  }

  @Test
  void theMagnetPullsOnlyWhileTheGolemStandsInItsAreaWhereTheOwnerMayInteract() {
    level.set(4);
    ItemEntityRef item = item(Id.minecraft("wheat"), 1, at(9.5D, 64D, 0.5D));
    positions.get(body).set(at(11.0D, 64D, 0.5D));

    work.tick(golem);
    assertThat(velocities).isEmpty();

    positions.get(body).set(at(8.0D, 64D, 0.5D));
    Loc standing = at(8D, 64D, 0D);
    interact.set(location -> location.distanceSquared(standing) > 1.0E-6D);
    work.tick(golem);
    assertThat(velocities).isEmpty();

    interact.set(location -> true);
    work.tick(golem);
    assertThat(velocities).containsOnlyKeys(item);
  }

  @Test
  void magnetAndInstantPickupFollowTheCollectionNodeFilter() {
    level.set(5);
    collectionNode(new NodeKey(WORLD, 0, 63, 0, BlockFace.UP), NodeRecord.builder(OWNER, NodeType.COLLECTION, BlockFace.UP).area(NodeCuboid.symmetric(3, 1, 3))
        .filterItems(List.of(GolemTestItems.stack(Id.minecraft("carrot"), 1))).build());
    ItemEntityRef closeWheat = item(Id.minecraft("wheat"), 1, at(1.0D, 64D, 0.5D));
    ItemEntityRef closeCarrot = item(Id.minecraft("carrot"), 1, at(0.5D, 64D, 1.5D));
    ItemEntityRef farWheat = item(Id.minecraft("wheat"), 1, at(2.9D, 64D, 0.5D));
    ItemEntityRef farCarrot = item(Id.minecraft("carrot"), 1, at(0.5D, 64D, 2.9D));

    work.tick(golem);

    assertThat(removed).contains(closeCarrot).doesNotContain(closeWheat, farWheat);
    assertThat(carried.get()).isEqualTo(1);
    assertThat(velocities).containsOnlyKeys(farCarrot);
  }

  @Test
  void instantPickupCountsEveryAttemptAndPassesOverItemsTheGolemSkips() {
    level.set(5);
    probe.set(false);
    ItemEntityRef reserved = item(Id.minecraft("wheat"), 1, at(0.5D, 64D, 0.6D));
    skipped.add(reserved.uuid());
    for (int i = 0; i < GathererWork.PICKUPS_PER_TICK + 2; i++) {
      item(Id.minecraft("wheat"), 1, at(0.5D + i * 0.1D, 64D, 1.5D));
    }

    work.tick(golem);

    assertThat(probedItems).hasSize(GathererWork.PICKUPS_PER_TICK).doesNotContain(reserved);
    assertThat(carried.get()).isZero();
  }

  @Test
  void levelFourWithAFullLoadLooksForNothingEvenWithEssenceRoom() {
    level.set(4);
    item(Id.minecraft("wheat"), 1, at(1.5D, 64D, 0.5D));
    orb(5, 1, at(0.5D, 64D, 1.0D));
    carried.set(64);

    work.tick(golem);

    verify(world, never()).entitiesIn(any(Box.class), any());
  }

  @Test
  void aFullGathererThatOnlyAbsorbsSkipsTheMagnetProtectionQueryAndTheItemSearch() {
    level.set(5);
    item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    ExperienceOrbRef orb = orb(5, 1, at(0.5D, 64D, 1.0D));
    carried.set(64);
    List<Loc> queried = new ArrayList<>();
    interact.set(location -> queried.add(location));

    work.tick(golem);

    assertThat(removed).contains(orb);
    assertThat(essence.get()).isEqualTo(5D);
    assertThat(queried).containsExactly(at(0D, 64D, 1D));
    verify(world, times(1)).entitiesIn(any(Box.class), any());
  }

  @Test
  void aSwitchedOffCollectionNodePausesGatheringInsteadOfFallingBackToHome() {
    BlockRef anchor = mock(BlockRef.class);
    when(anchor.world()).thenReturn(world);
    when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
    when(world.blockAt(anyInt(), anyInt(), anyInt())).thenReturn(anchor);
    collectionNode(new NodeKey(WORLD, 10, 64, 0, BlockFace.UP),
        NodeRecord.builder(OWNER, NodeType.COLLECTION, BlockFace.UP).redstone(RedstoneMode.POWERED).build());
    ItemEntityRef item = item(Id.minecraft("wheat"), 1, at(1.0D, 64D, 0.5D));

    assertThat(work.seek(golem)).isEmpty();

    level.set(5);
    work.tick(golem);
    assertThat(removed).doesNotContain(item);
    assertThat(carried.get()).isZero();
  }

  @Test
  void tickingBelowLevelFourLooksForNothing() {
    level.set(3);
    item(Id.minecraft("wheat"), 1, at(1.5D, 64D, 0.5D));

    work.tick(golem);

    verify(world, never()).entitiesIn(any(Box.class), any());
    assertThat(carried.get()).isZero();
  }

  @Test
  void anUnknownTaskOrTargetFails() {
    ItemEntityRef item = item(Id.minecraft("wheat"), 1, at(2.5D, 64D, 0.5D));
    target.set(item);

    assertThat(work.act(golem, GolemTask.builder("dig", GolemTarget.entity(item)).build())).isEqualTo(GolemActResult.FAILED);
    assertThat(carried.get()).isZero();
  }

  @Test
  void aReactSuperStackIsSoughtAsOneItem() {
    ItemEntityRef bundle = item(ReactBundles.superStack(wheat(4), carrot(3)), at(2.5D, 64D, 0.5D));

    assertThat(work.seek(golem)).hasValueSatisfying(task -> {
      assertThat(task.type()).isEqualTo(GathererWork.PICKUP);
      assertThat(task.target().entity()).isEqualTo(bundle.uuid());
    });
  }

  @Test
  void aSuperStackWithNothingToUnpackIsNeverSoughtOrTaken() {
    ItemEntityRef hollow = item(ReactBundles.superStack(), at(2.5D, 64D, 0.5D));
    target.set(hollow);

    assertThat(work.seek(golem)).isEmpty();
    assertThat(work.act(golem, pickup(hollow))).isEqualTo(GolemActResult.FAILED);

    assertThat(carriedStacks).isEmpty();
    assertThat(removed).doesNotContain(hollow);
  }

  @Test
  void pickingUpASuperStackTakesTheItemsAndRemovesTheEmptyBundle() {
    ItemEntityRef bundle = item(ReactBundles.superStack(wheat(4), carrot(3)), at(2.5D, 64D, 0.5D));
    target.set(bundle);

    assertThat(work.act(golem, pickup(bundle))).isEqualTo(GolemActResult.DONE);

    assertThat(ReactBundles.summary(carriedStacks)).containsExactly("WHEATx4", "CARROTx3");
    assertThat(carriedStacks).noneMatch(stack -> Id.minecraft("bundle").equals(stack.type()));
    assertThat(carried.get()).isEqualTo(7);
    assertThat(removed).contains(bundle);
    assertThat(dropped).isEmpty();
    assertThat(probedRemaining).containsExactly(0);
    assertThat(probedItems).containsExactly(bundle);
    assertThat(workXp).containsExactly(0.5D);
  }

  @Test
  void aSuperStackBiggerThanTheRoomKeepsTheRestAsASuperStackInOrder() {
    capacity.set(10);
    ItemEntityRef bundle = item(ReactBundles.superStack(wheat(4), carrot(4), GolemTestItems.stack(Id.minecraft("diamond"), 6)), at(2.5D, 64D, 0.5D));
    target.set(bundle);

    assertThat(work.act(golem, pickup(bundle))).isEqualTo(GolemActResult.DONE);

    assertThat(ReactBundles.summary(carriedStacks)).containsExactly("WHEATx4", "CARROTx4", "DIAMONDx2");
    assertThat(carried.get()).isEqualTo(10);
    assertThat(removed).doesNotContain(bundle);
    assertThat(ReactSuperStacks.isSuperStack(bundle.item())).isTrue();
    assertThat(ReactBundles.lore(bundle.item())).containsExactly(ReactBundles.MARKER);
    assertThat(ReactBundles.summary(ReactBundles.contents(bundle.item()))).containsExactly("DIAMONDx4");
    assertThat(dropped).isEmpty();
  }

  @Test
  void aSuperStackTheGolemCannotTakeAnythingFromIsLeftWhole() {
    carried.set(64);
    ItemEntityRef bundle = item(ReactBundles.superStack(wheat(4)), at(2.5D, 64D, 0.5D));
    target.set(bundle);
    ItemRef before = bundle.item();

    assertThat(work.act(golem, pickup(bundle))).isEqualTo(GolemActResult.FAILED);

    assertThat(carriedStacks).isEmpty();
    assertThat(bundle.item()).isSameAs(before);
    assertThat(removed).doesNotContain(bundle);
    assertThat(probedRemaining).isEmpty();
  }

  @Test
  void leftoversAReplacementBundleCannotHoldAreDroppedAsPlainItems() {
    capacity.set(5);
    ItemEntityRef bundle = item(ReactBundles.rejecting(wheat(4), carrot(4), GolemTestItems.stack(Id.minecraft("diamond"), 2)), at(2.5D, 64D, 0.5D));
    target.set(bundle);

    assertThat(work.act(golem, pickup(bundle))).isEqualTo(GolemActResult.DONE);

    assertThat(ReactBundles.summary(carriedStacks)).containsExactly("WHEATx4", "CARROTx1");
    assertThat(removed).contains(bundle);
    assertThat(ReactBundles.summary(dropped)).containsExactly("CARROTx3", "DIAMONDx2");
    assertThat(dropped).noneMatch(stack -> Id.minecraft("bundle").equals(stack.type()));
  }

  @Test
  void aBundleIsOnlyUnpackedWhileReactIsEnabledAndTheMarkerIsExact() {
    ItemEntityRef lookalike = item(ReactBundles.bundle(List.of("REACT SUPER STACK", "mine"), 1, wheat(4)), at(1.5D, 64D, 0.5D));
    target.set(lookalike);

    assertThat(work.act(golem, pickup(lookalike))).isEqualTo(GolemActResult.DONE);
    assertThat(carriedStacks).extracting(ItemRef::type).containsExactly(Id.minecraft("bundle"));
    assertThat(removed).contains(lookalike);

    carriedStacks.clear();
    reactEnabled.set(false);
    ItemEntityRef bundle = item(ReactBundles.superStack(wheat(4)), at(2.5D, 64D, 0.5D));
    target.set(bundle);
    assertThat(work.act(golem, pickup(bundle))).isEqualTo(GolemActResult.DONE);
    assertThat(carriedStacks).extracting(ItemRef::type).containsExactly(Id.minecraft("bundle"));
    assertThat(removed).contains(bundle);
  }

  @Test
  void theProtectionProbeAndTheClaimCheckStillGuardASuperStack() {
    ItemEntityRef bundle = item(ReactBundles.superStack(wheat(4)), at(2.5D, 64D, 0.5D));
    target.set(bundle);
    probe.set(false);

    assertThat(work.act(golem, pickup(bundle))).isEqualTo(GolemActResult.BLOCKED);
    assertThat(probedRemaining).containsExactly(0);

    probe.set(true);
    interact.set(location -> false);
    assertThat(work.act(golem, pickup(bundle))).isEqualTo(GolemActResult.BLOCKED);
    interact.set(location -> true);
    breakable.set(location -> false);
    assertThat(work.act(golem, pickup(bundle))).isEqualTo(GolemActResult.BLOCKED);

    assertThat(probedRemaining).containsExactly(0);
    assertThat(carriedStacks).isEmpty();
    assertThat(removed).doesNotContain(bundle);
    assertThat(ReactBundles.summary(ReactBundles.contents(bundle.item()))).containsExactly("WHEATx4");
  }

  @Test
  void aSuperStackFollowsTheEligibilityAndDeathSiteRules() {
    ItemEntityRef thrown = item(ReactBundles.superStack(wheat(4)), at(2.5D, 64D, 0.5D));
    when(thrown.thrower()).thenReturn(STRANGER);
    ItemEntityRef waiting = item(ReactBundles.superStack(wheat(4)), at(1.5D, 64D, 0.5D));
    waiting.setPickupDelay(10);
    ItemEntityRef grave = item(ReactBundles.superStack(wheat(4)), at(0.5D, 64D, 3.5D));
    deathSites.record(WORLD, 0.5D, 64D, 3.5D, clock.get(), FIVE_MINUTES);

    assertThat(work.seek(golem)).isEmpty();
    target.set(thrown);
    assertThat(work.act(golem, pickup(thrown))).isEqualTo(GolemActResult.FAILED);
    target.set(waiting);
    assertThat(work.act(golem, pickup(waiting))).isEqualTo(GolemActResult.FAILED);
    target.set(grave);
    assertThat(work.act(golem, pickup(grave))).isEqualTo(GolemActResult.FAILED);

    assertThat(carriedStacks).isEmpty();
  }

  @Test
  void instantPickupUnpacksASuperStackWithinReach() {
    level.set(5);
    ItemEntityRef bundle = item(ReactBundles.superStack(wheat(4), carrot(3)), at(1.0D, 64D, 0.5D));

    work.tick(golem);

    assertThat(ReactBundles.summary(carriedStacks)).containsExactly("WHEATx4", "CARROTx3");
    assertThat(removed).contains(bundle);
    assertThat(velocities).isEmpty();
  }

  @Test
  void theMagnetPullsASuperStackTowardTheGolemWithoutUnpackingIt() {
    level.set(4);
    ItemEntityRef bundle = item(ReactBundles.superStack(wheat(4)), at(2.5D, 64D, 0.5D));

    work.tick(golem);

    assertThat(velocities).containsOnlyKeys(bundle);
    assertThat(carriedStacks).isEmpty();
    assertThat(removed).doesNotContain(bundle);
  }

  @Test
  void aCollectionNodeFilterAppliesToWhatIsInsideASuperStack() {
    level.set(5);
    collectionNode(new NodeKey(WORLD, 0, 63, 0, BlockFace.UP), NodeRecord.builder(OWNER, NodeType.COLLECTION, BlockFace.UP).area(NodeCuboid.symmetric(3, 1, 3))
        .filterItems(List.of(GolemTestItems.stack(Id.minecraft("carrot"), 1))).build());
    ItemEntityRef mixed = item(ReactBundles.superStack(wheat(2), carrot(3), GolemTestItems.stack(Id.minecraft("diamond"), 1)), at(1.0D, 64D, 0.5D));
    ItemEntityRef wheatOnly = item(ReactBundles.superStack(wheat(5)), at(0.5D, 64D, 1.5D));

    work.tick(golem);

    assertThat(ReactBundles.summary(carriedStacks)).containsExactly("CARROTx3");
    assertThat(removed).doesNotContain(mixed, wheatOnly);
    assertThat(ReactBundles.summary(ReactBundles.contents(mixed.item()))).containsExactly("WHEATx2", "DIAMONDx1");
    assertThat(ReactBundles.summary(ReactBundles.contents(wheatOnly.item()))).containsExactly("WHEATx5");
  }

  @Test
  void aSuperStackNeverReachesTheCarryWhateverTheRoom() {
    for (int room = 0; room <= 12; room++) {
      carried.set(64 - room);
      carriedStacks.clear();
      ItemEntityRef bundle = item(ReactBundles.superStack(wheat(4), carrot(4), GolemTestItems.stack(Id.minecraft("diamond"), 4)), at(2.5D, 64D, 0.5D));
      target.set(bundle);

      work.act(golem, pickup(bundle));

      assertThat(carriedStacks).as("room %d", room).noneMatch(stack -> Id.minecraft("bundle").equals(stack.type()));
      int left = removed.contains(bundle) ? 0 : ReactBundles.contents(bundle.item()).stream().mapToInt(ItemRef::amount).sum();
      assertThat(carriedStacks.stream().mapToInt(ItemRef::amount).sum() + left).as("room %d", room).isEqualTo(12);
    }
  }

  private static ItemRef wheat(int amount) {
    return GolemTestItems.stack(Id.minecraft("wheat"), amount);
  }

  private static ItemRef carrot(int amount) {
    return GolemTestItems.stack(Id.minecraft("carrot"), amount);
  }

  private GolemTask pickup(EntityRef entity) {
    return GolemTask.builder(GathererWork.PICKUP, GolemTarget.entity(entity)).build();
  }

  private GolemTask absorbTask(EntityRef entity) {
    return GolemTask.builder(GathererWork.ABSORB, GolemTarget.entity(entity)).build();
  }

  private void collectionNode(NodeKey key, NodeRecord record) {
    nodes.add(new NodeIndex.Entry(key, record));
  }

  private void tide(double bonus) {
    GolemRunes.Augments fixed = new GolemRunes.Augments() {
      @Override
      public List<String> describe(GolemRune rune, GolemMastery.Perks perks) {
        return List.of();
      }

      @Override
      public Set<GolemRuneType> blocked(GolemBody body) {
        return Set.of();
      }

      @Override
      public List<String> describeSlotted(List<GolemRune> runes, GolemRuneLayout layout, int index, GolemMastery.Perks perks) {
        return List.of();
      }

      @Override
      public GolemRuneLayout layout(GolemBody body, UUID owner, boolean masterwork) {
        return GolemRuneLayout.NONE;
      }

      @Override
      public GolemRuneEffects effects(GolemHandle ignored) {
        return new GolemRuneEffects(bonus, 0, 1D, 0D);
      }
    };
    GolemRunes.register(fixed);
    augments.add(fixed);
  }

  private ItemEntityRef item(Id type, int amount, Loc location) {
    return item(GolemTestItems.stack(type, amount), location);
  }

  private ItemEntityRef item(ItemRef held, Loc location) {
    ItemEntityRef item = mock(ItemEntityRef.class, withSettings().strictness(Strictness.LENIENT));
    AtomicReference<Loc> where = new AtomicReference<>(location);
    AtomicReference<ItemRef> stack = new AtomicReference<>(held);
    AtomicInteger delay = new AtomicInteger();
    UUID id = UUID.randomUUID();
    positions.put(item, where);
    when(item.uuid()).thenReturn(id);
    when(item.world()).thenReturn(world);
    when(item.location()).thenAnswer(invocation -> where.get());
    when(item.item()).thenAnswer(invocation -> stack.get());
    doAnswer(invocation -> {
      stack.set(invocation.getArgument(0));
      return null;
    }).when(item).setItem(any());
    when(item.pickupDelay()).thenAnswer(invocation -> delay.get());
    doAnswer(invocation -> {
      delay.set(invocation.getArgument(0));
      return null;
    }).when(item).setPickupDelay(anyInt());
    when(item.canPlayerPickup()).thenReturn(true);
    when(item.canMobPickup()).thenReturn(true);
    when(item.isValid()).thenAnswer(invocation -> !removed.contains(item));
    entityLifecycle(item);
    return item;
  }

  private ExperienceOrbRef orb(int experience, int count, Loc location) {
    ExperienceOrbRef orb = mock(ExperienceOrbRef.class, withSettings().strictness(Strictness.LENIENT));
    AtomicReference<Loc> where = new AtomicReference<>(location);
    UUID id = UUID.randomUUID();
    positions.put(orb, where);
    when(orb.uuid()).thenReturn(id);
    when(orb.world()).thenReturn(world);
    when(orb.location()).thenAnswer(invocation -> where.get());
    when(orb.experience()).thenReturn(experience);
    when(orb.count()).thenReturn(count);
    when(orb.isValid()).thenAnswer(invocation -> !removed.contains(orb));
    entityLifecycle(orb);
    return orb;
  }

  private InventoryRef hopper(int x, int y, int z, ItemRef... contents) {
    InventoryRef inventory = items.inventory(5, contents);
    BlockRef block = mock(BlockRef.class, withSettings().strictness(Strictness.LENIENT));
    when(block.type()).thenReturn(Id.minecraft("hopper"));
    when(block.world()).thenReturn(world);
    when(block.x()).thenReturn(x);
    when(block.y()).thenReturn(y);
    when(block.z()).thenReturn(z);
    when(block.location()).thenReturn(new Loc(world, x, y, z));
    when(block.container()).thenReturn(inventory);
    when(world.isChunkLoaded(x >> 4, z >> 4)).thenReturn(true);
    when(world.blockEntities(x >> 4, z >> 4)).thenReturn(List.of(block));
    when(world.blockAt(x, y, z)).thenReturn(block);
    when(golem.container(block)).thenReturn(Optional.of(inventory));
    return inventory;
  }

  private EntityRef chestMinecart(Loc location, ItemRef... contents) {
    InventoryRef inventory = items.inventory(27, contents);
    EntityRef cart = mock(EntityRef.class, withSettings().strictness(Strictness.LENIENT));
    UUID id = UUID.randomUUID();
    positions.put(cart, new AtomicReference<>(location));
    when(cart.uuid()).thenReturn(id);
    when(cart.type()).thenReturn(Id.minecraft("chest_minecart"));
    when(cart.world()).thenReturn(world);
    when(cart.location()).thenReturn(location);
    when(cart.isValid()).thenReturn(true);
    when(cart.storage()).thenReturn(inventory);
    nearby.add(cart);
    return cart;
  }

  private void entityLifecycle(EntityRef entity) {
    doAnswer(invocation -> {
      removed.add(entity);
      nearby.remove(entity);
      return null;
    }).when(entity).remove();
    doAnswer(invocation -> {
      velocities.put(entity, invocation.getArgument(0));
      return null;
    }).when(entity).setVelocity(any(Vec3.class));
    nearby.add(entity);
  }

  private GolemHandle handle() {
    GolemState state = mock(GolemState.class, withSettings().strictness(Strictness.LENIENT));
    when(state.home()).thenAnswer(invocation -> home.get());
    when(state.channels()).thenReturn(ChannelMask.NONE);
    when(state.cores()).thenReturn(List.of(GolemCoreType.GATHERER));
    when(state.essence()).thenAnswer(invocation -> essence.get());
    when(state.essencePoints()).thenAnswer(invocation -> (int) Math.floor(essence.get()));
    GolemHandle bound = mock(GolemHandle.class, withSettings().strictness(Strictness.LENIENT));
    UUID id = UUID.randomUUID();
    when(bound.id()).thenReturn(id);
    when(bound.owner()).thenReturn(OWNER);
    when(bound.body()).thenReturn(GolemBody.IRON);
    when(bound.core()).thenReturn(GolemCoreType.GATHERER);
    when(bound.entity()).thenReturn(body);
    when(bound.state()).thenReturn(state);
    doAnswer(invocation -> {
      essence.set(invocation.getArgument(0));
      return null;
    }).when(bound).setEssence(anyDouble());
    return bound;
  }

  private GolemContext context() {
    GolemContext context = mock(GolemContext.class, withSettings().strictness(Strictness.LENIENT));
    when(context.handle()).thenReturn(handle);
    when(context.golem()).thenReturn(body);
    when(context.owner()).thenReturn(owner);
    when(context.world()).thenReturn(world);
    when(context.core()).thenReturn(GolemCoreType.GATHERER);
    when(context.nowMillis()).thenAnswer(invocation -> clock.get());
    when(context.home()).thenAnswer(invocation -> homeLocation());
    when(context.workRadius()).thenAnswer(invocation -> workRadius.get());
    when(context.inWorkRadius(any(Loc.class))).thenAnswer(invocation -> {
      Loc location = invocation.getArgument(0);
      return location.world() == world && location.distance(homeLocation()) <= workRadius.get();
    });
    when(context.skips(any(GolemTask.class))).thenAnswer(invocation -> skipped.contains(invocation.<GolemTask>getArgument(0).target().entity()));
    when(context.targetEntity()).thenAnswer(invocation -> Optional.ofNullable(target.get()).filter(entity -> !removed.contains(entity)));
    when(context.capacity()).thenAnswer(invocation -> capacity.get());
    when(context.carried()).thenAnswer(invocation -> carried.get());
    when(context.room()).thenAnswer(invocation -> Math.max(0, capacity.get() - carried.get()));
    when(context.carry(any(ItemRef.class))).thenAnswer(invocation -> {
      ItemRef stack = invocation.getArgument(0);
      int taking = Math.min(stack.amount(), Math.max(0, capacity.get() - carried.get()));
      if (taking > 0) {
        ItemRef taken = stack.copy();
        taken.setAmount(taking);
        carriedStacks.add(taken);
      }
      carried.addAndGet(taking);
      if (taking == stack.amount()) {
        return Optional.empty();
      }
      ItemRef rest = stack.copy();
      rest.setAmount(stack.amount() - taking);
      return Optional.of(rest);
    });
    when(context.canInteract(any(Loc.class))).thenAnswer(invocation -> interact.get().test(invocation.getArgument(0)));
    when(context.canBreak(any(Loc.class))).thenAnswer(invocation -> breakable.get().test(invocation.getArgument(0)));
    doAnswer(invocation -> {
      workXp.add(invocation.getArgument(0));
      return null;
    }).when(context).workXp(anyDouble());
    return context;
  }

  private Loc homeLocation() {
    GolemAnchor anchor = home.get();
    return new Loc(world, anchor.x() + 0.5D, anchor.y(), anchor.z() + 0.5D);
  }

  private Loc at(double x, double y, double z) {
    return new Loc(world, x, y, z);
  }

  private WorldRef world(UUID id) {
    WorldRef created = mock(WorldRef.class, withSettings().strictness(Strictness.LENIENT));
    when(created.uid()).thenReturn(id);
    when(created.dropItemNaturally(any(Vec3.class), any(ItemRef.class))).thenAnswer(invocation -> {
      dropped.add(invocation.getArgument(1));
      return mock(ItemEntityRef.class);
    });
    when(created.entitiesIn(any(Box.class), any())).thenAnswer(invocation -> {
      Box box = invocation.getArgument(0);
      Predicate<EntityRef> filter = invocation.getArgument(1);
      List<EntityRef> found = new ArrayList<>();
      for (EntityRef entity : nearby) {
        Loc location = positions.get(entity).get();
        if (location.world() == created && box.contains(location.position()) && filter.test(entity)) {
          found.add(entity);
        }
      }
      return found;
    });
    return created;
  }
}
