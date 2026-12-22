package art.arcane.adapt.client.server;

import art.arcane.adapt.testkit.TestBuilds;
import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.GuidePage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.preference.PreferencePolicy;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.api.asset.AssetBundle;
import art.arcane.adapt.api.asset.AssetEntry;
import art.arcane.adapt.engine.asset.AssetHashes;
import art.arcane.adapt.engine.asset.PngImages;
import art.arcane.adapt.client.link.ClientLink;
import art.arcane.adapt.client.protocol.AssetRef;
import art.arcane.adapt.client.protocol.ClientCapability;
import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.ClientProtocolException;
import art.arcane.adapt.client.protocol.FeedbackKind;
import art.arcane.adapt.client.protocol.FrameCodec;
import art.arcane.adapt.client.protocol.FrameFragments;
import art.arcane.adapt.client.protocol.FrameLimits;
import art.arcane.adapt.client.protocol.ItemDescriptor;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.protocol.ServerTier;
import art.arcane.adapt.client.server.panel.PanelFrameHandler;
import art.arcane.adapt.client.view.CatalogViews;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.engine.preference.HudLines;
import art.arcane.adapt.pack.hud.HudPlacement;
import art.arcane.adapt.client.view.MutationCandidate;
import art.arcane.adapt.client.view.MutationSpreadView;
import art.arcane.adapt.client.view.PlayerViews;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.SpendView;
import art.arcane.adapt.client.view.XpGuideView;
import art.arcane.adapt.client.view.PreferenceKey;
import art.arcane.adapt.client.view.PreferenceOwner;
import art.arcane.adapt.client.view.PreferenceValue;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.client.view.ToolView;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.command.PlayerCommandSource;
import art.arcane.adapt.engine.gui.MasterworkGui;
import art.arcane.adapt.engine.gui.MutationGui;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.AdaptLanguageSwitcher;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.input.ReportedJumps;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClientUiServiceTest {
  /** The hello a 3.0.0 mod client sends: protocol 4 with every capability it knew. */
  private static final String HELLO_3_0_0 = "2004ffffff01";

  @TempDir
  Path data;

  private final RecordingLink link = new RecordingLink();
  private final HostMenus menus = mock(HostMenus.class);
  private TestAdapt adapt;
  private TestPlatform platform;
  private FakePlayer player;
  private AdaptPlayer profile;
  private ClientUiService service;
  private SkillRegistry registry;
  private Adaptation<?> blink;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Viewer", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class, SkillAgility.class));
    AdaptPorts.install(ClientLink.class, link);
    profile = adapt.join(player);
    service = adapt.core().getClientUi();
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    blink = ClientUiService.adaptation(registry, "adapt:rift/blink");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void moddedLoginSendsHudPreferencesWithoutABukkitPack() throws ClientProtocolException {
    AdaptPorts.install(ServerTier.class, ServerTier.MODDED);
    AdaptConfig modded = spy(AdaptConfig.get());
    when(modded.getPack()).thenReturn(null);
    try (MockedStatic<AdaptConfig> config = mockStatic(AdaptConfig.class, CALLS_REAL_METHODS)) {
      config.when(AdaptConfig::get).thenReturn(modded);
      hello(ClientProtocol.ALL);
      assertThat(HudLines.placement(player.uuid())).isEqualTo(HudPlacement.CORNER);
    }

    List<ServerFrame> frames = link.frames(player.uuid());
    assertThat(frames.get(0)).isInstanceOf(ServerFrame.Accept.class);
    assertThat(((ServerFrame.Catalog) frames.get(1)).catalog().preferences())
        .filteredOn(pref -> pref.id().equals(PlayerView.PACK_HUD.preferenceId()))
        .singleElement().satisfies(pref -> assertThat(pref.defaultValue()).isEqualTo("ON"));
    assertThat(frames.get(2)).isInstanceOf(ServerFrame.Player.class);
  }

  @Test
  void negotiationSendsAcceptThenCatalogThenPlayer() throws ClientProtocolException {
    hello(ClientProtocol.ALL);

    List<ServerFrame> frames = link.frames(player.uuid());
    assertThat(frames.get(0)).isInstanceOf(ServerFrame.Accept.class);
    assertThat(((ServerFrame.Catalog) frames.get(1)).catalog().revision()).isEqualTo(registry.getCatalogRevision());
    assertThat(frames.get(2)).isInstanceOf(ServerFrame.Player.class);
    assertThat(frames.subList(3, frames.size() - 6)).isNotEmpty().allMatch(ServerFrame.CustomItems.class::isInstance);
    assertThat(frames.get(frames.size() - 6)).isInstanceOf(ServerFrame.MutationTools.class);
    assertThat(frames.get(frames.size() - 5)).isInstanceOf(ServerFrame.AdaptationRecipes.class);
    assertThat(frames.get(frames.size() - 4)).isInstanceOf(ServerFrame.XpGuides.class);
    assertThat(frames.get(frames.size() - 3)).isInstanceOf(ServerFrame.ShortNames.class);
    assertThat(frames.get(frames.size() - 2)).isInstanceOf(ServerFrame.Spending.class);
    assertThat(frames.getLast()).isInstanceOf(ServerFrame.AssetManifest.class);
    assertThat(service.has(player.uuid(), ClientProtocol.SCREENS)).isTrue();
  }

  @Test
  void anItemsClientGetsTheViewerItemsAfterThePlayerViewEndedByAnEmptyFrame() throws ClientProtocolException {
    hello(ClientProtocol.ALL);

    List<ServerFrame.CustomItems> items = itemFrames();
    assertThat(items.get(items.size() - 1).items()).isEmpty();
    List<String> ids = items.stream().flatMap((ServerFrame.CustomItems frame) -> frame.items().stream())
        .map(ItemDescriptor::id).toList();
    assertThat(ids).startsWith("adapt:engine/experience_orb/agility", "adapt:engine/knowledge_orb/agility")
        .contains("adapt:rift/bound_ender_pearl").doesNotHaveDuplicates();
  }

  @Test
  void aRecipesClientGetsTheRecipesOnceAndOthersGetNone() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    List<ServerFrame> recipes = link.frames(player.uuid()).stream().filter(ServerFrame.AdaptationRecipes.class::isInstance).toList();
    assertThat(recipes).hasSize(1);
    assertThat(((ServerFrame.AdaptationRecipes) recipes.get(0)).recipes()).extracting(RecipeView::adaptationId).contains("adapt:rift/gate");
  }

  @Test
  void aClientWithoutTheItemsCapabilityGetsNoItems() throws ClientProtocolException {
    hello(ClientProtocol.ALL & ~ClientProtocol.ITEMS & ~ClientProtocol.TOOLS & ~ClientProtocol.RECIPES);

    assertThat(link.frames(player.uuid())).hasSize(7).noneMatch(ServerFrame.CustomItems.class::isInstance);
  }

  @Test
  void unchangedItemsAreNotSentAgain() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();

    line().setAdaptation(blink, 1);
    ClientUiService.changed(profile);
    platform.scheduler().advance(2);

    assertThat(link.frames(player.uuid())).isNotEmpty().noneMatch(ServerFrame.CustomItems.class::isInstance);
  }

  @Test
  void reloadedMessagesResendTheCatalogAndItemsInTheSameLocale() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();

    assertThat(AdaptLanguage.reloadPassive()).isTrue();
    ClientUiService.changed(profile);
    platform.scheduler().advance(2);

    assertThat(only(ServerFrame.Catalog.class).catalog().locale()).isEqualTo(AdaptLanguage.locale(player.uuid()));
    assertThat(link.frames(player.uuid())).anyMatch(ServerFrame.CustomItems.class::isInstance);
  }

  @Test
  void unchangedMessagesDoNotResendTheCatalog() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();

    ClientUiService.changed(profile);
    platform.scheduler().advance(2);

    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.Catalog.class::isInstance);
  }

  @Test
  void onlyAPanelClientOpensTheNativeLanguageEditor() throws ClientProtocolException {
    PlayerCommandSource source = new PlayerCommandSource(player);
    String[] edit = {"server", "edit"};
    assertThat(AdaptLanguageSwitcher.opensCoreEditor(source, edit)).isFalse();

    hello(ClientProtocol.ALL);

    assertThat(AdaptLanguageSwitcher.opensCoreEditor(source, edit)).isTrue();
    assertThat(AdaptLanguageSwitcher.opensCoreEditor(source, new String[] {"server", "edit", "de_DE"})).isTrue();
    assertThat(AdaptLanguageSwitcher.opensCoreEditor(source, new String[] {"server", "de_DE"})).isFalse();
    assertThat(AdaptLanguageSwitcher.opensCoreEditor(source, new String[] {"server"})).isFalse();
  }

  @Test
  void aClientWithoutPanelsKeepsThePlatformLanguageEditor() throws ClientProtocolException {
    hello(ClientProtocol.ALL & ~ClientProtocol.PANEL);

    assertThat(AdaptLanguageSwitcher.opensCoreEditor(new PlayerCommandSource(player), new String[] {"server", "edit"})).isFalse();
  }

  @Test
  void aPlayerWithoutTheClientGetsNothing() {
    ClientUiService.changed(profile);
    platform.scheduler().advance(2);

    assertThat(link.frames(player.uuid())).isEmpty();
    assertThat(service.has(player.uuid(), ClientProtocol.SCREENS)).isFalse();
  }

  @Test
  void aClientLackingOneAssetIsSentExactlyThatAsset() throws ClientProtocolException {
    byte[] alchemy = PngImages.encode(16, 16, new int[256]);
    byte[] brewing = PngImages.encode(16, 16, filled(0xFF336699));
    adapt.core().assetInstaller().install(new AssetBundle() {
      private final List<AssetEntry> entries = List.of(
          AssetBundle.classify("alchemist", "textures/gui/skill/alchemy.png"),
          AssetBundle.classify("alchemist", "textures/gui/skill/brewing.png"));

      @Override
      public String namespace() {
        return "alchemist";
      }

      @Override
      public List<AssetEntry> entries() {
        return entries;
      }

      @Override
      public byte[] read(AssetEntry entry) {
        return entry.path().endsWith("alchemy.png") ? alchemy : brewing;
      }
    }, "Alchemist");
    hello(ClientProtocol.ALL);

    ServerFrame.AssetManifest manifest = only(ServerFrame.AssetManifest.class);
    assertThat(manifest.assets()).contains(
        new AssetRef("alchemist:textures/gui/skill/alchemy.png", AssetHashes.sha1(alchemy)),
        new AssetRef("alchemist:textures/gui/skill/brewing.png", AssetHashes.sha1(brewing)));
    link.clear();

    client(new ClientFrame.AssetRequest(List.of("alchemist:textures/gui/skill/alchemy.png", "alchemist:missing.png")));
    client(new ClientFrame.AssetRequest(List.of("alchemist:textures/gui/skill/alchemy.png")));

    assertThat(link.frames(player.uuid())).containsExactly(
        new ServerFrame.Asset("alchemist:textures/gui/skill/alchemy.png", AssetHashes.sha1(alchemy), alchemy));
  }

  @Test
  void everyRegisteredSkillWithoutAuthoredArtIsOfferedAGeneratedTheme() throws ClientProtocolException {
    hello(ClientProtocol.ALL);

    assertThat(only(ServerFrame.AssetManifest.class).assets()).extracting(AssetRef::resource).contains(
        "adapt:themes/rift.json", "adapt:textures/gui/theme/rift.png",
        "adapt:themes/agility.json", "adapt:textures/gui/theme/agility.png");
  }

  @Test
  void aChangedCatalogSendsTheManifestAgain() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();

    adapt.core().assetInstaller().uninstall("alchemist");
    adapt.core().assetInstaller().install(new AssetBundle() {
      @Override
      public String namespace() {
        return "alchemist";
      }

      @Override
      public List<AssetEntry> entries() {
        return List.of();
      }

      @Override
      public byte[] read(AssetEntry entry) {
        throw new IllegalArgumentException();
      }
    }, "Alchemist");
    platform.scheduler().advance(2);

    assertThat(only(ServerFrame.AssetManifest.class)).isNotNull();
  }

  @Test
  void aClientWithoutAssetsIsNeverSentArt() throws ClientProtocolException {
    hello(ClientProtocol.ALL & ~ClientProtocol.ASSETS);

    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.AssetManifest.class::isInstance);
  }

  private static int[] filled(int argb) {
    int[] pixels = new int[256];
    Arrays.fill(pixels, argb);
    return pixels;
  }

  @Test
  void learningAnAffordableAdaptationUpdatesThePlayer() throws ClientProtocolException {
    affordLearning();
    hello(ClientProtocol.ALL);
    link.clear();

    client(new ClientFrame.Learn("adapt:rift/blink", 1, registry.getCatalogRevision()));

    assertThat(line().getAdaptationLevel("adapt:rift/blink")).isEqualTo(1);
    ServerFrame.PlayerUpdate update = only(ServerFrame.PlayerUpdate.class);
    assertThat(update.delta().adaptationLevels()).containsEntry("adapt:rift/blink", 1);
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.SUCCESS);
  }

  @Test
  void learningWithoutKnowledgeFailsAndChangesNothing() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();

    client(new ClientFrame.Learn("adapt:rift/blink", 1, registry.getCatalogRevision()));

    assertThat(line().getAdaptationLevel("adapt:rift/blink")).isZero();
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.FAILURE);
    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.PlayerUpdate.class::isInstance);
  }

  @Test
  void aStaleCatalogRevisionIsRefused() throws ClientProtocolException {
    affordLearning();
    hello(ClientProtocol.ALL);
    link.clear();

    client(new ClientFrame.Learn("adapt:rift/blink", 1, registry.getCatalogRevision() - 1));

    assertThat(line().getAdaptationLevel("adapt:rift/blink")).isZero();
    ServerFrame.Feedback feedback = only(ServerFrame.Feedback.class);
    assertThat(feedback.kind()).isEqualTo(FeedbackKind.FAILURE);
    assertThat(feedback.text()).isEqualTo(AdaptLanguage.text(GuiMessages.CLIENT_CATALOG_CHANGED));
  }

  @Test
  void anUnknownAdaptationOrLevelIsRefused() throws ClientProtocolException {
    affordLearning();
    hello(ClientProtocol.ALL);
    link.clear();

    client(new ClientFrame.Learn("rift-nothing", 1, registry.getCatalogRevision()));
    client(new ClientFrame.Learn("adapt:rift/blink", blink.getMaxLevel() + 1, registry.getCatalogRevision()));

    assertThat(line().getAdaptationLevel("adapt:rift/blink")).isZero();
    assertThat(link.frames(player.uuid())).hasSize(2).allSatisfy((ServerFrame frame) ->
        assertThat(((ServerFrame.Feedback) frame).kind()).isEqualTo(FeedbackKind.FAILURE));
  }

  @Test
  void unlearningRefundsAndReportsTheLowerLevel() throws ClientProtocolException {
    affordLearning();
    hello(ClientProtocol.ALL);
    client(new ClientFrame.Learn("adapt:rift/blink", 1, registry.getCatalogRevision()));
    link.clear();

    client(new ClientFrame.Unlearn("adapt:rift/blink", 0, registry.getCatalogRevision()));

    assertThat(line().getAdaptationLevel("adapt:rift/blink")).isZero();
    assertThat(only(ServerFrame.PlayerUpdate.class).delta().adaptationLevels()).containsEntry("adapt:rift/blink", 0);
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.SUCCESS);
  }

  @Test
  void preferencesSetAndResetThroughThePolicy() throws ClientProtocolException {
    line().setAdaptation(blink, 1);
    hello(ClientProtocol.ALL);
    link.clear();
    PreferenceKey landing = new PreferenceKey(PreferenceOwner.ADAPTATION, "adapt:rift/blink", "landing");

    client(new ClientFrame.SetPreference(PreferenceOwner.ADAPTATION, "adapt:rift/blink", "landing", "NEAR"));

    assertThat(profile.getData().getPreferences().get("adapt:rift/blink", "landing")).isEqualTo("NEAR");
    assertThat(only(ServerFrame.PlayerUpdate.class).delta().preferences()).contains(new PreferenceValue(landing, "NEAR"));
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.SUCCESS);
    link.clear();

    client(new ClientFrame.ResetPreference(PreferenceOwner.ADAPTATION, "adapt:rift/blink"));

    assertThat(profile.getData().getPreferences().get("adapt:rift/blink", "landing")).isNull();
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.SUCCESS);
  }

  @Test
  void aLockedPreferenceIsDenied() throws ClientProtocolException {
    line().setAdaptation(blink, 1);
    AdaptationConfig config = (AdaptationConfig) blink.getConfig();
    Map<String, PreferencePolicy> previous = config.playerPreferences;
    PreferencePolicy locked = new PreferencePolicy();
    locked.playerEditable = false;
    locked.defaultValue = "SERVER";
    locked.allowedValues = List.of("SERVER", "NEAR", "NONE");
    config.playerPreferences = Map.of("landing", locked);
    try {
      hello(ClientProtocol.ALL);
      link.clear();

      client(new ClientFrame.SetPreference(PreferenceOwner.ADAPTATION, "adapt:rift/blink", "landing", "NEAR"));
      client(new ClientFrame.SetPreference(PreferenceOwner.ADAPTATION, "adapt:rift/blink", "landing", "BOGUS"));
      client(new ClientFrame.SetPreference(PreferenceOwner.SKILL, "rift", "landing", "ON"));

      assertThat(profile.getData().getPreferences().get("adapt:rift/blink", "landing")).isNull();
      assertThat(link.frames(player.uuid())).hasSize(3).allSatisfy((ServerFrame frame) ->
          assertThat(((ServerFrame.Feedback) frame).kind()).isEqualTo(FeedbackKind.FAILURE));
    } finally {
      config.playerPreferences = previous;
    }
  }

  @Test
  void theSecondlyCheckDoesNotRebuildAnUnchangedPlayer() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();

    try (MockedStatic<PlayerViews> views = mockStatic(PlayerViews.class, CALLS_REAL_METHODS)) {
      ClientUiService.refresh(profile);
      platform.scheduler().advance(2);

      views.verify(() -> PlayerViews.build(registry, profile), never());
    }
    assertThat(link.frames(player.uuid())).isEmpty();
  }

  @Test
  void theSecondlyCheckSendsXpNothingReported() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();

    line().setXp(line().getXp() + 500D);
    ClientUiService.refresh(profile);
    platform.scheduler().advance(1);

    ServerFrame.PlayerUpdate update = only(ServerFrame.PlayerUpdate.class);
    assertThat(update.delta().skills()).anySatisfy((SkillLineView skill) ->
        assertThat(skill.xp()).isEqualTo(line().getXp()));
  }

  @Test
  void manyChangesInOneTickSendOneUpdate() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();

    line().giveKnowledge(3L);
    line().giveKnowledge(4L);
    line().setAdaptation(blink, 1);
    assertThat(link.frames(player.uuid())).isEmpty();
    platform.scheduler().advance(1);

    ServerFrame.PlayerUpdate update = only(ServerFrame.PlayerUpdate.class);
    assertThat(update.delta().adaptationLevels()).containsEntry("adapt:rift/blink", 1);
    assertThat(update.delta().skills()).anySatisfy((SkillLineView skill) ->
        assertThat(skill.knowledge()).isEqualTo(7L));
    ServerFrame.Spending spending = only(ServerFrame.Spending.class);
    assertThat(spending.spends()).anySatisfy((SpendView spend) -> assertThat(spend.adaptationId()).isEqualTo("adapt:rift/blink"));
    platform.scheduler().advance(2);
    assertThat(link.frames(player.uuid())).hasSize(2);
  }

  @Test
  void aSpendingClientIsToldTheInactiveSkillsPolicy() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    assertThat(only(ServerFrame.Spending.class).inactiveSkills()).isTrue();
  }

  @Test
  void aClientWithoutSpendingIsNeverSentIt() throws ClientProtocolException {
    hello(ClientProtocol.ALL & ~ClientProtocol.SPENDING);
    everySecond(2);
    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.Spending.class::isInstance);
  }

  @Test
  void screensRouteNativelyUntilTheClientWithdraws() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();

    AdaptScreens.openSkills(player);
    AdaptScreens.openAdaptation(player, blink);

    assertThat(link.frames(player.uuid())).containsExactly(
        new ServerFrame.OpenRoute(new Route.Skills()),
        new ServerFrame.OpenRoute(new Route.Adaptation("adapt:rift/blink")));
    verify(menus, never()).open(eq(player), any(ChestMenu.class));

    hello(0);
    link.clear();
    AdaptScreens.openSkills(player);

    assertThat(link.frames(player.uuid())).isEmpty();
    verify(menus).open(eq(player), any(ChestMenu.class));
    assertThat(service.has(player.uuid(), ClientProtocol.SCREENS)).isFalse();
  }

  @Test
  void aGuideRoutesOnlyToAClientWithScreensAndGuides() throws ClientProtocolException {
    Skill<?> golemancy = mock(Skill.class);
    when(golemancy.getId()).thenReturn(Id.of("adapt", "golemancy"));
    when(golemancy.isEnabled()).thenReturn(true);
    when(golemancy.getGuide()).thenReturn(List.of(mock(GuidePage.class)));
    hello(ClientProtocol.ALL);
    link.clear();

    assertThat(AdaptScreens.openGuide(player, golemancy, "crook")).isTrue();
    assertThat(AdaptScreens.openGuide(player, registry.getSkill("adapt:rift"), "")).isFalse();
    assertThat(link.frames(player.uuid())).containsExactly(new ServerFrame.OpenRoute(new Route.Guide("adapt:golemancy", "crook")));

    hello(ClientProtocol.ALL & ~ClientProtocol.GUIDES);
    link.clear();
    AdaptScreens.openGuide(player, golemancy, "");
    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.OpenRoute.class::isInstance);
  }

  @Test
  void theLeadPickRoutesOnlyToAClientWithItsOwnLeadScreen() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();

    assertThat(AdaptScreens.openMutationLeads(player)).isTrue();
    assertThat(link.frames(player.uuid())).containsExactly(new ServerFrame.OpenRoute(new Route.MutateLeads()));

    hello(ClientProtocol.ALL & ~ClientProtocol.MUTATE_LEADS);
    link.clear();
    assertThat(AdaptScreens.openMutationLeads(player)).isFalse();
    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.OpenRoute.class::isInstance);
  }

  @Test
  void aClientWithoutScreensGetsTheChest() throws ClientProtocolException {
    hello(ClientProtocol.HUD);
    link.clear();
    clearInvocations(menus);

    AdaptScreens.openSkills(player);

    assertThat(link.frames(player.uuid())).isEmpty();
    verify(menus).open(eq(player), any(ChestMenu.class));
  }

  @Test
  void aRoutedScreenClosesTheOpenStorageWindowBeforeItShows() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    link.clear();
    StorageView storage = mock(StorageView.class);
    when(menus.currentStorage(player)).thenReturn(storage);

    AdaptScreens.openSkills(player);

    assertThat(link.frames(player.uuid())).containsExactly(new ServerFrame.OpenRoute(new Route.Skills()));
    verify(storage).close();
  }

  @Test
  void aModClientOfAnOlderProtocolIsServedNothingAndGetsTheChest() {
    clearInvocations(menus);
    service.receive(player.uuid(), HexFormat.of().parseHex(HELLO_3_0_0));

    AdaptScreens.openSkills(player);
    AdaptScreens.openAdaptation(player, blink);

    assertThat(service.capability(player.uuid())).isEmpty();
    assertThat(link.frames(player.uuid())).isEmpty();
    verify(menus, times(2)).open(eq(player), any(ChestMenu.class));
    assertThat(platform.log().warnings()).noneMatch((String warning) -> warning.contains("client"));
  }

  @Test
  void quittingForgetsTheClient() throws ClientProtocolException {
    hello(ClientProtocol.ALL);

    adapt.post(new PlayerQuitEvent(player));

    assertThat(service.capability(player.uuid())).isEmpty();
  }

  @Test
  void panelTrafficReachesTheInstalledHandler() throws ClientProtocolException {
    List<String> calls = new ArrayList<>();
    service.panels(new PanelFrameHandler() {
      @Override
      public void click(UUID viewer, ClientFrame.PanelClick click) {
        calls.add("click " + click.slot());
      }

      @Override
      public void input(UUID viewer, ClientFrame.PanelInput input) {
        calls.add("input " + input.text());
      }

      @Override
      public void closed(UUID viewer, ClientFrame.PanelClosed closed) {
        calls.add("closed " + closed.sessionId());
      }

      @Override
      public void skinInput(UUID viewer, ClientFrame.SkinInput input) {
        calls.add("skin " + input.skinId() + " " + input.text());
      }

      @Override
      public void quit(UUID viewer) {
        calls.add("quit");
      }

      @Override
      public void withdrawn(UUID viewer) {
        calls.add("withdrawn");
      }
    });
    hello(ClientProtocol.ALL);

    client(new ClientFrame.PanelClick(4, 1, 13, ClickKind.LEFT));
    client(new ClientFrame.PanelInput(4, 1, 13, "12"));
    client(new ClientFrame.PanelClosed(4));
    client(new ClientFrame.SkinInput(7, 21, "ore"));
    adapt.post(new PlayerQuitEvent(player));

    assertThat(calls).containsExactly("click 13", "input 12", "closed 4", "skin 7 ore", "withdrawn", "quit");
  }

  private void affordLearning() {
    line().giveKnowledge(500L);
    profile.getData().giveMasterXp(XP.getXpForLevel(25));
  }

  @Test
  void jumpReportsAreServedOnlyWhereTheServerSeesNoJumpKey() throws ClientProtocolException {
    hello(ClientProtocol.ALL);

    ServerFrame.Accept accept = (ServerFrame.Accept) link.frames(player.uuid()).get(0);
    assertThat(accept.server().capabilityMask() & ClientProtocol.JUMPS).isZero();
    assertThat(ReportedJumps.reporting(player.uuid())).isFalse();
    platform.host().runGame(FakeGameContent.v1_20_1());
    assertThat(ClientUiService.servedCapabilities(platform.host()))
        .isEqualTo(ClientProtocol.ALL & ~(FidelityProtocol.MODDED_TIER & ~FidelityProtocol.BUKKIT_TIER));
  }

  @Test
  void everyCapabilityBitHasItsOwnName() {
    assertThat(ClientUiService.capabilityNames(ClientProtocol.ALL))
        .containsExactly("screens", "panel", "hud", "toasts", "items", "insight", "jumps", "mutate", "kept", "tools", "mutate_spread", "xp_guide", "spending",
            "unmutate", "skill_toasts", "group_labels", "short_names", "recipes", "assets");
    assertThat(ClientUiService.capabilityNames(ClientProtocol.INSIGHT | ClientProtocol.JUMPS))
        .containsExactly("insight", "jumps");
  }

  @Test
  void aJumpReportingClientFeedsReportedJumpsUntilItWithdraws() {
    service.negotiated(player.uuid(), new ClientCapability(1, ClientProtocol.JUMPS));
    assertThat(ReportedJumps.reporting(player.uuid())).isTrue();

    service.handle(player.uuid(), new ClientFrame.JumpKey(true));
    assertThat(ReportedJumps.down(player.uuid())).isTrue();
    service.handle(player.uuid(), new ClientFrame.JumpKey(false));
    assertThat(ReportedJumps.presses(player.uuid())).isEqualTo(1L);

    service.withdrawn(player.uuid());
    assertThat(ReportedJumps.reporting(player.uuid())).isFalse();
  }

  @Test
  void aFrameTooLargeForTheLinkWarnsOnceAndFallsBackWithoutRebuilding() throws ClientProtocolException {
    link.maxPayload = 64;
    try (MockedStatic<CatalogViews> builds = mockStatic(CatalogViews.class, CALLS_REAL_METHODS)) {
      hello(ClientProtocol.ALL);
      everySecond(5);

      builds.verify(() -> CatalogViews.build(any(), any(), any(), anyBoolean()), times(1));
    }
    assertThat(sendWarnings()).hasSize(1);
    assertThat(service.has(player.uuid(), ClientProtocol.SCREENS)).isFalse();
    assertThat(link.frames(player.uuid())).hasSize(1).allMatch(ServerFrame.Accept.class::isInstance);
  }

  @Test
  void aClientWhoseChannelIsClosedCostsNoCatalogBuildUntilItOpens() throws ClientProtocolException {
    link.open = false;
    try (MockedStatic<CatalogViews> builds = mockStatic(CatalogViews.class, CALLS_REAL_METHODS)) {
      hello(ClientProtocol.ALL);
      everySecond(5);
      builds.verify(() -> CatalogViews.build(any(), any(), any(), anyBoolean()), never());

      link.open = true;
      everySecond(1);
      builds.verify(() -> CatalogViews.build(any(), any(), any(), anyBoolean()), times(1));
    }
    assertThat(sendWarnings()).isEmpty();
    assertThat(link.frames(player.uuid())).anyMatch(ServerFrame.Catalog.class::isInstance);
  }

  @Test
  void aTransportThrowingMidFragmentTrainWarnsOnceAndFallsBackWithoutRebuilding() throws ClientProtocolException {
    link.maxPayload = 4096;
    link.failSecondFragment = true;
    try (MockedStatic<CatalogViews> builds = mockStatic(CatalogViews.class, CALLS_REAL_METHODS)) {
      hello(ClientProtocol.ALL);
      everySecond(5);

      builds.verify(() -> CatalogViews.build(any(), any(), any(), anyBoolean()), times(1));
    }
    assertThat(link.failures).isEqualTo(1);
    assertThat(sendWarnings()).hasSize(1).allMatch((String warning) -> warning.contains("channel gone"));
    assertThat(platform.log().errors()).isEmpty();
    assertThat(service.has(player.uuid(), ClientProtocol.HUD)).isFalse();
    assertThat(ClientUiService.activeSessions().send(player.uuid(), new ServerFrame.HudClearAll())).isFalse();
  }

  @Test
  void aMutateClientIsToldWhichSkillPagesOfferMutate() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.MutateOffers.class::isInstance);

    qualify("rift", "agility");
    everySecond(1);

    assertThat(only(ServerFrame.MutateOffers.class).skillIds()).containsExactlyInAnyOrder("adapt:rift", "adapt:agility");
    everySecond(2);
    assertThat(link.frames(player.uuid())).filteredOn(ServerFrame.MutateOffers.class::isInstance).hasSize(1);
  }

  @Test
  void aPlayerWithNoMutationIsSentNoKeptList() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    everySecond(2);
    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.MutationKept.class::isInstance);
  }

  @Test
  void aToolsClientIsSentEveryToolOnceUnderItsPage() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    everySecond(2);
    ServerFrame.MutationTools tools = only(ServerFrame.MutationTools.class);
    assertThat(tools.tools()).extracting(ToolView::toolId).containsExactly("adapt:agility/tool/grappling_line", "adapt:rift/tool/anchor", "adapt:rift/tool/eye");
    assertThat(tools.tools()).extracting(ToolView::adaptationId).allMatch((String page) -> page.contains("/upgrade/"));
    assertThat(tools.tools()).allMatch((ToolView tool) -> tool.icon().customModelData() != 0);
  }

  @Test
  void aClientWithoutToolsIsNeverSentThem() throws ClientProtocolException {
    hello(ClientProtocol.ALL & ~ClientProtocol.TOOLS);
    everySecond(1);
    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.MutationTools.class::isInstance);
  }

  @Test
  void anXpGuideClientIsSentHowEachSkillEarnsXpOnce() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    everySecond(3);

    ServerFrame.XpGuides guides = only(ServerFrame.XpGuides.class);
    assertThat(guides.title()).isEqualTo("Earning XP");
    assertThat(guides.guides()).isNotEmpty().allSatisfy((XpGuideView guide) -> {
      assertThat(guide.parents()).isEmpty();
      assertThat(guide.sections()).singleElement().satisfies((XpGuideView.Section section) -> assertThat(section.lines()).isNotEmpty());
    });
  }

  @Test
  void aClientWithoutXpGuideIsNeverSentGuides() throws ClientProtocolException {
    hello(ClientProtocol.ALL & ~ClientProtocol.XP_GUIDE);
    everySecond(2);
    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.XpGuides.class::isInstance);
  }

  @Test
  void aClientWithoutKeptIsNeverSentTheList() throws ClientProtocolException {
    hello(ClientProtocol.ALL & ~ClientProtocol.KEPT);
    everySecond(1);
    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.MutationKept.class::isInstance);
  }

  @Test
  void aClientWithoutMutateIsNeverToldOrServed() throws ClientProtocolException {
    hello(ClientProtocol.ALL & ~ClientProtocol.MUTATE);
    qualify("rift", "agility");
    everySecond(1);
    client(new ClientFrame.Mutate("rift"));

    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.MutateOffers.class::isInstance);
    verify(menus, never()).open(eq(player), any(ChestMenu.class));
  }

  @Test
  void theMutateActionOpensThePartnerPickerOnlyWhenOffered() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    client(new ClientFrame.Mutate("rift"));
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.FAILURE);
    verify(menus, never()).open(eq(player), any(ChestMenu.class));

    qualify("rift", "agility");
    client(new ClientFrame.Mutate("rift"));
    platform.scheduler().advance(1);

    verify(menus).open(eq(player), any(ChestMenu.class));
  }

  @Test
  void aSpreadClientIsAnsweredWithTheLeadAloneThenWithThePair() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    qualify("rift", "agility");

    client(new ClientFrame.MutationRequest("rift", "", false));
    MutationSpreadView alone = only(ServerFrame.MutationSpread.class).spread();
    assertThat(alone.partner()).isEmpty();
    assertThat(alone.name()).isEmpty();
    assertThat(alone.leadSide().skillId()).isEqualTo("adapt:rift");
    assertThat(alone.candidate("adapt:agility").state()).isEqualTo(MutationCandidate.State.ELIGIBLE);

    link.clear();
    client(new ClientFrame.MutationRequest("rift", "agility", false));
    MutationSpreadView paired = only(ServerFrame.MutationSpread.class).spread();
    assertThat(paired.partner()).isEqualTo("adapt:agility");
    assertThat(paired.name()).isNotEmpty();
    assertThat(paired.mutatedNow()).isFalse();
    assertThat(profile.getData().getMutations()).isEmpty();
  }

  @Test
  void aPartnerTheRulesRefuseIsShownAsNoPartner() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    qualify("rift");

    client(new ClientFrame.MutationRequest("rift", "agility", false));

    MutationSpreadView spread = only(ServerFrame.MutationSpread.class).spread();
    assertThat(spread.partner()).isEmpty();
    assertThat(spread.candidate("adapt:agility").state()).isEqualTo(MutationCandidate.State.LEVEL_TOO_LOW);
    assertThat(spread.candidate("adapt:agility").reason()).isEqualTo("Needs level 15");
  }

  @Test
  void aClientWithoutTheSpreadIsRefusedIt() throws ClientProtocolException {
    hello(ClientProtocol.ALL & ~ClientProtocol.MUTATE_SPREAD);
    qualify("rift", "agility");

    client(new ClientFrame.MutationRequest("rift", "agility", true));

    assertThat(link.frames(player.uuid())).noneMatch(ServerFrame.MutationSpread.class::isInstance);
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.FAILURE);
    assertThat(profile.getData().getMutations()).isEmpty();
  }

  @Test
  void aConfirmChecksEveryRuleAgainAndNamesTheNewSkillWhenItWentThrough() throws ClientProtocolException {
    hello(ClientProtocol.ALL);
    qualify("rift");
    PlayerSkillLine agility = profile.getData().getSkillLine("agility");
    agility.setXp(XP.getXpForLevel(14) + 1D);
    agility.settleWithoutRewards();

    client(new ClientFrame.MutationRequest("rift", "agility", true));
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.FAILURE);
    assertThat(only(ServerFrame.MutationSpread.class).spread().mutatedNow()).isFalse();
    assertThat(profile.getData().getMutations()).isEmpty();

    link.clear();
    qualify("agility");
    client(new ClientFrame.MutationRequest("rift", "agility", true));

    assertThat(profile.getData().getMutations()).extracting(SkillPair::key).containsExactly("adapt:rift+adapt:agility");
    assertThat(only(ServerFrame.MutationSpread.class).spread().mutatedSkillId()).isEqualTo("adapt:rift+adapt:agility");
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.SUCCESS);
    List<ServerFrame> frames = link.frames(player.uuid());
    int catalog = -1;
    int spread = -1;
    for (int index = 0; index < frames.size(); index++) {
      if (frames.get(index) instanceof ServerFrame.Catalog sent
          && sent.catalog().skills().stream().anyMatch((SkillView skill) -> skill.id().equals("adapt:rift+adapt:agility"))) {
        catalog = index;
      }
      if (frames.get(index) instanceof ServerFrame.MutationSpread) {
        spread = index;
      }
    }
    assertThat(catalog).isNotNegative().isLessThan(spread);
  }

  @Test
  void anUnmutateIsRefusedWithoutDebugModeOrThePermission() throws ClientProtocolException {
    player.setOp(false);
    hello(ClientProtocol.ALL);
    mutateRiftAgility();
    link.clear();

    client(new ClientFrame.Unmutate("adapt:rift+adapt:agility"));

    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.FAILURE);
    assertThat(profile.getData().getMutations()).hasSize(1);
  }

  @Test
  void anUnmutateInDebugModeSendsTheParentsBackBeforeItsAnswer() throws ClientProtocolException {
    player.setOp(false);
    hello(ClientProtocol.ALL);
    mutateRiftAgility();
    AdaptDebugMode.setActive(player.uuid(), true);
    try {
      link.clear();
      client(new ClientFrame.Unmutate("agility"));
    } finally {
      AdaptDebugMode.setActive(player.uuid(), false);
    }

    assertThat(profile.getData().getMutations()).isEmpty();
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.SUCCESS);
    List<ServerFrame> frames = link.frames(player.uuid());
    ServerFrame.Catalog catalog = only(ServerFrame.Catalog.class);
    assertThat(catalog.catalog().skills()).extracting(SkillView::id).contains("adapt:rift", "adapt:agility").doesNotContain("adapt:rift+adapt:agility");
    assertThat(frames.indexOf(catalog)).isLessThan(frames.indexOf(only(ServerFrame.Feedback.class)));
  }

  @Test
  void anAdminMayUnmutateWithoutDebugModeButAClientWithoutTheCapabilityMayNot() throws ClientProtocolException {
    player.setOp(false);
    hello(ClientProtocol.ALL & ~ClientProtocol.UNMUTATE);
    mutateRiftAgility();
    player.grant(MutationGui.UNMUTATE_PERMISSION);
    link.clear();
    client(new ClientFrame.Unmutate("rift"));
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.FAILURE);
    assertThat(profile.getData().getMutations()).hasSize(1);

    hello(ClientProtocol.ALL);
    link.clear();
    client(new ClientFrame.Unmutate("rift"));
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.SUCCESS);
    assertThat(profile.getData().getMutations()).isEmpty();
  }

  @Test
  void aMasterworkFromTheClientRunsTheChestChecksAndSendsTheNewStateBeforeItsAnswer() throws ClientProtocolException {
    player.setOp(false);
    player.grant(MasterworkGui.PERMISSION);
    hello(ClientProtocol.ALL);
    link.clear();

    client(new ClientFrame.Masterwork("rift"));
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.FAILURE);
    assertThat(profile.getData().getMasterworks()).isEmpty();

    masterworkLevel();
    link.clear();
    client(new ClientFrame.Masterwork("rift"));

    assertThat(profile.getData().getMasterworks()).containsExactly(Id.adapt("rift"));
    ServerFrame.Feedback answer = only(ServerFrame.Feedback.class);
    assertThat(answer.kind()).isEqualTo(FeedbackKind.SUCCESS);
    List<ServerFrame> frames = link.frames(player.uuid());
    ServerFrame.PlayerUpdate update = only(ServerFrame.PlayerUpdate.class);
    assertThat(update.delta().skills()).filteredOn((SkillLineView line) -> line.skillId().equals("adapt:rift"))
        .singleElement().extracting(SkillLineView::masterwork).isEqualTo(MasterworkState.MASTERWORKED);
    assertThat(frames.indexOf(update)).isLessThan(frames.indexOf(answer));
  }

  @Test
  void anUnmasterworkIsRefusedOutsideDebugModeAndInItSendsTheStateBackBeforeItsAnswer() throws ClientProtocolException {
    player.setOp(false);
    player.grant(MasterworkGui.PERMISSION);
    masterworkLevel();
    hello(ClientProtocol.ALL);
    client(new ClientFrame.Masterwork("rift"));
    link.clear();

    client(new ClientFrame.Unmasterwork("rift"));
    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.FAILURE);
    assertThat(profile.getData().getMasterworks()).containsExactly(Id.adapt("rift"));

    AdaptDebugMode.setActive(player.uuid(), true);
    try {
      link.clear();
      client(new ClientFrame.Unmasterwork("rift"));
    } finally {
      AdaptDebugMode.setActive(player.uuid(), false);
    }

    assertThat(profile.getData().getMasterworks()).isEmpty();
    ServerFrame.Feedback answer = only(ServerFrame.Feedback.class);
    assertThat(answer.kind()).isEqualTo(FeedbackKind.SUCCESS);
    List<ServerFrame> frames = link.frames(player.uuid());
    ServerFrame.PlayerUpdate update = only(ServerFrame.PlayerUpdate.class);
    assertThat(update.delta().skills()).filteredOn((SkillLineView line) -> line.skillId().equals("adapt:rift"))
        .singleElement().extracting(SkillLineView::masterwork).isEqualTo(MasterworkState.AVAILABLE);
    assertThat(frames.indexOf(update)).isLessThan(frames.indexOf(answer));
  }

  @Test
  void aMasterworkWithoutThePermissionIsRefused() throws ClientProtocolException {
    player.setOp(false);
    masterworkLevel();
    hello(ClientProtocol.ALL);
    link.clear();

    client(new ClientFrame.Masterwork("rift"));

    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.FAILURE);
    assertThat(profile.getData().getMasterworks()).isEmpty();
  }

  @Test
  void aClientOfTheOldestServedVersionJoinsWithoutMasterworkStateAndMayNotMasterwork() throws ClientProtocolException {
    player.setOp(false);
    player.grant(MasterworkGui.PERMISSION);
    masterworkLevel();
    link.version = ClientProtocol.MIN_VERSION;
    service.receive(player.uuid(), FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.MIN_VERSION, ClientProtocol.ALL,
        TestBuilds.CLIENT)));

    assertThat(only(ServerFrame.Accept.class).version()).isEqualTo(ClientProtocol.MIN_VERSION);
    assertThat(only(ServerFrame.Catalog.class).catalog().masterwork()).isEqualTo(MasterworkView.NONE);
    assertThat(only(ServerFrame.Player.class).player().skills()).extracting(SkillLineView::masterwork)
        .containsOnly(MasterworkState.HIDDEN);

    link.clear();
    client(new ClientFrame.Masterwork("rift"));

    assertThat(only(ServerFrame.Feedback.class).kind()).isEqualTo(FeedbackKind.FAILURE);
    assertThat(profile.getData().getMasterworks()).isEmpty();
  }

  private void masterworkLevel() {
    PlayerSkillLine skillLine = profile.getData().getSkillLine("rift");
    skillLine.setXp(XP.getXpForLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel()) + 1D);
    skillLine.settleWithoutRewards();
  }

  private void mutateRiftAgility() {
    qualify("rift", "agility");
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("adapt:rift"), registry.getSkill("adapt:agility"), "Viewer"))
        .isEqualTo(SkillMutations.Result.MUTATED);
    everySecond(1);
  }

  private void qualify(String... skills) {
    for (String skill : skills) {
      PlayerSkillLine skillLine = profile.getData().getSkillLine(skill);
      skillLine.setXp(XP.getXpForLevel(15) + 1D);
      skillLine.settleWithoutRewards();
    }
  }

  private void everySecond(int seconds) {
    for (int second = 0; second < seconds; second++) {
      ClientUiService.changed(profile);
      platform.scheduler().advance(20);
    }
  }

  private List<String> sendWarnings() {
    return platform.log().warnings().stream().filter((String warning) -> warning.contains("Could not send")).toList();
  }

  private PlayerSkillLine line() {
    return profile.getData().getSkillLine("rift");
  }

  private void hello(int mask) throws ClientProtocolException {
    service.receive(player.uuid(), FrameCodec.encodeClient(new ClientFrame.Hello(mask == 0 ? 0 : ClientProtocol.VERSION, mask, TestBuilds.CLIENT)));
  }

  private void client(ClientFrame frame) throws ClientProtocolException {
    service.receive(player.uuid(), FrameCodec.encodeClient(frame));
  }

  private List<ServerFrame.CustomItems> itemFrames() {
    List<ServerFrame.CustomItems> items = new ArrayList<>();
    for (ServerFrame frame : link.frames(player.uuid())) {
      if (frame instanceof ServerFrame.CustomItems chunk) {
        items.add(chunk);
      }
    }
    return items;
  }

  private <T extends ServerFrame> T only(Class<T> type) {
    List<T> matches = new ArrayList<>();
    for (ServerFrame frame : link.frames(player.uuid())) {
      if (type.isInstance(frame)) {
        matches.add(type.cast(frame));
      }
    }
    assertThat(matches).describedAs(type.getSimpleName()).hasSize(1);
    return matches.get(0);
  }

  private static final class RecordingLink implements ClientLink {
    private final Map<UUID, List<ServerFrame>> frames = new ConcurrentHashMap<>();
    private final FrameFragments.Assembler assembler = new FrameFragments.Assembler(FrameLimits.MAX_S2C_BYTES);
    private volatile boolean open = true;
    private volatile int version = ClientProtocol.VERSION;
    private volatile int maxPayload = FrameLimits.MAX_S2C_BYTES;
    private volatile boolean failSecondFragment;
    private int failures;

    @Override
    public boolean open(UUID playerId) {
      return open;
    }

    @Override
    public int maxPayloadBytes() {
      return maxPayload;
    }

    @Override
    public void send(UUID playerId, byte[] frame) {
      if (failSecondFragment && frame[0] == (byte) FrameFragments.OPCODE && frame[2] == 1) {
        failures++;
        throw new IllegalStateException("channel gone");
      }
      try {
        byte[] whole = assembler.accept(frame);
        if (whole != null) {
          frames.computeIfAbsent(playerId, (UUID ignored) -> new ArrayList<>()).add(FrameCodec.decodeServer(whole, version));
        }
      } catch (ClientProtocolException exception) {
        throw new AssertionError(exception);
      }
    }

    List<ServerFrame> frames(UUID playerId) {
      return List.copyOf(frames.getOrDefault(playerId, List.of()));
    }

    void clear() {
      frames.clear();
    }
  }
}
