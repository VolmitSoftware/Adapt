package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.engine.addon.GolemData;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentCatalog;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.testkit.PlacedAdaptations;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationRequirement;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.engine.adaptation.AdaptationRequirements;
import art.arcane.adapt.engine.attribute.AdaptAttributeService;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.GolemSettings;
import art.arcane.adapt.content.golem.GolemStat;
import art.arcane.adapt.content.golem.GolemStatDelta;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.ServantFrame;
import art.arcane.adapt.content.minion.ServantPack;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerAdaptation;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.volmlib.util.collection.KList;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.MobRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class GolemBoneFrameTest extends AdaptTestBase {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000c01");

  private final GolemRoster roster = new GolemRoster();
  private MockedStatic<GolemancyRuntime> runtime;
  private GolemBoneFrame adaptation;

  @BeforeEach
  void declareGolemData() {
    GolemData.declare();
  }

  @BeforeEach
  void construct() {
    runtime = mockStatic(GolemancyRuntime.class);
    runtime.when(GolemancyRuntime::settings).thenReturn(GolemSettings.defaults());
    adaptation = PlacedAdaptations.on(SkillGolemancy.ID, GolemBoneFrame::new);
  }

  @AfterEach
  void close() {
    adaptation.unregister();
    runtime.close();
  }

  @Test
  void theDefaultsFollowTheBrief() {
    GolemBoneFrame.Config config = new GolemBoneFrame.Config();

    assertThat(config.latticeSlotsByLevel).containsExactly(0, 2, 3);
    assertThat(config.latticeAspects).containsExactly("swiftness", "might", "ember", "bulwark");
    assertThat(config.servantShareByLevel).containsExactly(0.35D, 0.35D, 1.0D);
    assertThat(config.servantLabelRange).isEqualTo(8D);
    assertThat(config.requires).containsExactly("adapt:golem/animus_binding@1", "adapt:tragoul/skeletal_servant@1");
  }

  @Test
  void configurationLoadsWithThreeLevelsAndBothPrerequisites() {
    assertThat(ComponentHost.of(adaptation).reloadConfigFromDisk(false)).isTrue();

    assertThat(adaptation.getId().toString()).isEqualTo("adapt:golem/bone_frame");
    assertThat(adaptation.getMaxLevel()).isEqualTo(3);
    assertThat(adaptation.getRequirements()).containsExactly(new AdaptationRequirement(Id.adapt("golem/animus_binding"), 1),
        new AdaptationRequirement(Id.adapt("tragoul/skeletal_servant"), 1));
    for (int level = 1; level <= adaptation.getMaxLevel(); level++) {
      assertThat(adaptation.getCostFor(level)).as("cost at level %s", level).isPositive();
    }
    assertThat(adaptation.isRuntimeRegistered()).isFalse();
  }

  @Test
  void loadingClampsTheLabelRange() {
    assertThat(ComponentHost.of(adaptation).reloadConfigSnapshot("servantLabelRange = 500.0\n", dataFolder.toPath().resolve("clamp.toml").toFile(), false)).isTrue();
    assertThat(adaptation.getConfig().servantLabelRange).isEqualTo(64D);

    assertThat(ComponentHost.of(adaptation).reloadConfigSnapshot("servantLabelRange = -2.0\n", dataFolder.toPath().resolve("low.toml").toFile(), false)).isTrue();
    assertThat(adaptation.getConfig().servantLabelRange).isEqualTo(1D);
  }

  @Test
  void everyLevelShowsItsUnlocks() {
    assertThat(lore(1)).containsExactly("+ Servants Answer Crook Signals and Show Status Labels", "+ 35% Golemancy XP from Servant Kills");
    assertThat(lore(2)).containsExactly("+ Servants Answer Crook Signals and Show Status Labels", "+ 2 Bone Lattice Rune Slots",
        "+ 35% Golemancy XP from Servant Kills");
    assertThat(lore(3)).containsExactly("+ Servants Answer Crook Signals and Show Status Labels", "+ 3 Bone Lattice Rune Slots",
        "+ 100% Golemancy XP from Servant Kills");
  }

  @Test
  void learningNeedsSkeletalServantFromTheTragoulSkill() {
    Skill<?> golemancy = skill("golemancy", adaptation("adapt:golem/animus_binding"));
    Skill<?> tragoul = skill("tragoul", adaptation("adapt:tragoul/skeletal_servant"));
    AdaptServer server = mock(AdaptServer.class);
    SkillRegistry registry = mock(SkillRegistry.class);
    when(core.getAdaptServer()).thenReturn(server);
    when(server.getSkillRegistry()).thenReturn(registry);
    when(registry.getSkills()).thenReturn(List.of(golemancy, tragoul));
    PlayerData data = new PlayerData();
    learn(data, "adapt:golemancy", "adapt:golem/animus_binding", 1);

    assertThat(AdaptationRequirements.missing(adaptation, data)).containsExactly(new AdaptationRequirement(Id.adapt("tragoul/skeletal_servant"), 1));

    learn(data, "adapt:tragoul", "adapt:tragoul/skeletal_servant", 1);

    assertThat(AdaptationRequirements.missing(adaptation, data)).isEmpty();
  }

  @Test
  void servantsObeyTheOverseerOnlyWithBoneFrameAndWhileTheOwnerLeavesItOn() {
    assertThat(adaptation.getPlayerPreferences()).containsExactly(CommonPreferences.ENABLED, GolemancyPreferences.OBEY_OVERSEER);
    GolemancyPreferenceAssertions.assertVisibleFrom(adaptation, GolemancyPreferences.OBEY_OVERSEER, 0);
    when(core.getAdaptServer()).thenReturn(mock(AdaptServer.class));
    GolemBoneFrame learned = spy(adaptation);

    doReturn(0).when(learned).ownerLevel(OWNER);
    assertThat(learned.obeysOverseer(OWNER)).isFalse();
    doReturn(1).when(learned).ownerLevel(OWNER);
    assertThat(learned.obeysOverseer(OWNER)).isTrue();

    GolemancyPreferenceAssertions.serverDefault(adaptation, GolemancyPreferences.OBEY_OVERSEER, "OFF");
    assertThat(learned.obeysOverseer(OWNER)).isFalse();
  }

  @Test
  void theServantShareNeedsBoneFrame() {
    GolemBoneFrame learned = spy(adaptation);

    doReturn(0).when(learned).ownerEffectLevel(OWNER);
    assertThat(learned.share(OWNER)).isZero();
    doReturn(2).when(learned).ownerEffectLevel(OWNER);
    assertThat(learned.share(OWNER)).isEqualTo(0.35D);
    doReturn(3).when(learned).ownerEffectLevel(OWNER);
    assertThat(learned.share(OWNER)).isEqualTo(1.0D);
  }

  @Test
  void theServantMenuOpensFromLevelOneOrAWornLatticeWhileLatticeSlotsWaitForLevelTwo() {
    GolemBoneFrame learned = spy(adaptation);
    AdaptServer server = mock(AdaptServer.class);
    AdaptPlayer player = mock(AdaptPlayer.class);
    PlayerData data = new PlayerData();
    PlayerRef ref = mock(PlayerRef.class);
    when(core.getAdaptServer()).thenReturn(server);
    when(player.getData()).thenReturn(data);
    when(player.getPlayer()).thenReturn(ref);
    when(player.isRuntimeReady()).thenReturn(true);
    when(server.getPlayer(ref)).thenReturn(player);

    doReturn(0).when(learned).ownerLevel(OWNER);
    assertThat(learned.servantMenuUnlocked(OWNER)).isFalse();
    when(server.getOnlineAdaptPlayer(OWNER)).thenReturn(player);
    assertThat(learned.servantMenuUnlocked(OWNER)).isFalse();
    data.section(GolemRoster.section()).addLattice(new GolemRune(GolemRuneType.SWIFTNESS, 1));
    assertThat(learned.servantMenuUnlocked(OWNER)).isTrue();
    doReturn(1).when(learned).ownerLevel(OWNER);
    assertThat(learned.servantMenuUnlocked(OWNER)).isTrue();
    assertThat(learned.latticeSlots(1)).isZero();
    assertThat(learned.slotUnlockLevel(0)).isEqualTo(2);
    assertThat(learned.slotUnlockLevel(2)).isEqualTo(3);
    assertThat(learned.mostLatticeSlots()).isEqualTo(3);
  }

  @Test
  void summoningLeavesAnUnboundServantAtItsVanillaSize() {
    GolemBoneFrame learned = spy(adaptation);
    MobRef servant = mock(MobRef.class);
    doReturn(1).when(learned).ownerEffectLevel(OWNER);

    learned.summoned(owner(), servant);

    verifyNoInteractions(servant);
  }

  @Test
  void theFrameHandsServantsToTheTragoulPackToSurrenderOrCrumble() {
    MobRef servant = servant();
    ServantPack pack = tragoulPack();
    when(pack.surrender(servant)).thenReturn(true);
    try (MockedStatic<AdaptApi> requirements = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
         MockedStatic<AdaptAttributeService> attributes = mockStatic(AdaptAttributeService.class)) {
      attributes.when(AdaptAttributeService::get).thenReturn(mock(AdaptAttributeService.class));
      ContentCatalog catalog = mock(ContentCatalog.class);
      requirements.when(AdaptApi::content).thenReturn(catalog);
      when(catalog.adaptation(Id.adapt("tragoul/skeletal_servant"))).thenReturn(Optional.of((Adaptation<?>) pack));
      adaptation.onRuntimeActivated();
      ServantFrame.Frame frame = ServantFrame.frame().orElseThrow();

      assertThat(frame.surrender(servant)).isTrue();
      frame.crumble(servant);
    }

    verify(pack).surrender(servant);
    verify(pack).crumble(servant);
    verify(servant, never()).remove();
  }

  @Test
  void withoutTheTragoulPackNothingIsSurrenderedAndACrumbledBodyIsSimplyRemoved() {
    MobRef servant = servant();
    try (MockedStatic<AdaptApi> requirements = mockStatic(AdaptApi.class, CALLS_REAL_METHODS)) {
      requirements.when(AdaptApi::content).thenReturn(mock(ContentCatalog.class));
      adaptation.onRuntimeActivated();
      ServantFrame.Frame frame = ServantFrame.frame().orElseThrow();

      assertThat(frame.surrender(servant)).isFalse();
      frame.crumble(servant);
    }

    verify(servant).remove();
  }

  @Test
  void summoningAppliesTheLatticeAtTheOwnersRunicAugmentsTier() {
    GolemBoneFrame learned = spy(adaptation);
    GolemRunicAugments augments = augments(3);
    MobRef servant = servant();
    LivingRef victim = mock(MobRef.class);
    roster.addLattice(new GolemRune(GolemRuneType.MIGHT, 3));
    roster.addLattice(new GolemRune(GolemRuneType.EMBER, 2));
    doReturn(2).when(learned).ownerEffectLevel(OWNER);
    doReturn(Optional.of(roster)).when(learned).roster(OWNER);
    doReturn(Optional.of(augments)).when(learned).runicAugments();
    doReturn(Optional.of(pack(servant))).when(learned).pack();
    doNothing().when(learned).fireproof(servant);
    doNothing().when(learned).strengthen(any(MobRef.class), any(GolemStatDelta.class));

    learned.summoned(owner(), servant);
    learned.struck(servant, victim);

    verify(augments).lattice(List.of(new GolemRune(GolemRuneType.MIGHT, 2), new GolemRune(GolemRuneType.EMBER, 2)), false);
    verify(learned).strengthen(servant, GolemStatDelta.add(GolemStat.ATTACK_DAMAGE, 4.0D));
    verify(learned).fireproof(servant);
    verify(augments).ignite(victim, 80);
  }

  @Test
  void bindingAServantStripsItsLatticeSoOnlyItsOwnRunesDriveItsStats() {
    GolemBoneFrame learned = spy(adaptation);
    GolemRunicAugments augments = augments(3);
    MobRef servant = servant();
    LivingRef victim = mock(MobRef.class);
    roster.addLattice(new GolemRune(GolemRuneType.MIGHT, 3));
    roster.addLattice(new GolemRune(GolemRuneType.EMBER, 2));
    doReturn(2).when(learned).ownerEffectLevel(OWNER);
    doReturn(Optional.of(roster)).when(learned).roster(OWNER);
    doReturn(Optional.of(augments)).when(learned).runicAugments();
    doReturn(Optional.of(pack(servant))).when(learned).pack();
    doNothing().when(learned).fireproof(servant);
    doNothing().when(learned).unfireproof(servant);
    doNothing().when(learned).strengthen(any(MobRef.class), any(GolemStatDelta.class));
    try (MockedStatic<AdaptAttributeService> attributes = mockStatic(AdaptAttributeService.class)) {
      AdaptAttributeService service = mock(AdaptAttributeService.class);
      attributes.when(AdaptAttributeService::get).thenReturn(service);
      learned.summoned(owner(), servant);
      learned.struck(servant, victim);
      verify(augments, times(1)).ignite(victim, 80);

      learned.unlattice(servant);
      learned.struck(servant, victim);

      verify(service).removeAll(servant, "adapt:golem/bone_frame");
    }
    verify(learned).unfireproof(servant);
    verify(augments, times(1)).ignite(any(LivingRef.class), anyInt());
  }

  @Test
  void aServantThatNeverWoreAFireproofLatticeIsNotStrippedOfFireResistance() {
    GolemBoneFrame learned = spy(adaptation);
    MobRef servant = servant();
    doNothing().when(learned).unfireproof(servant);
    try (MockedStatic<AdaptAttributeService> attributes = mockStatic(AdaptAttributeService.class)) {
      attributes.when(AdaptAttributeService::get).thenReturn(mock(AdaptAttributeService.class));

      learned.unlattice(servant);
    }

    verify(learned, never()).unfireproof(servant);
  }

  @Test
  void theFrameStripsTheLatticeOnlyOnceTheTragoulPackHasSurrenderedTheServant() {
    MobRef surrendered = servant();
    MobRef refused = servant();
    ServantPack pack = tragoulPack();
    when(pack.surrender(surrendered)).thenReturn(true);
    when(pack.surrender(refused)).thenReturn(false);
    try (MockedStatic<AdaptApi> requirements = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
         MockedStatic<AdaptAttributeService> attributes = mockStatic(AdaptAttributeService.class)) {
      AdaptAttributeService service = mock(AdaptAttributeService.class);
      attributes.when(AdaptAttributeService::get).thenReturn(service);
      ContentCatalog catalog = mock(ContentCatalog.class);
      requirements.when(AdaptApi::content).thenReturn(catalog);
      when(catalog.adaptation(Id.adapt("tragoul/skeletal_servant"))).thenReturn(Optional.of((Adaptation<?>) pack));
      adaptation.onRuntimeActivated();
      ServantFrame.Frame frame = ServantFrame.frame().orElseThrow();

      assertThat(frame.surrender(refused)).isFalse();
      verify(service, never()).removeAll(any(LivingRef.class), anyString());
      assertThat(frame.surrender(surrendered)).isTrue();

      verify(service).removeAll(surrendered, "adapt:golem/bone_frame");
    }
  }

  @Test
  void aLockedLatticeOrAnUnpoweredRuneChangesNothing() {
    GolemBoneFrame learned = spy(adaptation);
    GolemRunicAugments augments = augments(5);
    MobRef servant = servant();
    roster.addLattice(new GolemRune(GolemRuneType.MIGHT, 3));
    doReturn(Optional.of(roster)).when(learned).roster(OWNER);
    doReturn(Optional.of(augments)).when(learned).runicAugments();
    doReturn(Optional.of(pack(servant))).when(learned).pack();
    doNothing().when(learned).strengthen(any(MobRef.class), any(GolemStatDelta.class));

    doReturn(1).when(learned).ownerEffectLevel(OWNER);
    learned.summoned(owner(), servant);
    doReturn(2).when(learned).ownerEffectLevel(OWNER);
    when(augments.ownerEffectLevel(OWNER)).thenReturn(0);
    learned.summoned(owner(), servant);

    verify(learned, never()).strengthen(any(MobRef.class), any(GolemStatDelta.class));
  }

  @Test
  void activatingTheRuntimeRegistersTheServantFrameUntilUnregistered() {
    adaptation.onRuntimeActivated();

    assertThat(ServantFrame.frame()).isPresent();

    adaptation.unregister();

    assertThat(ServantFrame.frame()).isEmpty();
  }

  private PlayerRef owner() {
    PlayerRef owner = mock(PlayerRef.class);
    lenient().when(owner.uuid()).thenReturn(OWNER);
    return owner;
  }

  private static MobRef servant() {
    MobRef servant = mock(MobRef.class);
    lenient().when(servant.uuid()).thenReturn(UUID.randomUUID());
    return servant;
  }

  private static GolemRunicAugments augments(int level) {
    GolemRunicAugments.Config config = new GolemRunicAugments.Config();
    GolemRunicAugments augments = mock(GolemRunicAugments.class);
    lenient().when(augments.ownerEffectLevel(OWNER)).thenReturn(level);
    lenient().when(augments.maxTier(anyInt())).thenAnswer(call -> GolemRunicAugments.maxTier(config, call.getArgument(0)));
    lenient().when(augments.lattice(any(), anyBoolean())).thenAnswer(call -> GolemRunicAugments.lattice(config, call.getArgument(0), call.getArgument(1)));
    return augments;
  }

  private static ServantPack pack(MobRef servant) {
    ServantPack pack = mock(ServantPack.class);
    lenient().when(pack.expiresAt(servant)).thenReturn(Long.MAX_VALUE);
    return pack;
  }

  private static Skill<?> skill(String name, Adaptation<?> adaptation) {
    Skill<?> skill = mock(Skill.class);
    lenient().when(skill.getId()).thenReturn(Id.parseAdapt(name));
    KList<Adaptation<?>> adaptations = new KList<>();
    adaptations.add(adaptation);
    doReturn(adaptations).when(skill).getAdaptations();
    doReturn(skill).when(adaptation).getSkill();
    return skill;
  }

  private static Adaptation<?> adaptation(String name) {
    Adaptation<?> adaptation = mock(Adaptation.class);
    lenient().when(adaptation.getId()).thenReturn(Id.parseAdapt(name));
    return adaptation;
  }

  private static void learn(PlayerData data, String skill, String adaptationId, int level) {
    PlayerSkillLine line = new PlayerSkillLine();
    line.setLine(skill);
    PlayerAdaptation stored = new PlayerAdaptation();
    stored.setId(adaptationId);
    stored.setLevel(level);
    line.getAdaptations().put(adaptationId, stored);
    data.getSkillLines().put(skill, line);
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

  private static ServantPack tragoulPack() {
    return (ServantPack) mock(Adaptation.class, withSettings().extraInterfaces(ServantPack.class));
  }
}
