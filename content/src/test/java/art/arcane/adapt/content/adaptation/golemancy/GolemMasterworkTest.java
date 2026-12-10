package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.player.PreferenceStore;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.testkit.TestContent;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemStat;
import art.arcane.adapt.content.golem.GolemStatDelta;
import art.arcane.adapt.content.golem.GolemStatSource;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.plinth.InfusionRecipe;
import art.arcane.adapt.content.golem.plinth.PlinthSettings;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.testkit.RuntimeSpy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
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

class GolemMasterworkTest extends AdaptTestBase {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000501");

  private GolemMasterwork adaptation;
  private MockedStatic<GolemancyRuntime> runtime;
  private MockedStatic<AdaptApi> scheduling;
  private final AdaptScheduler adaptScheduler = mock(AdaptScheduler.class);
  private GolemRegistrations<GolemStatSource> statSources;

  @BeforeEach
  void construct() {
    runtime = mockStatic(GolemancyRuntime.class);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.empty());
    runtime.when(GolemancyRuntime::plinthSettings).thenReturn(InfusionCostFixtures.none());
    scheduling = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    scheduling.when(AdaptApi::scheduler).thenReturn(adaptScheduler);
    when(adaptScheduler.runEntity(any(EntityRef.class), any(Runnable.class))).thenAnswer(invocation -> {
      invocation.<Runnable>getArgument(1).run();
      return true;
    });
    statSources = GolemRegistrations.stats();
    adaptation = TestContent.adaptation(Id.adapt("golemancy"), GolemMasterwork::new);
  }

  @AfterEach
  void close() {
    adaptation.unregister();
    statSources.close();
    scheduling.close();
    runtime.close();
  }

  @Test
  void defaultsMatchTheBrief() {
    GolemMasterwork.Config config = new GolemMasterwork.Config();

    assertThat(config.maxMasterworksByLevel).containsExactly(1, 1, 2);
    assertThat(config.healthBonusFraction).isEqualTo(0.25D);
    assertThat(config.extraRuneSlots).isEqualTo(1);
    assertThat(config.dualCoreLevel).isEqualTo(2);
    assertThat(config.tierUpLevel).isEqualTo(3);
    assertThat(config.tierThreeBoost).isEqualTo(0.25D);
    assertThat(config.heartDeathDropChance).isEqualTo(1D);
    assertThat(config.auraIntervalTicks).isEqualTo(40);
    assertThat(config.requires).containsExactly("adapt:golem/runic_augments@3", "adapt:golem/animus_binding@5");
    assertThat(config.maxLevel).isEqualTo(3);
  }

  @Test
  void configurationLoadsWithThreeLevelsAndRegistersItsSourcesOnlyAtRuntime() {
    assertThat(ComponentHost.of(adaptation).reloadConfigFromDisk(false)).isTrue();
    assertThat(adaptation.getId().toString()).isEqualTo("adapt:golem/masterwork");
    assertThat(adaptation.getMaxLevel()).isEqualTo(3);
    for (int level = 1; level <= adaptation.getMaxLevel(); level++) {
      assertThat(adaptation.getCostFor(level)).as("cost at level %s", level).isPositive();
    }
    assertThat(adaptation.getInterval()).isEqualTo(2_000L);
    assertThat(adaptation.isRuntimeRegistered()).isFalse();
    learnedOwner(1);
    assertThat(GolemMastery.maxMasterworks(OWNER)).isZero();
    assertThat(statSources.registered()).isEmpty();

    adaptation.onRuntimeActivated();
    assertThat(GolemMastery.maxMasterworks(OWNER)).isEqualTo(1);
    assertThat(statSources.registered()).extracting(GolemStatSource::id).contains(GolemMasterwork.SOURCE);

    adaptation.unregister();
    assertThat(GolemMastery.maxMasterworks(OWNER)).isZero();
    assertThat(statSources.unregistered()).isEqualTo(statSources.registered());
  }

  @Test
  void loadingCapsTheTierThreeBoostAtFour() {
    assertThat(ComponentHost.of(adaptation).reloadConfigSnapshot("tierThreeBoost = 9.0\n", dataFolder.toPath().resolve("boost.toml").toFile(), false)).isTrue();

    assertThat(adaptation.getConfig().tierThreeBoost).isEqualTo(4D);
  }

  @Test
  void loadingClampsFractionsSlotsLevelsTheChanceAndTheAuraInterval() {
    String toml = "healthBonusFraction = -0.5\nextraRuneSlots = 40\ndualCoreLevel = 0\ntierUpLevel = -2\ntierThreeBoost = -1.0\n"
        + "heartDeathDropChance = 4.0\nauraIntervalTicks = 0\n";
    assertThat(ComponentHost.of(adaptation).reloadConfigSnapshot(toml, dataFolder.toPath().resolve("clamp.toml").toFile(), false)).isTrue();

    GolemMasterwork.Config config = adaptation.getConfig();
    assertThat(config.healthBonusFraction).isZero();
    assertThat(config.extraRuneSlots).isEqualTo(9);
    assertThat(config.dualCoreLevel).isEqualTo(1);
    assertThat(config.tierUpLevel).isEqualTo(1);
    assertThat(config.tierThreeBoost).isZero();
    assertThat(config.heartDeathDropChance).isEqualTo(1D);
    assertThat(config.auraIntervalTicks).isEqualTo(1);
    assertThat(adaptation.getInterval()).isEqualTo(50L);
  }

  @Test
  void everyLevelShowsItsMasterworksSlotsHealthAndUnlocks() {
    String cap = " Most Masterwork Golems";
    String slots = "+ 1 Extra Rune Slots on a Masterwork";
    String health = "+ 25% Max Health on a Masterwork";
    String dual = "+ Second Core Slot on a Masterwork";

    assertThat(lore(1)).containsExactly("+ 1" + cap, slots, health);
    assertThat(lore(2)).containsExactly("+ 1" + cap, slots, health, dual);
    assertThat(lore(3)).containsExactly("+ 2" + cap, slots, health, dual, "+ Masterwork Runes Act One Tier Higher",
        "+ 25% Bonus to Tier 3 Runes on a Masterwork");
  }

  @Test
  void everyLevelListsTheLevelsToInfuseAMasterworkHeart() {
    PlinthSettings defaults = InfusionCostFixtures.defaults();
    runtime.when(GolemancyRuntime::plinthSettings).thenReturn(defaults);
    String heart = "- 15 Levels to Infuse a Masterwork Heart";

    assertThat(lore(1)).endsWith(heart);
    assertThat(lore(2)).endsWith(heart);
    assertThat(lore(3)).endsWith(heart);
  }

  @Test
  void theHeartCostFollowsTheConfiguredInfusion() {
    Map<String, InfusionRecipe> specs = InfusionRecipe.defaults();
    specs.get("masterwork_heart").essence(9);
    runtime.when(GolemancyRuntime::plinthSettings).thenReturn(InfusionCostFixtures.settings(specs));

    assertThat(lore(1)).endsWith("- 9 Levels to Infuse a Masterwork Heart");

    specs.get("masterwork_heart").enabled(false);
    runtime.when(GolemancyRuntime::plinthSettings).thenReturn(InfusionCostFixtures.settings(specs));

    assertThat(lore(1)).noneMatch(line -> line.contains("Masterwork Heart"));
  }

  @Test
  void perksAndTheMasterworkCapFollowTheLevel() {
    GolemMasterwork.Config config = new GolemMasterwork.Config();

    assertThat(GolemMasterwork.perks(config, 0)).isEqualTo(GolemMastery.Perks.NONE);
    assertThat(GolemMasterwork.perks(config, 1)).isEqualTo(new GolemMastery.Perks(1, false, false, 0D));
    assertThat(GolemMasterwork.perks(config, 2)).isEqualTo(new GolemMastery.Perks(1, true, false, 0D));
    assertThat(GolemMasterwork.perks(config, 3)).isEqualTo(new GolemMastery.Perks(1, true, true, 0.25D));
    assertThat(GolemMasterwork.maxMasterworks(config, 0)).isZero();
    assertThat(GolemMasterwork.maxMasterworks(config, 1)).isEqualTo(1);
    assertThat(GolemMasterwork.maxMasterworks(config, 2)).isEqualTo(1);
    assertThat(GolemMasterwork.maxMasterworks(config, 3)).isEqualTo(2);
    config.maxMasterworksByLevel = new ArrayList<>(List.of(-4));
    assertThat(GolemMasterwork.maxMasterworks(config, 1)).isZero();
  }

  @Test
  void theMasterworkSourceReadsTheOwnersLearnedLevel() {
    learnedOwner(2);
    adaptation.onRuntimeActivated();

    assertThat(GolemMastery.perks(OWNER, true)).isEqualTo(new GolemMastery.Perks(1, true, false, 0D));
    assertThat(GolemMastery.maxMasterworks(OWNER)).isEqualTo(1);
    assertThat(GolemMastery.heartDropChance()).isEqualTo(1D);
    assertThat(GolemMastery.perks(UUID.randomUUID(), true)).isEqualTo(GolemMastery.Perks.NONE);
    assertThat(GolemMastery.maxMasterworks(UUID.randomUUID())).isZero();
  }

  @Test
  void theHealthSourceAddsAQuarterOfMaximumHealthToMasterworksOfLearnedOwners() {
    GolemMasterwork.Config config = new GolemMasterwork.Config();

    assertThat(GolemMasterwork.healthStats(config, true, 1))
        .containsExactly(GolemStatDelta.multiplyTotal(GolemStat.MAX_HEALTH, 0.25D));
    assertThat(GolemMasterwork.healthStats(config, false, 3)).isEmpty();
    assertThat(GolemMasterwork.healthStats(config, true, 0)).isEmpty();
    config.healthBonusFraction = 0D;
    assertThat(GolemMasterwork.healthStats(config, true, 3)).isEmpty();

    learnedOwner(1);
    adaptation.onRuntimeActivated();
    GolemStatSource source = statSources.registered().stream().filter(candidate -> candidate.id().equals(GolemMasterwork.SOURCE)).findFirst().orElseThrow();
    assertThat(source.deltas(handle(true, false))).containsExactly(GolemStatDelta.multiplyTotal(GolemStat.MAX_HEALTH, 0.25D));
    assertThat(source.deltas(handle(false, false))).isEmpty();
  }

  @Test
  void aMasterworkBoneGolemGainsTheSameQuarterOfMaximumHealth() {
    learnedOwner(1);
    adaptation.onRuntimeActivated();
    GolemStatSource source = statSources.registered().stream().filter(candidate -> candidate.id().equals(GolemMasterwork.SOURCE)).findFirst().orElseThrow();

    assertThat(source.deltas(handle(GolemBody.BONE, true, false))).containsExactly(GolemStatDelta.multiplyTotal(GolemStat.MAX_HEALTH, 0.25D));
    assertThat(source.deltas(handle(GolemBody.BONE, false, false))).isEmpty();
  }

  @Test
  void theMasterworkHeartInfusionUnlocksThroughThisAdaptationAtLevelOne() {
    InfusionRecipe heart = InfusionRecipe.defaults().get("masterwork_heart");

    assertThat(heart.getUnlockAdaptation()).isEqualTo(adaptation.getId().toString()).isEqualTo(InfusionRecipe.MASTERWORK.toString());
    assertThat(heart.getUnlockLevel()).isEqualTo(1);
    assertThat(heart.getResult()).isEqualTo("golemancy:masterwork_heart");
  }

  @Test
  void theAuraGlowsOnlyAroundAwakeMasterworksOfLearnedOwners() {
    GolemMasterwork learned = learned(1);
    PlayerProfile owner = mock(PlayerProfile.class);
    PreferenceStore preferences = mock(PreferenceStore.class);
    when(owner.preferences()).thenReturn(preferences);
    when(preferences.saved(Id.adapt("golem/masterwork"), "aura")).thenReturn(Optional.empty());
    PlayerRef player = mock(PlayerRef.class);
    when(owner.player()).thenReturn(player);
    when(player.uuid()).thenReturn(OWNER);
    doReturn(List.of(owner)).when(learned).learnedCandidates(anyLong());
    doNothing().when(learned).auraFx(any(), any(MobRef.class));
    GolemHandle shining = handle(true, false);
    GolemHandle plain = handle(false, false);
    GolemHandle sleeping = handle(true, true);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(OWNER)).thenReturn(List.of(shining, plain, sleeping));
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));

    learned.onTick();

    MobRef shiningEntity = shining.entity();
    verify(learned, times(1)).auraFx(any(), any(MobRef.class));
    verify(learned).auraFx(any(), eq(shiningEntity));

    doReturn(0).when(learned).ownerLevel(OWNER);
    learned.onTick();
    verify(learned, times(1)).auraFx(any(), any(MobRef.class));
  }

  @Test
  void theAuraStaysHiddenForAnOwnerWhoSwitchesItOff() {
    GolemMasterwork learned = learned(1);
    PlayerProfile owner = mock(PlayerProfile.class);
    PlayerRef player = mock(PlayerRef.class);
    when(owner.player()).thenReturn(player);
    when(player.uuid()).thenReturn(OWNER);
    doReturn(List.of(owner)).when(learned).learnedCandidates(anyLong());
    lenient().doNothing().when(learned).auraFx(any(), any(MobRef.class));
    doReturn(false).when(learned).showsAura(owner);
    GolemHandle shining = handle(true, false);
    GolemRegistry registry = mock(GolemRegistry.class);
    lenient().when(registry.loadedOf(OWNER)).thenReturn(List.of(shining));
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));

    learned.onTick();

    verify(learned, never()).auraFx(any(), any(MobRef.class));
  }

  @Test
  void theAuraControlIsListedDefaultsOnAndReadsTheOwnersChoice() {
    assertThat(adaptation.getPlayerPreferences()).containsExactly(CommonPreferences.ENABLED, GolemancyPreferences.AURA);
    PlayerProfile owner = mock(PlayerProfile.class);
    PreferenceStore preferences = mock(PreferenceStore.class);
    when(owner.preferences()).thenReturn(preferences);
    when(preferences.saved(Id.adapt("golem/masterwork"), "aura")).thenReturn(Optional.empty());
    when(owner.uuid()).thenReturn(OWNER);
    GolemMasterwork learned = spy(adaptation);
    doReturn(1).when(learned).ownerEffectLevel(OWNER);

    assertThat(learned.showsAura(owner)).isTrue();

    when(preferences.saved(Id.adapt("golem/masterwork"), "aura")).thenReturn(Optional.of("OFF"));
    assertThat(learned.showsAura(owner)).isFalse();
  }

  @Test
  void aSecondCoreNeedsItsCoreAdaptationActive() {
    PlayerRef player = learnedOwner(1).getPlayer();
    Adaptation<?> lumber = mock(Adaptation.class);
    lenient().when(lumber.getId()).thenReturn(Id.adapt("golem/lumber_core"));
    when(lumber.getActiveLevel(player)).thenReturn(1);
    Adaptation<?> breaker = mock(Adaptation.class);
    lenient().when(breaker.getId()).thenReturn(Id.adapt("golem/breaker_core"));
    lenient().when(breaker.getActiveLevel(player)).thenReturn(0);
    Skill<?> skill = adaptation.getSkill();
    doReturn(List.of(lumber, breaker)).when(skill).getAdaptations();

    assertThat(adaptation.coreUnlocked(OWNER, GolemCoreType.LUMBER)).isTrue();
    assertThat(adaptation.coreUnlocked(OWNER, GolemCoreType.BREAKER)).isFalse();
    assertThat(adaptation.coreUnlocked(OWNER, GolemCoreType.SORTER)).isFalse();
    assertThat(adaptation.coreUnlocked(UUID.randomUUID(), GolemCoreType.LUMBER)).isFalse();
  }

  private AdaptPlayer learnedOwner(int level) {
    AdaptServer server = mock(AdaptServer.class);
    AdaptPlayer owner = mock(AdaptPlayer.class);
    PlayerRef player = mock(PlayerRef.class);
    PlayerData data = mock(PlayerData.class);
    PlayerSkillLine line = mock(PlayerSkillLine.class);
    Skill<?> skill = mock(Skill.class);
    lenient().when(player.uuid()).thenReturn(OWNER);
    lenient().when(owner.getPlayer()).thenReturn(player);
    lenient().when(core.getAdaptServer()).thenReturn(server);
    lenient().when(server.getOnlineAdaptPlayer(OWNER)).thenReturn(owner);
    lenient().when(owner.isRuntimeReady()).thenReturn(true);
    lenient().when(owner.getData()).thenReturn(data);
    lenient().when(skill.isEnabled()).thenReturn(true);
    lenient().when(skill.getId()).thenReturn(Id.adapt("golemancy"));
    lenient().when(data.getSkillLineNullable("adapt:golemancy")).thenReturn(line);
    lenient().when(line.getAdaptationLevel("adapt:golem/masterwork")).thenReturn(level);
    AdaptationHost host = RuntimeSpy.install(adaptation, adaptation);
    doReturn(skill).when(host).skill();
    return owner;
  }

  private GolemMasterwork learned(int level) {
    GolemMasterwork learned = spy(adaptation);
    lenient().doReturn(level).when(learned).ownerLevel(any(UUID.class));
    lenient().doReturn(level).when(learned).ownerEffectLevel(any(UUID.class));
    return learned;
  }

  private static GolemHandle handle(boolean masterwork, boolean dormant) {
    return handle(GolemBody.IRON, masterwork, dormant);
  }

  private static GolemHandle handle(GolemBody body, boolean masterwork, boolean dormant) {
    GolemState state = mock(GolemState.class);
    lenient().when(state.masterwork()).thenReturn(masterwork);
    GolemHandle handle = mock(GolemHandle.class);
    MobRef golem = mock(MobRef.class);
    lenient().when(handle.id()).thenReturn(UUID.randomUUID());
    lenient().when(handle.owner()).thenReturn(OWNER);
    lenient().when(handle.body()).thenReturn(body);
    lenient().when(handle.state()).thenReturn(state);
    lenient().when(handle.entity()).thenReturn(golem);
    lenient().when(handle.isDormant()).thenReturn(dormant);
    lenient().when(golem.isValid()).thenReturn(true);
    return handle;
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
