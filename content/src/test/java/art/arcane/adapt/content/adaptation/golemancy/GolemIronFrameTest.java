package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.testkit.PlacedAdaptations;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.TestClocks;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemColossus;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemSettings;
import art.arcane.adapt.content.golem.GolemStat;
import art.arcane.adapt.content.golem.GolemStatDelta;
import art.arcane.adapt.content.golem.GolemStatSource;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.engine.minion.MinionIdentity;
import art.arcane.adapt.api.ability.MinionKind;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.MemoryData;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GolemIronFrameTest extends AdaptTestBase {
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-0000000000a9");
  private static final Set<EntityRef> MARKED_MINIONS = ConcurrentHashMap.newKeySet();

  @BeforeAll
  static void registerMarkedMinions() {
    MinionIdentity.registerKind(new MinionKind() {
      @Override
      public boolean matches(EntityRef entity) {
        return MARKED_MINIONS.contains(entity);
      }

      @Override
      public UUID ownerOf(EntityRef entity) {
        return null;
      }
    });
  }

  private GolemIronFrame adaptation;
  private MockedStatic<GolemancyRuntime> runtime;
  private MockedStatic<AdaptApi> scheduling;
  private final AdaptScheduler adaptScheduler = mock(AdaptScheduler.class);
  private GolemRegistrations<GolemStatSource> statSources;
  private WorldRef world;
  private PlayerRef owner;
  private final List<EntityRef> nearby = new ArrayList<>();

  @BeforeEach
  void construct() {
    runtime = mockStatic(GolemancyRuntime.class);
    runtime.when(() -> GolemancyRuntime.handle(any())).thenReturn(Optional.empty());
    runtime.when(GolemancyRuntime::settings).thenReturn(GolemSettings.defaults());
    scheduling = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    scheduling.when(AdaptApi::scheduler).thenReturn(adaptScheduler);
    when(adaptScheduler.runEntity(any(EntityRef.class), any(Runnable.class), anyLong())).thenReturn(true);
    when(adaptScheduler.runEntity(any(EntityRef.class), any(Runnable.class), anyLong(), any(Runnable.class))).thenReturn(true);
    when(adaptScheduler.runEntity(any(EntityRef.class), any(Runnable.class))).thenReturn(true);
    statSources = GolemRegistrations.stats();
    adaptation = PlacedAdaptations.on(SkillGolemancy.ID, GolemIronFrame::new);
    world = mock(WorldRef.class);
    lenient().when(world.uid()).thenReturn(WORLD);
    lenient().when(world.nearbyEntities(any(Vec3.class), anyDouble(), anyDouble(), anyDouble())).thenAnswer(invocation -> List.copyOf(nearby));
    owner = mock(PlayerRef.class);
    lenient().when(owner.uuid()).thenReturn(UUID.randomUUID());
  }

  @AfterEach
  void close() {
    statSources.close();
    scheduling.close();
    runtime.close();
  }

  @Test
  void defaultsMatchTheBrief() {
    GolemIronFrame.Config config = new GolemIronFrame.Config();

    assertThat(config.healthBonusByLevel).containsExactly(10, 20, 30, 40, 50);
    assertThat(config.armorBonusByLevel).containsExactly(2, 4, 6, 8, 10);
    assertThat(config.attackBonusByLevel).containsExactly(1.5D, 3D, 4.5D, 6D, 7.5D);
    assertThat(config.ingotHealBonusByLevel).containsExactly(5, 10, 15, 20, 25);
    assertThat(config.sweepLevel).isEqualTo(3);
    assertThat(config.sweepTargetsByLevel).containsExactly(0, 0, 1, 1, 2);
    assertThat(config.sweepDamageFraction).isEqualTo(0.5D);
    assertThat(config.sweepRadius).isEqualTo(2D);
    assertThat(config.colossusLevel).isEqualTo(5);
    assertThat(config.colossusScale).isEqualTo(1D);
    assertThat(config.colossusAttackBonus).isEqualTo(0.20D);
    assertThat(config.colossusGrowTicks).isEqualTo(12);
    assertThat(config.requires).containsExactly("adapt:golem/animus_binding@1");
    assertThat(config.maxLevel).isEqualTo(5);
  }

  @Test
  void configurationLoadsWithFiveLevelsAndRuntimeOnlySources() {
    assertThat(ComponentHost.of(adaptation).reloadConfigFromDisk(false)).isTrue();
    assertThat(adaptation.getId().toString()).isEqualTo("adapt:golem/iron_frame");
    assertThat(adaptation.getMaxLevel()).isEqualTo(5);
    for (int level = 1; level <= adaptation.getMaxLevel(); level++) {
      assertThat(adaptation.getCostFor(level)).as("cost at level %s", level).isPositive();
    }
    assertThat(adaptation.isRuntimeRegistered()).isFalse();
    assertThat(statSources.registered()).isEmpty();
    assertThat(GolemColossus.form()).isEmpty();
  }

  @Test
  void loadingClampsTheSweepRadiusToEightBlocks() {
    assertThat(ComponentHost.of(adaptation).reloadConfigSnapshot("sweepRadius = 40.0\n", dataFolder.toPath().resolve("sweep.toml").toFile(), false)).isTrue();

    assertThat(adaptation.getConfig().sweepRadius).isEqualTo(8D);
  }

  @Test
  void loadingClampsTheColossusScale() {
    assertThat(ComponentHost.of(adaptation).reloadConfigSnapshot("colossusScale = 4.0\n", dataFolder.toPath().resolve("huge.toml").toFile(), false)).isTrue();
    assertThat(adaptation.getConfig().colossusScale).isEqualTo(1.5D);

    assertThat(ComponentHost.of(adaptation).reloadConfigSnapshot("colossusScale = 0.1\n", dataFolder.toPath().resolve("tiny.toml").toFile(), false)).isTrue();
    assertThat(adaptation.getConfig().colossusScale).isEqualTo(0.36D);
  }

  @Test
  void everyLevelShowsItsStatsRepairsAndUnlocks() {
    assertThat(lore(1)).containsExactly("+ 10 Bonus Health for Iron Golems", "+ 2 Bonus Armor for Iron Golems",
        "+ 1.5 Bonus Attack Damage for Iron Golems", "+ 5 Extra Health per Iron Ingot Repair");
    assertThat(lore(2)).containsExactly("+ 20 Bonus Health for Iron Golems", "+ 4 Bonus Armor for Iron Golems",
        "+ 3 Bonus Attack Damage for Iron Golems", "+ 10 Extra Health per Iron Ingot Repair");
    assertThat(lore(3)).containsExactly("+ 30 Bonus Health for Iron Golems", "+ 6 Bonus Armor for Iron Golems",
        "+ 4.5 Bonus Attack Damage for Iron Golems", "+ 15 Extra Health per Iron Ingot Repair", "+ 1 Extra Hostile Mobs Hit per Punch");
    assertThat(lore(4)).containsExactly("+ 40 Bonus Health for Iron Golems", "+ 8 Bonus Armor for Iron Golems",
        "+ 6 Bonus Attack Damage for Iron Golems", "+ 20 Extra Health per Iron Ingot Repair", "+ 1 Extra Hostile Mobs Hit per Punch");
    assertThat(lore(5)).containsExactly("+ 50 Bonus Health for Iron Golems", "+ 10 Bonus Armor for Iron Golems",
        "+ 7.5 Bonus Attack Damage for Iron Golems", "+ 25 Extra Health per Iron Ingot Repair", "+ 2 Extra Hostile Mobs Hit per Punch",
        "+ 20% Attack Damage in Colossus Form");
  }

  @Test
  void theFrameAndColossusSourcesStrengthenIronGolemsOnly() {
    GolemIronFrame.Config config = new GolemIronFrame.Config();

    assertThat(GolemIronFrame.STAT_SOURCE).isEqualTo("iron_frame");
    assertThat(GolemIronFrame.COLOSSUS_SOURCE).isEqualTo("colossus");
    assertThat(GolemIronFrame.frameStats(config, 2)).containsExactly(GolemStatDelta.add(GolemStat.MAX_HEALTH, 20D),
        GolemStatDelta.add(GolemStat.ARMOR, 4D), GolemStatDelta.add(GolemStat.ATTACK_DAMAGE, 3D));
    assertThat(GolemIronFrame.frameStats(config, 0)).isEmpty();
    assertThat(GolemIronFrame.colossusStats(config, 5)).containsExactly(GolemStatDelta.multiplyTotal(GolemStat.ATTACK_DAMAGE, 0.20D));
    assertThat(GolemIronFrame.colossusStats(config, 4)).isEmpty();
  }

  @Test
  void theRegisteredSourcesSkipTheOwnerLookupForOtherBodies() {
    GolemHandle copper = mock(GolemHandle.class);
    when(copper.body()).thenReturn(GolemBody.COPPER);
    when(core.getAdaptServer()).thenThrow(new AssertionError("owner level looked up for a copper golem"));
    adaptation.onRuntimeActivated();
    try {
      assertThat(statSource(GolemIronFrame.STAT_SOURCE).deltas(copper)).isEmpty();
      assertThat(statSource(GolemIronFrame.COLOSSUS_SOURCE).deltas(copper)).isEmpty();
      assertThat(GolemColossus.form().orElseThrow().available(copper)).isFalse();
    } finally {
      adaptation.unregister();
    }
    assertThat(GolemColossus.form()).isEmpty();
  }

  @Test
  void anIronIngotRepairOfABoundIronGolemHealsTheLevelsBonusInTheSameTick() {
    MobRef golem = ironGolem(at(0, 64, 0));
    bound(golem, false);
    GolemIronFrame learned = learned(3);

    learned.on(new PlayerInteractEntityEvent(holding(Id.minecraft("iron_ingot"), Hand.MAIN_HAND), golem, Hand.MAIN_HAND, Vec3.ZERO));
    EntityRegainHealthEvent repair = new EntityRegainHealthEvent(golem, 25D, EntityRegainHealthEvent.Reason.CUSTOM);
    learned.on(repair);
    EntityRegainHealthEvent later = new EntityRegainHealthEvent(golem, 25D, EntityRegainHealthEvent.Reason.CUSTOM);
    learned.on(later);

    assertThat(repair.amount()).isEqualTo(40D);
    assertThat(later.amount()).isEqualTo(25D);
    ArgumentCaptor<Runnable> cleanup = ArgumentCaptor.forClass(Runnable.class);
    verify(adaptScheduler).runEntity(eq(golem), cleanup.capture(), eq(1L));
    assertThat(learned.hasTickDemand()).isFalse();
  }

  @Test
  void ingotRepairsInTheOffHandCountAndOtherHealsOrGolemsDoNot() {
    MobRef golem = ironGolem(at(0, 64, 0));
    bound(golem, false);
    MobRef wild = ironGolem(at(4, 64, 0));
    GolemIronFrame learned = learned(5);

    learned.on(new PlayerInteractEntityEvent(holding(Id.minecraft("iron_ingot"), Hand.OFF_HAND), golem, Hand.OFF_HAND, Vec3.ZERO));
    EntityRegainHealthEvent natural = new EntityRegainHealthEvent(golem, 25D, EntityRegainHealthEvent.Reason.REGEN);
    learned.on(natural);
    EntityRegainHealthEvent offHand = new EntityRegainHealthEvent(golem, 25D, EntityRegainHealthEvent.Reason.CUSTOM);
    learned.on(offHand);
    learned.on(new PlayerInteractEntityEvent(holding(Id.minecraft("iron_ingot"), Hand.MAIN_HAND), wild, Hand.MAIN_HAND, Vec3.ZERO));
    EntityRegainHealthEvent wildRepair = new EntityRegainHealthEvent(wild, 25D, EntityRegainHealthEvent.Reason.CUSTOM);
    learned.on(wildRepair);
    learned.on(new PlayerInteractEntityEvent(holding(Id.minecraft("iron_nugget"), Hand.MAIN_HAND), golem, Hand.MAIN_HAND, Vec3.ZERO));
    EntityRegainHealthEvent nugget = new EntityRegainHealthEvent(golem, 25D, EntityRegainHealthEvent.Reason.CUSTOM);
    learned.on(nugget);

    assertThat(natural.amount()).isEqualTo(25D);
    assertThat(offHand.amount()).isEqualTo(50D);
    assertThat(wildRepair.amount()).isEqualTo(25D);
    assertThat(nugget.amount()).isEqualTo(25D);
  }

  @Test
  void sweepingFistsPunchesTheNearestOtherHostilesForHalfTheDamageAsTheGolem() {
    MobRef golem = ironGolem(at(0, 64, 0));
    bound(golem, false);
    MobRef victim = hostile(at(1, 64, 0));
    MobRef near = hostile(at(2, 64, 0));
    MobRef second = hostile(at(1, 64, 1.5D));
    MobRef third = hostile(at(1, 64, -1.9D));
    MobRef far = hostile(at(4, 64, 0));
    MobRef cow = living(MobRef.class, at(1.5D, 64, 0));
    MobRef invulnerable = hostile(at(1.2D, 64, 0));
    when(invulnerable.isInvulnerable()).thenReturn(true);
    GolemIronFrame learned = learned(5);
    doAnswer(invocation -> {
      learned.on(hit(golem, near, 3D));
      return null;
    }).when(near).damage(anyDouble(), any(EntityRef.class));

    learned.on(hit(golem, victim, 12D));

    verify(near).damage(6D, golem);
    verify(second).damage(6D, golem);
    verify(third, never()).damage(anyDouble(), any(EntityRef.class));
    verify(far, never()).damage(anyDouble(), any(EntityRef.class));
    verify(cow, never()).damage(anyDouble(), any(EntityRef.class));
    verify(invulnerable, never()).damage(anyDouble(), any(EntityRef.class));
    verify(victim, never()).damage(anyDouble(), any(EntityRef.class));
  }

  @Test
  void sweepingFistsNeverPunchesAHostileAdaptMinion() {
    MobRef golem = ironGolem(at(0, 64, 0));
    bound(golem, false);
    MobRef victim = hostile(at(1, 64, 0));
    MobRef servant = hostile(at(1.5D, 64, 0));
    MARKED_MINIONS.add(servant);
    MobRef near = hostile(at(1, 64, 1.5D));

    learned(3).on(hit(golem, victim, 12D));

    assertThat(MinionIdentity.isMinion(servant)).isTrue();
    verify(servant, never()).damage(anyDouble(), any(EntityRef.class));
    verify(near).damage(6D, golem);
  }

  @Test
  void sweepingFistsNeedsTheUnlockLevelAnAwakeBoundGolemAndPermission() {
    MobRef golem = ironGolem(at(0, 64, 0));
    bound(golem, false);
    MobRef sleeping = ironGolem(at(0, 64, 9));
    bound(sleeping, true);
    MobRef wild = ironGolem(at(0, 64, 18));
    MobRef victim = hostile(at(1, 64, 0));
    MobRef near = hostile(at(2, 64, 0));
    MobRef victimOfSleeping = hostile(at(1, 64, 9));
    MobRef nearSleeping = hostile(at(2, 64, 9));
    MobRef victimOfWild = hostile(at(1, 64, 18));
    MobRef nearWild = hostile(at(2, 64, 18));

    learned(2).on(hit(golem, victim, 12D));
    GolemIronFrame protectedArea = learned(5);
    doReturn(false).when(protectedArea).canPVE(any(PlayerRef.class), any(EntityRef.class));
    protectedArea.on(hit(golem, victim, 12D));
    GolemIronFrame learned = learned(5);
    learned.on(hit(sleeping, victimOfSleeping, 12D));
    learned.on(hit(wild, victimOfWild, 12D));

    verify(near, never()).damage(anyDouble(), any(EntityRef.class));
    verify(nearSleeping, never()).damage(anyDouble(), any(EntityRef.class));
    verify(nearWild, never()).damage(anyDouble(), any(EntityRef.class));
  }

  @Test
  void sweepingFistsStaysOffWhileTheOwnerSwitchesItOff() {
    MobRef golem = ironGolem(at(0, 64, 0));
    bound(golem, false);
    MobRef victim = hostile(at(1, 64, 0));
    MobRef near = hostile(at(2, 64, 0));
    GolemIronFrame learned = learned(5);
    doReturn(false).when(learned).sweeps(any());

    learned.on(hit(golem, victim, 12D));

    verify(near, never()).damage(anyDouble(), any(EntityRef.class));
  }

  @Test
  void theSweepingFistsControlAppearsOnceItsLevelUnlocksAndDefaultsOn() {
    assertThat(adaptation.getPlayerPreferences()).containsExactly(CommonPreferences.ENABLED, GolemancyPreferences.SWEEPING_FISTS);
    GolemancyPreferenceAssertions.assertVisibleFrom(adaptation, GolemancyPreferences.SWEEPING_FISTS, 3);
    UUID ownerId = UUID.randomUUID();
    when(core.getAdaptServer()).thenReturn(mock(AdaptServer.class));

    assertThat(adaptation.sweeps(ownerId)).isTrue();

    GolemancyPreferenceAssertions.serverDefault(adaptation, GolemancyPreferences.SWEEPING_FISTS, "OFF");
    assertThat(adaptation.sweeps(ownerId)).isFalse();
  }

  @Test
  void theColossusToggleShowsOnlyForIronGolemsOfALevelFiveOwner() {
    GolemIronFrame learned = learned(5);
    GolemIronFrame lowLevel = learned(4);
    GolemHandle iron = handle(ironGolem(at(0, 64, 0)), new AtomicBoolean(false));
    GolemHandle grown = handle(ironGolem(at(0, 64, 4)), new AtomicBoolean(true));
    GolemHandle copper = mock(GolemHandle.class);
    when(copper.body()).thenReturn(GolemBody.COPPER);

    assertThat(learned.colossusAvailable(iron)).isTrue();
    assertThat(lowLevel.colossusAvailable(iron)).isFalse();
    assertThat(lowLevel.colossusAvailable(grown)).isFalse();
    assertThat(learned.colossusAvailable(copper)).isFalse();
  }

  @Test
  void colossusCrouchesGrowsAndOnlyTakesTheFormWhenTheGrowthLands() {
    MobRef golem = ironGolem(at(0, 64, 0));
    AtomicBoolean colossus = new AtomicBoolean(false);
    GolemHandle handle = handle(golem, colossus);
    GolemIronFrame learned = learned(5);
    ArgumentCaptor<Runnable> landed = ArgumentCaptor.forClass(Runnable.class);

    assertThat(learned.toggleColossus(handle)).isEqualTo(GolemColossus.Toggle.GROW);

    verify(learned).resize(eq(golem), eq(0.36D), eq(1D), eq(16), any(Ease.class), landed.capture());
    assertThat(colossus).isFalse();
    verify(learned, never()).refreshStats(handle);
    verify(learned, never()).stomp(any(MobRef.class), anyDouble());
    assertThat(learned.hasTickDemand()).isTrue();
    assertThat(learned.toggleColossus(handle)).isEqualTo(GolemColossus.Toggle.BUSY);

    ArgumentCaptor<Runnable> stomp = ArgumentCaptor.forClass(Runnable.class);
    verify(adaptScheduler).runEntity(eq(golem), stomp.capture(), eq((long) IronFrameRules.stompTick(12)));
    stomp.getValue().run();
    verify(learned).stomp(golem, 1D);
    assertThat(colossus).isFalse();

    landed.getValue().run();

    assertThat(colossus).isTrue();
    verify(learned).settleScale(golem, 1D);
    verify(learned).refreshStats(handle);
    assertThat(learned.hasTickDemand()).isFalse();

    assertThat(learned.toggleColossus(handle)).isEqualTo(GolemColossus.Toggle.SHRINK);

    verify(learned).resize(eq(golem), eq(1D), eq(0.36D), eq(10), eq(Ease.IN_OUT_SINE), landed.capture());
    assertThat(colossus).isTrue();
    landed.getValue().run();
    assertThat(colossus).isFalse();
    verify(learned).settleScale(golem, 0.36D);
    verify(learned, times(2)).refreshStats(handle);
    verify(learned, times(1)).stomp(any(MobRef.class), anyDouble());
  }

  @Test
  void colossusIgnoresTogglesWhileResizingAndDropsTheLandingWhenTheGolemIsReleased() {
    MobRef golem = ironGolem(at(0, 64, 0));
    AtomicBoolean colossus = new AtomicBoolean(false);
    GolemHandle handle = handle(golem, colossus);
    GolemIronFrame learned = learned(5);
    GolemIronFrame lowLevel = learned(4);

    assertThat(lowLevel.toggleColossus(handle)).isEqualTo(GolemColossus.Toggle.UNAVAILABLE);
    assertThat(colossus).isFalse();
    verify(lowLevel, never()).resize(any(MobRef.class), anyDouble(), anyDouble(), anyInt(), any(Ease.class), any(Runnable.class));

    ArgumentCaptor<Runnable> landed = ArgumentCaptor.forClass(Runnable.class);
    assertThat(learned.toggleColossus(handle)).isEqualTo(GolemColossus.Toggle.GROW);
    assertThat(learned.toggleColossus(handle)).isEqualTo(GolemColossus.Toggle.BUSY);
    verify(learned, times(1)).resize(eq(golem), anyDouble(), anyDouble(), anyInt(), any(Ease.class), landed.capture());

    when(handle.isRetired()).thenReturn(true);
    ArgumentCaptor<Runnable> stomp = ArgumentCaptor.forClass(Runnable.class);
    verify(adaptScheduler).runEntity(eq(golem), stomp.capture(), anyLong());
    stomp.getValue().run();
    landed.getValue().run();

    assertThat(colossus).isFalse();
    verify(learned, never()).settleScale(any(MobRef.class), anyDouble());
    verify(learned, never()).stomp(any(MobRef.class), anyDouble());
    assertThat(learned.hasTickDemand()).isFalse();
  }

  @Test
  void colossusRefusesToGrowWithoutRoomAndLeavesTheGolemAlone() {
    MobRef golem = ironGolem(at(0, 64, 0));
    AtomicBoolean colossus = new AtomicBoolean(false);
    GolemHandle handle = handle(golem, colossus);
    GolemIronFrame learned = learned(5);
    doReturn(false).when(learned).hasRoom(golem, 1D);

    assertThat(learned.toggleColossus(handle)).isEqualTo(GolemColossus.Toggle.NO_ROOM);

    assertThat(colossus).isFalse();
    verify(handle, never()).setColossus(any(Boolean.class));
    verify(learned, never()).resize(any(MobRef.class), anyDouble(), anyDouble(), anyInt(), any(Ease.class), any(Runnable.class));
    assertThat(learned.hasTickDemand()).isFalse();
  }

  @Test
  void colossusShrinksOnItsOwnWhenTheOwnerDropsBelowTheUnlockLevel() {
    MobRef golem = ironGolem(at(0, 64, 0));
    AtomicBoolean colossus = new AtomicBoolean(true);
    GolemHandle handle = handle(golem, colossus);

    learned(5).settleColossus(handle);
    assertThat(colossus).isTrue();

    GolemIronFrame unlearned = learned(4);
    ArgumentCaptor<Runnable> landed = ArgumentCaptor.forClass(Runnable.class);
    unlearned.settleColossus(handle);
    unlearned.settleColossus(handle);

    verify(unlearned, times(1)).resize(eq(golem), eq(1D), eq(0.36D), eq(10), eq(Ease.IN_OUT_SINE), landed.capture());
    landed.getValue().run();
    assertThat(colossus).isFalse();
    verify(unlearned).refreshStats(handle);
  }

  @Test
  void aResizeThatLeaksPastItsDeadlineSnapsToItsEnd() {
    MobRef golem = ironGolem(at(0, 64, 0));
    AtomicBoolean colossus = new AtomicBoolean(false);
    GolemHandle handle = handle(golem, colossus);
    GolemIronFrame learned = learned(5);
    AtomicLong now = new AtomicLong(1_000L);
    when(core.clock()).thenReturn(TestClocks.reading(now::get));
    ArgumentCaptor<Runnable> landed = ArgumentCaptor.forClass(Runnable.class);
    learned.toggleColossus(handle);
    verify(learned).resize(eq(golem), anyDouble(), anyDouble(), anyInt(), any(Ease.class), landed.capture());
    now.set(IronFrameRules.leakDeadline(1_000L, 16) - 1L);
    learned.onTick();
    assertThat(learned.toggleColossus(handle)).isEqualTo(GolemColossus.Toggle.BUSY);

    now.set(IronFrameRules.leakDeadline(1_000L, 16));
    learned.onTick();

    ArgumentCaptor<Runnable> snap = ArgumentCaptor.forClass(Runnable.class);
    verify(adaptScheduler).runEntity(eq(golem), snap.capture());
    snap.getValue().run();
    verify(learned).settleScale(golem, 1D);
    assertThat(colossus).isTrue();
    assertThat(learned.hasTickDemand()).isFalse();
    landed.getValue().run();
    verify(learned, times(1)).settleScale(any(MobRef.class), anyDouble());
    verify(learned, never()).stomp(any(MobRef.class), anyDouble());
  }

  @Test
  void unregisteringSnapsResizesToTheirEndEvenWhenTasksRunInline() {
    when(adaptScheduler.runEntity(any(EntityRef.class), any(Runnable.class))).thenAnswer(invocation -> {
      invocation.<Runnable>getArgument(1).run();
      return true;
    });
    MobRef golem = ironGolem(at(0, 64, 0));
    AtomicBoolean colossus = new AtomicBoolean(false);
    GolemHandle handle = handle(golem, colossus);
    GolemIronFrame learned = learned(5);
    learned.onRuntimeActivated();
    learned.toggleColossus(handle);

    learned.unregister();

    assertThat(GolemColossus.form()).isEmpty();
    verify(learned).settleScale(golem, 1D);
    assertThat(colossus).isTrue();
    assertThat(learned.hasTickDemand()).isFalse();
  }

  private GolemIronFrame learned(int level) {
    GolemIronFrame learned = spy(adaptation);
    doReturn(level).when(learned).ownerLevel(any(GolemHandle.class));
    lenient().doReturn(level).when(learned).ownerEffectLevel(nullable(UUID.class));
    lenient().doReturn(owner).when(learned).owner(any(GolemHandle.class));
    lenient().doReturn(true).when(learned).sweeps(any());
    lenient().doReturn(true).when(learned).canPVE(any(PlayerRef.class), any(EntityRef.class));
    lenient().doNothing().when(learned).resize(any(MobRef.class), anyDouble(), anyDouble(), anyInt(), any(Ease.class), any(Runnable.class));
    lenient().doNothing().when(learned).settleScale(any(MobRef.class), anyDouble());
    lenient().doNothing().when(learned).stomp(any(MobRef.class), anyDouble());
    lenient().doNothing().when(learned).refreshStats(any(GolemHandle.class));
    lenient().doReturn(true).when(learned).hasRoom(any(MobRef.class), anyDouble());
    return learned;
  }

  private GolemHandle handle(MobRef golem, AtomicBoolean colossus) {
    GolemState state = mock(GolemState.class);
    lenient().when(state.colossus()).thenAnswer(invocation -> colossus.get());
    GolemHandle handle = mock(GolemHandle.class);
    lenient().when(handle.id()).thenReturn(UUID.randomUUID());
    lenient().when(handle.body()).thenReturn(GolemBody.IRON);
    lenient().when(handle.entity()).thenReturn(golem);
    lenient().when(handle.state()).thenReturn(state);
    lenient().doAnswer(invocation -> {
      colossus.set(invocation.getArgument(0));
      return null;
    }).when(handle).setColossus(any(Boolean.class));
    return handle;
  }

  private GolemHandle bound(MobRef golem, boolean dormant) {
    GolemHandle handle = handle(golem, new AtomicBoolean(false));
    lenient().when(handle.isDormant()).thenReturn(dormant);
    runtime.when(() -> GolemancyRuntime.handle(golem)).thenReturn(Optional.of(handle));
    return handle;
  }

  private MobRef ironGolem(Loc location) {
    MobRef golem = living(MobRef.class, location);
    lenient().when(golem.type()).thenReturn(Id.minecraft("iron_golem"));
    lenient().when(golem.isValid()).thenReturn(true);
    return golem;
  }

  private <T extends LivingRef> T living(Class<T> type, Loc location) {
    T entity = mock(type);
    lenient().when(entity.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(entity.location()).thenAnswer(invocation -> location);
    lenient().when(entity.world()).thenReturn(world);
    lenient().when(entity.isValid()).thenReturn(true);
    lenient().when(entity.data()).thenReturn(new MemoryData());
    nearby.add(entity);
    return entity;
  }

  private MobRef hostile(Loc location) {
    MobRef entity = living(MobRef.class, location);
    lenient().when(entity.has(EntityTrait.ENEMY)).thenReturn(true);
    return entity;
  }

  private PlayerRef holding(Id material, Hand hand) {
    PlayerRef player = mock(PlayerRef.class);
    PlayerInventoryRef inventory = mock(PlayerInventoryRef.class);
    ItemRef held = mock(ItemRef.class);
    lenient().when(held.type()).thenReturn(material);
    ItemRef empty = mock(ItemRef.class);
    lenient().when(empty.type()).thenReturn(Id.minecraft("air"));
    lenient().when(inventory.hand(any(Hand.class))).thenAnswer(invocation -> invocation.getArgument(0) == hand ? held : empty);
    lenient().when(player.inventory()).thenReturn(inventory);
    return player;
  }

  private Loc at(double x, double y, double z) {
    return new Loc(world, x + 0.5D, y, z + 0.5D);
  }

  private static EntityDamageByEntityEvent hit(MobRef golem, LivingRef victim, double damage) {
    EntityDamageByEntityEvent event = mock(EntityDamageByEntityEvent.class);
    lenient().when(event.damager()).thenReturn(golem);
    lenient().when(event.entity()).thenReturn(victim);
    lenient().when(event.damage()).thenReturn(damage);
    return event;
  }

  private GolemStatSource statSource(String id) {
    return statSources.registered().stream().filter(candidate -> candidate.id().equals(id)).findFirst().orElseThrow();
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
}
