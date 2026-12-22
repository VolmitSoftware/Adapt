package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.testkit.PlacedAdaptations;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemPacking;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.content.golem.GolemSettings;
import art.arcane.adapt.content.golem.GolemSnapshot;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.item.OwnerBoundDrop;
import art.arcane.adapt.content.golem.item.PackedGolem;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GolemStasisTest extends AdaptTestBase {
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-00000000c1a1");
  private static final double MAX_HEALTH = 100D;
  private static final long SECOND = 1_000L;
  private static final ItemRef EMPTY = FakeItem.empty();

  private final Deque<Runnable> golemTicks = new ArrayDeque<>();
  private final AtomicBoolean playerReachable = new AtomicBoolean(true);
  private final AtomicBoolean failingShows = new AtomicBoolean();
  private final AtomicBoolean doubleDelivery = new AtomicBoolean();
  private final List<PackShow> shows = new ArrayList<>();
  private final List<DeployRite> statues = new ArrayList<>();
  private GolemStasis adaptation;
  private MockedStatic<GolemancyRuntime> runtime;
  private MockedStatic<AdaptApi> scheduling;
  private final AdaptScheduler adaptScheduler = mock(AdaptScheduler.class);
  private MockedStatic<GolemVitals> vitals;
  private MockedStatic<GolemItems> items;
  private MockedStatic<OwnerBoundDrop> drops;
  private WorldRef world;
  private PlayerRef player;
  private PlayerInventoryRef inventory;
  private ItemRef crook;
  private GolemRegistry registry;
  private ItemRef dormantStack;

  @BeforeEach
  void construct() {
    world = mock(WorldRef.class);
    lenient().when(world.uid()).thenReturn(WORLD);
    player = mock(PlayerRef.class);
    inventory = mock(PlayerInventoryRef.class);
    crook = mock(ItemRef.class);
    lenient().when(player.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(player.name()).thenReturn("Alex");
    lenient().when(player.inventory()).thenReturn(inventory);
    lenient().when(player.world()).thenReturn(world);
    lenient().when(player.location()).thenReturn(new Loc(world, 0.5D, 64D, 0.5D));
    lenient().when(player.isOnline()).thenReturn(true);
    lenient().when(player.isValid()).thenReturn(true);
    lenient().when(inventory.mainHand()).thenReturn(crook);
    lenient().when(inventory.addItem(any(ItemRef.class))).thenReturn(List.of());
    registry = mock(GolemRegistry.class);
    runtime = mockStatic(GolemancyRuntime.class);
    runtime.when(GolemancyRuntime::settings).thenReturn(GolemSettings.defaults());
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(GolemancyRuntime::reveal).thenReturn(Optional.empty());
    scheduling = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    scheduling.when(AdaptApi::scheduler).thenReturn(adaptScheduler);
    when(adaptScheduler.owns(any(EntityRef.class))).thenReturn(true);
    when(adaptScheduler.runEntity(any(EntityRef.class), any(Runnable.class))).thenReturn(true);
    when(adaptScheduler.runEntity(any(EntityRef.class), any(Runnable.class), anyLong())).thenReturn(true);
    when(adaptScheduler.runEntity(any(EntityRef.class), any(Runnable.class), any(Runnable.class))).thenAnswer(invocation -> {
      if (invocation.getArgument(0) == player && !playerReachable.get()) {
        return false;
      }
      invocation.<Runnable>getArgument(1).run();
      return true;
    });
    when(adaptScheduler.runEntity(any(EntityRef.class), any(Runnable.class), anyLong(), any(Runnable.class))).thenAnswer(invocation -> {
      golemTicks.add(invocation.getArgument(1));
      return true;
    });
    when(adaptScheduler.runAt(any(Loc.class), any(Runnable.class))).thenAnswer(invocation -> {
      invocation.<Runnable>getArgument(1).run();
      return true;
    });
    vitals = mockStatic(GolemVitals.class);
    vitals.when(() -> GolemVitals.maxHealth(any())).thenReturn(MAX_HEALTH);
    ItemOps itemOps = mock(ItemOps.class);
    lenient().when(itemOps.empty()).thenReturn(EMPTY);
    lenient().when(AdaptCore.platform().host().items()).thenReturn(itemOps);
    items = mockStatic(GolemItems.class, CALLS_REAL_METHODS);
    dormantStack = mock(ItemRef.class);
    items.when(() -> GolemItems.kindOf(crook)).thenReturn(Optional.of(GolemItemKind.CROOK));
    drops = mockStatic(OwnerBoundDrop.class);
    adaptation = PlacedAdaptations.on(SkillGolemancy.ID, GolemStasis::new);
  }

  @AfterEach
  void close() {
    drops.close();
    items.close();
    vitals.close();
    scheduling.close();
    runtime.close();
  }

  @Test
  void defaultsMatchTheBrief() {
    GolemStasis.Config config = new GolemStasis.Config();

    assertThat(config.channelSecondsByLevel).containsExactly(1.5D, 0D, 0D);
    assertThat(config.channelAbortDistance).isEqualTo(4D);
    assertThat(config.packedHealLevel).isEqualTo(2);
    assertThat(config.packedHealAmount).isEqualTo(1D);
    assertThat(config.packedHealIntervalSeconds).isEqualTo(10);
    assertThat(config.recallLevel).isEqualTo(3);
    assertThat(config.recallCooldownSeconds).isEqualTo(60);
    assertThat(config.requires).containsExactly("adapt:golem/animus_binding@2");
    assertThat(config.maxLevel).isEqualTo(3);
  }

  @Test
  void configurationLoadsWithThreeLevelsAndRegistersItsPackerOnlyAtRuntime() {
    assertThat(ComponentHost.of(adaptation).reloadConfigFromDisk(false)).isTrue();
    assertThat(adaptation.getId().toString()).isEqualTo("adapt:golem/stasis");
    assertThat(adaptation.getMaxLevel()).isEqualTo(3);
    for (int level = 1; level <= adaptation.getMaxLevel(); level++) {
      assertThat(adaptation.getCostFor(level)).as("cost at level %s", level).isPositive();
    }
    assertThat(GolemPacking.packer()).isEmpty();

    adaptation.onRuntimeActivated();
    try {
      assertThat(GolemPacking.packer()).isPresent();
    } finally {
      adaptation.unregister();
    }
    assertThat(GolemPacking.packer()).isEmpty();
  }

  @Test
  void loadingClampsTheChannelDistancesIntervalsAndCooldown() {
    String toml = "channelSecondsByLevel = [-2.0, 99.0, 0.5]\nchannelAbortDistance = -1.0\npackedHealAmount = -3.0\n"
        + "packedHealIntervalSeconds = 0\nrecallCooldownSeconds = -5\n";
    assertThat(ComponentHost.of(adaptation).reloadConfigSnapshot(toml, dataFolder.toPath().resolve("clamp.toml").toFile(), false)).isTrue();

    GolemStasis.Config config = adaptation.getConfig();
    assertThat(config.channelSecondsByLevel).containsExactly(0D, 30D, 0.5D);
    assertThat(config.channelAbortDistance).isZero();
    assertThat(config.packedHealAmount).isZero();
    assertThat(config.packedHealIntervalSeconds).isEqualTo(1);
    assertThat(config.recallCooldownSeconds).isZero();
  }

  @Test
  void loadingCapsTheRecallCooldownAtSixtySeconds() {
    assertThat(ComponentHost.of(adaptation).reloadConfigSnapshot("recallCooldownSeconds = 500\n", dataFolder.toPath().resolve("cap.toml").toFile(), false)).isTrue();

    assertThat(adaptation.getConfig().recallCooldownSeconds).isEqualTo(60);
  }

  @Test
  void everyLevelShowsItsPackingHealingAndRecall() {
    String awaken = "+ Place a Dormant Golem to Awaken It";
    assertThat(lore(1)).containsExactly("* 1.5 Seconds to Pack a Golem", awaken);
    assertThat(lore(2)).containsExactly("+ Instant Packing", awaken, "+ 1 Health Healed While Packed", "* 10 Seconds Between Packed Heals");
    assertThat(lore(3)).containsExactly("+ Instant Packing", awaken, "+ 1 Health Healed While Packed", "* 10 Seconds Between Packed Heals",
        "+ Pocket Roster: Recall Golems from the Roster", "* 60 Seconds Between Recalls");
  }

  @Test
  void levelOneStartsAChannelWhileHigherLevelsPackAtOnce() {
    Packable packable = packable();
    GolemStasis channeling = learned(1);
    doNothing().when(channeling).channel(any(), any(), anyInt());
    when(registry.pack(eq(packable.handle), any(), anyLong())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));

    channeling.pack(player, packable.handle);
    verify(channeling).channel(player, packable.handle, 30);
    verify(registry, never()).pack(any(), any(), anyLong());

    GolemStasis instant = learned(2);
    instant.pack(player, packable.handle);
    verify(instant, never()).channel(any(), any(), anyInt());
    verify(registry).pack(eq(packable.handle), any(), anyLong());
  }

  @Test
  void aPackDelegatesItsDurableHandoverBeforeEffects() {
    Packable packable = packable();
    GolemStasis learned = learned(2);

    learned.pack(player, packable.handle);

    InOrder order = inOrder(registry, inventory, player);
    order.verify(registry).pack(eq(packable.handle), any(), anyLong());
    order.verify(registry).deliverPacked(player, packable.packing.packed(), dormantStack);
    verify(learned).show(eq(player), eq(packable.handle), argThat((PackBeats beats) -> !beats.channelled()), eq(PackRite.Ending.CARRY));
    PackShow show = shows.getFirst();
    CompletionStage<Void> sealed = show.sealed();
    InOrder beats = inOrder(show, registry);
    beats.verify(show).start();
    beats.verify(show).commit();
    beats.verify(registry).pack(eq(packable.handle), eq(sealed), anyLong());
    beats.verify(show).packed(any(Runnable.class));
    drops.verifyNoInteractions();
  }

  @Test
  void aPackWhoseEffectsThrowStillHandsTheDormantGolemOverOnce() {
    Packable packable = packable();
    GolemStasis learned = learned(2);
    failingShows.set(true);

    learned.pack(player, packable.handle);

    verify(registry, times(1)).deliverPacked(player, packable.packing.packed(), dormantStack);
  }

  @Test
  void anErrorWhilePackingStillFreesTheRecallCooldown() {
    Packable failing = packable();
    Packable next = packable();
    when(registry.pack(eq(failing.handle), any(), anyLong())).thenThrow(new LinkageError("missing method"));
    GolemStasis learned = learned(3);

    assertThatThrownBy(() -> learned.recall(player, failing.handle)).isInstanceOf(LinkageError.class);
    learned.recall(player, next.handle);

    verify(registry).pack(eq(next.handle), any(), anyLong());
  }




  @Test
  void aRefusedPackKeepsTheGolemAndHandsOutNothing() {
    Packable packable = packable();
    when(registry.pack(eq(packable.handle), any(), anyLong())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));

    learned(2).pack(player, packable.handle);

    verify(inventory, never()).addItem(any(ItemRef.class));
    verify(player, never()).saveData();
    drops.verifyNoInteractions();
  }

  @Test
  void boneGolemsCanPackAndRecall() {
    Packable bone = packable();
    when(bone.handle.body()).thenReturn(GolemBody.BONE);
    when(adaptScheduler.runEntity(any(EntityRef.class), any(Runnable.class))).thenAnswer(invocation -> {
      invocation.<Runnable>getArgument(1).run();
      return true;
    });
    try (MockedStatic<HudStatus> hud = mockStatic(HudStatus.class)) {
      learned(3).pack(player, bone.handle);
      learned(3).recall(player, bone.handle);
    }

    verify(registry, times(2)).pack(eq(bone.handle), any(), anyLong());
  }

  @Test
  void onlyTheOwnerWithStasisCanPack() {
    Packable packable = packable();
    when(packable.handle.owner()).thenReturn(UUID.randomUUID());

    learned(3).pack(player, packable.handle);
    UUID playerId = player.uuid();
    when(packable.handle.owner()).thenReturn(playerId);
    learned(0).pack(player, packable.handle);

    verify(registry, never()).pack(any(), any(), anyLong());
  }

  @Test
  void packNowSkipsTheChannelAndRefusesAnotherOwnersGolem() {
    Packable packable = packable();
    GolemStasis channeling = learned(1);

    assertThat(channeling.packNow(player, packable.handle)).isTrue();
    verify(channeling, never()).channel(any(), any(), anyInt());
    verify(registry).deliverPacked(player, packable.packing.packed(), dormantStack);

    when(packable.handle.owner()).thenReturn(UUID.randomUUID());
    assertThat(channeling.packNow(player, packable.handle)).isFalse();
    verify(registry, times(1)).pack(any(), any(), anyLong());
  }

  @Test
  void packNowRefusesASummonedGolem() {
    Packable packable = packable();
    GolemStasis channeling = learned(1);
    when(packable.handle.summoned()).thenReturn(true);

    assertThat(channeling.packNow(player, packable.handle)).isFalse();
    verify(registry, never()).pack(any(), any(), anyLong());
  }

  @Test
  void awakenAtAwakensInTheCellAndConsumesTheItemOnlyWhenReady() {
    Awakening awakening = awakening(1, GolemRoster.Status.PACKED);
    BlockRef cell = mock(BlockRef.class);
    BlockStateRef open = mock(BlockStateRef.class);
    when(open.type()).thenReturn(Id.minecraft("air"));
    when(cell.state()).thenReturn(open);
    when(world.blockAt(4, 70, -3)).thenReturn(cell);
    doReturn(false).when(awakening.adaptation).placeAllowed(any(PlayerRef.class), any(Loc.class));

    assertThat(awakening.adaptation.awakenAt(player, awakening.held, new Loc(world, 4.2D, 70D, -2.7D))).isEqualTo(AwakenVerdict.PROTECTED);
    verify(registry, never()).awaken(any(), any(), any(), any());
    verify(inventory, never()).setHand(any(), any());

    doReturn(true).when(awakening.adaptation).placeAllowed(any(PlayerRef.class), any(Loc.class));

    assertThat(awakening.adaptation.awakenAt(player, awakening.held, new Loc(world, 4.2D, 70D, -2.7D))).isEqualTo(AwakenVerdict.READY);
    ArgumentCaptor<Loc> spot = ArgumentCaptor.forClass(Loc.class);
    verify(registry).awaken(eq(player), spot.capture(), any(), any());
    assertThat(spot.getValue().x()).isEqualTo(4.5D);
    assertThat(spot.getValue().z()).isEqualTo(-2.5D);
    verify(inventory).setHand(Hand.MAIN_HAND, EMPTY);
  }

  @Test
  void theLevelOneChannelPacksAfterItsDuration() {
    Packable packable = packable();
    GolemStasis learned = learned(1);

    learned.pack(player, packable.handle);
    int pulses = drain();

    assertThat(pulses).isEqualTo(30);
    verify(packable.golem, times(30)).setTarget(null);
    verify(learned).show(eq(player), eq(packable.handle), argThat((PackBeats beats) -> beats.channelled() && beats.commit() == 30), eq(PackRite.Ending.CARRY));
    verify(shows.getFirst(), never()).abort();
    verify(registry).pack(eq(packable.handle), any(), anyLong());
    verify(registry).deliverPacked(player, packable.packing.packed(), dormantStack);
  }

  @Test
  void damageMovingAwayOrSwappingItemsBreaksTheChannel() {
    Packable hurt = packable();
    GolemStasis learned = learned(1);
    learned.pack(player, hurt.handle);
    pulse(5);
    learned.on(new EntityDamageEvent(hurt.golem, DamageCause.FALL, Id.minecraft("fall"), 1D, FinalDamage.IDENTITY));
    drain();

    Packable far = packable();
    learned.pack(player, far.handle);
    pulse(5);
    when(far.golem.location()).thenReturn(new Loc(world, 9D, 64D, 0.5D));
    drain();

    Packable swapped = packable();
    learned.pack(player, swapped.handle);
    pulse(5);
    when(inventory.heldSlot()).thenReturn(4);
    drain();

    verify(registry, never()).pack(any(), any(), anyLong());
    verify(player, never()).saveData();
    assertThat(shows).hasSize(3).allSatisfy((PackShow show) -> verify(show).abort());
  }

  @Test
  void aPackRefusedAfterTheFullChannelTellsTheStatueToGiveTheGolemBack() {
    Packable packable = packable();
    when(registry.pack(eq(packable.handle), any(), anyLong())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
    learned(1).pack(player, packable.handle);

    drain();

    PackShow show = shows.getFirst();
    verify(show).commit();
    verify(show).failed();
    verify(show, never()).packed(any());
    verify(registry, never()).deliverPacked(any(), any(), any());
  }

  @Test
  void theGuardAndTheStatueBothDeliveringHandOverTheItemOnce() {
    Packable packable = packable();
    when(adaptScheduler.runAt(any(Loc.class), any(Runnable.class), anyLong())).thenAnswer(invocation -> {
      invocation.<Runnable>getArgument(1).run();
      return true;
    });
    doubleDelivery.set(true);

    learned(2).pack(player, packable.handle);

    verify(registry, times(1)).deliverPacked(player, packable.packing.packed(), dormantStack);
  }

  @Test
  void onceRunsItsTaskTheFirstTimeOnly() {
    List<String> runs = new ArrayList<>();
    Runnable deliver = GolemStasis.once(() -> runs.add("delivered"));

    deliver.run();
    deliver.run();
    deliver.run();

    assertThat(runs).containsExactly("delivered");
  }

  @Test
  void aSecondPackWhileChannelingIsRefused() {
    Packable first = packable();
    Packable second = packable();
    GolemStasis learned = learned(1);

    learned.pack(player, first.handle);
    learned.pack(player, second.handle);
    drain();

    verify(registry).pack(eq(first.handle), any(), anyLong());
    verify(registry, never()).pack(eq(second.handle), any(), anyLong());
  }

  @Test
  void aReadyAwakeningSpawnsThenSetsHealthThenConsumesTheItemThenSaves() {
    Awakening awakening = awakening(1, GolemRoster.Status.PACKED);

    awakening.adaptation.awaken(awakening.event);

    InOrder order = inOrder(registry, awakening.golem, inventory, player);
    order.verify(registry).awaken(eq(player), any(Loc.class), eq(new GolemRegistry.Restore(awakening.item, GolemRoster.Status.PACKED)), any());
    order.verify(awakening.golem).setHealth(40D);
    order.verify(inventory).setHand(Hand.MAIN_HAND, EMPTY);
    order.verify(player).saveData();
    InOrder rite = inOrder(awakening.adaptation, registry, statues.getFirst());
    rite.verify(awakening.adaptation).statue(eq(player), eq(GolemBody.IRON), eq(Id.minecraft("iron_block")), any(Loc.class));
    rite.verify(registry).awaken(eq(player), any(Loc.class), any(), any());
    rite.verify(statues.getFirst()).wake(awakening.golem);
    ArgumentCaptor<Loc> spot = ArgumentCaptor.forClass(Loc.class);
    verify(registry).awaken(eq(player), spot.capture(), any(), any());
    assertThat(spot.getValue().x()).isEqualTo(4.5D);
    assertThat(spot.getValue().y()).isEqualTo(70D);
    assertThat(spot.getValue().z()).isEqualTo(-2.5D);
  }

  @Test
  void levelTwoHealsAPackedGolemForTheTimeItSpentPacked() {
    Awakening awakening = awakening(2, GolemRoster.Status.PACKED);

    awakening.adaptation.awaken(awakening.event);

    verify(awakening.golem).setHealth(46D);
  }

  @Test
  void theAwakenPrepareRestoresWhetherAPlayerBuiltTheIronGolem() {
    Awakening built = awakening(1, GolemRoster.Status.PACKED);
    built.adaptation.awaken(built.event);
    ArgumentCaptor<Consumer<MobRef>> prepare = consumerCaptor();
    verify(registry).awaken(eq(player), any(Loc.class), any(), prepare.capture());
    MobRef builtBody = mock(MobRef.class);
    when(builtBody.type()).thenReturn(Id.minecraft("iron_golem"));
    prepare.getValue().accept(builtBody);

    Awakening village = awakening(1, GolemRoster.Status.PACKED, false);
    village.adaptation.awaken(village.event);
    ArgumentCaptor<Consumer<MobRef>> villagePrepare = consumerCaptor();
    verify(registry, times(2)).awaken(eq(player), any(Loc.class), any(), villagePrepare.capture());
    MobRef villageBody = mock(MobRef.class);
    when(villageBody.type()).thenReturn(Id.minecraft("iron_golem"));
    villagePrepare.getValue().accept(villageBody);

    verify(builtBody).setPlayerCreated(true);
    verify(villageBody).setPlayerCreated(false);
  }

  @Test
  void aPlacementTheServerWillNotBuildIsRefusedAndKept() {
    Awakening awakening = awakening(3, GolemRoster.Status.PACKED);
    awakening.event.setBuild(false);

    awakening.adaptation.awaken(awakening.event);

    verify(registry, never()).awaken(any(), any(), any(), any());
    verify(inventory, never()).setHand(any(Hand.class), any());
  }

  @Test
  void anAwakeningInADisabledWorldIsRefusedBeforeTheLevelCheck() {
    Awakening awakening = awakening(0, GolemRoster.Status.PACKED);
    doReturn(false).when(awakening.adaptation).worldEnabled(any(Loc.class));

    awakening.adaptation.awaken(awakening.event);

    verify(registry, never()).awaken(any(), any(), any(), any());
    verify(inventory, never()).setHand(any(Hand.class), any());
  }

  @Test
  void anErrorWhileAwakeningKeepsTheDormantGolem() {
    Awakening awakening = awakening(1, GolemRoster.Status.PACKED);
    when(registry.awaken(any(), any(), any(), any())).thenThrow(new LinkageError("missing spawn method"));

    assertThatThrownBy(() -> awakening.adaptation.awaken(awakening.event)).isInstanceOf(LinkageError.class);

    verify(inventory, never()).setHand(any(Hand.class), any());
    verify(player, never()).saveData();
  }

  @Test
  void aDormantGolemWhoseEntryIsNoLongerPackedCrumbles() {
    Awakening awakening = awakening(3, GolemRoster.Status.ACTIVE);

    awakening.adaptation.awaken(awakening.event);

    verify(registry, never()).awaken(any(), any(), any(), any());
    verify(inventory).setHand(Hand.MAIN_HAND, EMPTY);
    verify(statues.getFirst()).crumble();
    verify(player).saveData();
  }

  @Test
  void anotherPlayersDormantGolemOrAMissingLevelIsRefusedAndKept() {
    Awakening foreign = awakening(3, GolemRoster.Status.PACKED);
    PackedGolem theirs = new PackedGolem(foreign.item.golemId(), UUID.randomUUID(), foreign.item.state());
    items.when(() -> GolemItems.packedGolemOf(foreign.held)).thenReturn(Optional.of(theirs));
    foreign.adaptation.awaken(foreign.event);

    Awakening unlearned = awakening(0, GolemRoster.Status.PACKED);
    unlearned.adaptation.awaken(unlearned.event);

    verify(registry, never()).awaken(any(), any(), any(), any());
    verify(inventory, never()).setHand(any(Hand.class), any());
  }

  @Test
  void aRevokedBoneReturnsItsItemsEvenWhenStasisIsUnlearned() {
    Awakening awakening = awakening(0, GolemRoster.Status.PACKED);
    UUID id = awakening.item.golemId();
    GolemState state = GolemState.create(new GolemState.Seed(id, player.uuid(), GolemBody.BONE, GolemCoreType.GUARDIAN,
        GolemAnchor.of(WORLD, 0, 64, 0)));
    GolemSnapshot snapshot = GolemSnapshot.capture(state, new GolemSnapshot.Traits(null, 20D, 0, false, true), 1L);
    PackedGolem packed = new PackedGolem(id, player.uuid(), snapshot.toJson());
    GolemRoster roster = new GolemRoster();
    roster.add(new GolemRoster.Binding(id, GolemBody.BONE, GolemCoreType.GUARDIAN, WORLD, 0L, 0L));
    roster.stow(id, GolemRoster.Status.PACKED, packed.state());
    roster.revokeBones();
    doReturn(Optional.of(roster)).when(awakening.adaptation).roster(player);
    when(awakening.held.type()).thenReturn(Id.minecraft("bone_block"));
    items.when(() -> GolemItems.packedGolemOf(awakening.held)).thenReturn(Optional.of(packed));

    awakening.adaptation.awaken(awakening.event);

    verify(registry).dissolveRevoked(packed, player.location());
    verify(registry, never()).awaken(any(), any(), any(), any());
    verify(inventory).setHand(Hand.MAIN_HAND, EMPTY);
    verify(player).saveData();
  }

  @Test
  void aBlockedSpotOrAFullServerKeepsTheDormantGolem() {
    Awakening blocked = awakening(3, GolemRoster.Status.PACKED);
    doReturn(false).when(blocked.adaptation).spaceClear(blocked.event);
    blocked.adaptation.awaken(blocked.event);

    Awakening full = awakening(3, GolemRoster.Status.PACKED);
    when(registry.awakenBlock(any(Loc.class), any(GolemSnapshot.class))).thenReturn(Optional.of(GolemRegistry.BindBlock.SERVER_CAP));
    full.adaptation.awaken(full.event);

    verify(registry, never()).awaken(any(), any(), any(), any());
    verify(inventory, never()).setHand(any(Hand.class), any());
  }

  @Test
  void aLostRaceForTheEntryCrumblesTheDormantGolem() {
    Awakening awakening = awakening(1, GolemRoster.Status.PACKED);
    when(registry.awaken(any(), any(), any(), any())).thenReturn(Optional.empty());

    awakening.adaptation.awaken(awakening.event);

    verify(inventory).setHand(Hand.MAIN_HAND, EMPTY);
    assertThat(statues).hasSize(1);
    verify(statues.getFirst()).crumble();
    verify(statues.getFirst(), never()).wake(any());
    verify(player).saveData();
  }

  @Test
  void aFailedAwakeningKeepsTheDormantGolem() {
    Awakening awakening = awakening(1, GolemRoster.Status.PACKED);
    when(registry.awaken(any(), any(), any(), any())).thenThrow(new IllegalStateException("spawn refused"));

    awakening.adaptation.awaken(awakening.event);

    verify(inventory, never()).setHand(any(Hand.class), any());
    verify(player, never()).saveData();
    verify(statues.getFirst()).cancel();
    verify(statues.getFirst(), never()).wake(any());
  }

  @Test
  void pocketRosterRecallsALoadedGolemAndThenCoolsDown() {
    Packable first = packable();
    Packable second = packable();
    GolemStasis learned = learned(3);

    learned.recall(player, first.handle);
    learned.recall(player, second.handle);

    verify(registry).pack(eq(first.handle), any(), anyLong());
    verify(registry, never()).pack(eq(second.handle), any(), anyLong());
    verify(registry).deliverPacked(player, first.packing.packed(), dormantStack);
  }

  @Test
  void aFailedRecallFreesTheCooldown() {
    Packable refused = packable();
    Packable next = packable();
    when(registry.pack(eq(refused.handle), any(), anyLong())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
    GolemStasis learned = learned(3);

    learned.recall(player, refused.handle);
    learned.recall(player, next.handle);

    verify(registry).pack(eq(next.handle), any(), anyLong());
  }

  @Test
  void recallNeedsLevelThreeAndAGolemInYourWorld() {
    Packable elsewhere = packable();
    when(elsewhere.golem.world()).thenReturn(mock(WorldRef.class));
    learned(3).recall(player, elsewhere.handle);

    Packable locked = packable();
    learned(2).recall(player, locked.handle);

    Packable retired = packable();
    when(retired.handle.isRetired()).thenReturn(true);
    learned(3).recall(player, retired.handle);

    verify(registry, never()).pack(any(), any(), anyLong());
  }

  private Packable packable() {
    UUID golemId = UUID.randomUUID();
    UUID playerId = player.uuid();
    MobRef golem = mock(MobRef.class);
    lenient().when(golem.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(golem.isValid()).thenReturn(true);
    lenient().when(golem.world()).thenReturn(world);
    lenient().when(golem.location()).thenReturn(new Loc(world, 2.5D, 64D, 0.5D));
    lenient().when(golem.height()).thenReturn(1D);
    GolemHandle handle = mock(GolemHandle.class);
    lenient().when(handle.id()).thenReturn(golemId);
    lenient().when(handle.owner()).thenReturn(playerId);
    lenient().when(handle.entity()).thenReturn(golem);
    lenient().when(handle.body()).thenReturn(GolemBody.IRON);
    GolemState state = GolemState.create(new GolemState.Seed(golemId, player.uuid(), GolemBody.IRON, GolemCoreType.GUARDIAN,
        GolemAnchor.of(WORLD, 2, 64, 0)));
    GolemSnapshot snapshot = GolemSnapshot.capture(state, new GolemSnapshot.Traits(null, 40D, 0, false, true), 1L);
    GolemRegistry.Packing packing = new GolemRegistry.Packing(new PackedGolem(golemId, playerId, snapshot.toJson()), snapshot, dormantStack,
        new Loc(world, 2.5D, 64D, 0.5D));
    lenient().when(registry.pack(eq(handle), any(), anyLong())).thenReturn(CompletableFuture.completedFuture(Optional.of(packing)));
    return new Packable(handle, golem, packing);
  }

  private Awakening awakening(int level, GolemRoster.Status status) {
    return awakening(level, status, true);
  }

  private Awakening awakening(int level, GolemRoster.Status status, boolean playerCreated) {
    UUID golemId = UUID.randomUUID();
    GolemState state = GolemState.create(new GolemState.Seed(golemId, player.uuid(), GolemBody.IRON, GolemCoreType.GUARDIAN,
        GolemAnchor.of(WORLD, 0, 64, 0)));
    GolemSnapshot snapshot = GolemSnapshot.capture(state, new GolemSnapshot.Traits(null, 40D, 0, false, playerCreated),
        System.currentTimeMillis() - 65 * SECOND);
    PackedGolem packed = new PackedGolem(golemId, player.uuid(), snapshot.toJson());
    GolemRoster roster = new GolemRoster();
    roster.add(new GolemRoster.Binding(golemId, GolemBody.IRON, GolemCoreType.GUARDIAN, WORLD, 0L, 0L));
    roster.stow(golemId, GolemRoster.Status.PACKED, packed.state());
    if (status == GolemRoster.Status.ACTIVE) {
      roster.unstow(golemId, GolemRoster.Status.PACKED, packed.state());
    }
    ItemRef held = mock(ItemRef.class);
    lenient().when(held.type()).thenReturn(Id.minecraft("iron_block"));
    lenient().when(held.amount()).thenReturn(1);
    lenient().when(inventory.hand(Hand.MAIN_HAND)).thenReturn(held);
    lenient().when(inventory.mainHand()).thenReturn(held);
    items.when(() -> GolemItems.packedGolemOf(held)).thenReturn(Optional.of(packed));
    BlockRef block = mock(BlockRef.class);
    lenient().when(block.location()).thenReturn(new Loc(world, 4D, 70D, -3D));
    lenient().when(block.world()).thenReturn(world);
    BlockPlaceEvent event = new BlockPlaceEvent(player, block, mock(BlockStateRef.class), mock(BlockRef.class), held, Hand.MAIN_HAND);
    event.setCancelled(true);
    MobRef golem = mock(MobRef.class);
    GolemHandle handle = mock(GolemHandle.class);
    lenient().when(handle.entity()).thenReturn(golem);
    lenient().when(registry.awakenBlock(any(Loc.class), any(GolemSnapshot.class))).thenReturn(Optional.empty());
    lenient().when(registry.awaken(any(), any(), any(), any())).thenReturn(Optional.of(handle));
    GolemAnimusBinding binding = mock(GolemAnimusBinding.class);
    lenient().when(binding.bodyUnlocked(player, GolemBody.IRON)).thenReturn(true);
    GolemStasis learned = learned(level);
    lenient().doReturn(Optional.of(binding)).when(learned).binding();
    lenient().doReturn(Optional.of(roster)).when(learned).roster(player);
    lenient().doReturn(true).when(learned).spaceClear(event);
    lenient().doReturn(true).when(learned).worldEnabled(any(Loc.class));
    lenient().doReturn(true).when(learned).placeAllowed(any(PlayerRef.class), any(Loc.class));
    return new Awakening(learned, event, held, packed, snapshot, golem);
  }

  private GolemStasis learned(int level) {
    GolemStasis learned = spy(adaptation);
    lenient().doReturn(level).when(learned).getActiveLevel(player);
    lenient().doAnswer(invocation -> recordedShow()).when(learned).show(any(), any(), any(), any());
    lenient().doAnswer(invocation -> {
      DeployRite rite = mock(DeployRite.class);
      statues.add(rite);
      return rite;
    }).when(learned).statue(any(), any(), any(), any());
    return learned;
  }

  private PackShow recordedShow() {
    PackShow show = mock(PackShow.class);
    CompletableFuture<Void> sealed = CompletableFuture.completedFuture(null);
    lenient().when(show.sealed()).thenReturn(sealed);
    lenient().doAnswer(invocation -> {
      if (failingShows.get()) {
        throw new IllegalStateException("effects failed");
      }
      Runnable deliver = invocation.getArgument(0);
      deliver.run();
      if (doubleDelivery.get()) {
        deliver.run();
      }
      return null;
    }).when(show).packed(any());
    shows.add(show);
    return show;
  }

  private int drain() {
    int pulses = 0;
    while (!golemTicks.isEmpty()) {
      golemTicks.poll().run();
      pulses++;
    }
    return pulses;
  }

  private void pulse(int count) {
    for (int index = 0; index < count && !golemTicks.isEmpty(); index++) {
      golemTicks.poll().run();
    }
  }

  private List<String> lore(int level) {
    List<String> lines = new ArrayList<>();
    StatLines stats = new StatLines();
    adaptation.addStats(level, stats);
    for (String line : stats.lines()) {
      lines.add(line.replaceAll("§[0-9a-fk-orx]", ""));
    }
    return lines;
  }

  @SuppressWarnings("unchecked")
  private static ArgumentCaptor<Consumer<MobRef>> consumerCaptor() {
    return ArgumentCaptor.forClass((Class<Consumer<MobRef>>) (Class<?>) Consumer.class);
  }

  private record Packable(GolemHandle handle, MobRef golem, GolemRegistry.Packing packing) {
  }

  private record Awakening(GolemStasis adaptation, BlockPlaceEvent event, ItemRef held, PackedGolem item, GolemSnapshot snapshot, MobRef golem) {
  }
}
