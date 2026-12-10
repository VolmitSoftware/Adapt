package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.client.link.ClientLink;
import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.ClientProtocolException;
import art.arcane.adapt.client.protocol.FrameCodec;
import art.arcane.adapt.client.server.ScreenActions;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.CatalogViews;
import art.arcane.adapt.client.view.MasteryView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestBuilds;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Scholar's skill picker opens from its bought card on the chest page, through the pack backend and from a client frame. */
class ScholarMasteryEntryTest {
  private static final Id SCHOLAR = Id.adapt("discovery/scholar");

  @TempDir
  Path data;

  private final List<ChestMenu> opened = new ArrayList<>();
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> discovery;
  private MenuSession session;

  @BeforeEach
  void start() {
    HostMenus menus = mock(HostMenus.class);
    session = mock(MenuSession.class);
    when(session.isOpen()).thenReturn(true);
    when(menus.open(any(), any())).thenAnswer(invocation -> {
      opened.add(invocation.getArgument(1));
      return session;
    });
    when(menus.current(any())).thenReturn(session);
    platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Scholar", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class, SkillStealth.class));
    profile = adapt.join(player);
    discovery = adapt.core().getAdaptServer().getSkillRegistry().getSkill("discovery");
    PlayerSkillLine line = profile.getData().getSkillLine("discovery");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), discovery)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ClientLink.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theCatalogCarriesTheLabelOfScholarsMenuAndNoOtherMastery() {
    CatalogView catalog = CatalogViews.build(adapt.core().getAdaptServer().getSkillRegistry(), UUID.randomUUID(), List.of(), false);
    SkillView skill = catalog.skills().stream().filter((SkillView view) -> view.id().endsWith("discovery")).findFirst().orElseThrow();

    assertThat(skill.masteries()).filteredOn((MasteryView mastery) -> mastery.id().equals(SCHOLAR.toString()))
        .extracting(MasteryView::menu).containsExactly("Choose skills");
    assertThat(skill.masteries()).filteredOn((MasteryView mastery) -> !mastery.id().equals(SCHOLAR.toString()))
        .extracting(MasteryView::menu).containsOnly("");
  }

  @Test
  void theChestPageOffersThePickerOnlyOnTheBoughtScholarTile() {
    MasterworkBonuses.open(player, discovery);
    platform.scheduler().advance(1);
    assertThat(lore(tile("Scholar"))).doesNotContain("Choose skills");

    buy();
    MasterworkBonuses.open(player, discovery);
    platform.scheduler().advance(1);
    MenuButton scholar = tile("Scholar");
    assertThat(lore(scholar)).contains("Choose skills");
    assertThat(scholar.meta().actions()).containsEntry(ClickKind.LEFT, "Choose skills");
    int before = opened.size();

    scholar.action().click(new MenuClick(player, session, 0, ClickKind.LEFT));
    platform.scheduler().advance(1);

    assertThat(opened).hasSize(before + 1);
    assertThat(opened.getLast().title()).isEqualTo("Scholar");
  }

  @Test
  void thePackAndClientPathsOpenThePickerOnlyForABuyer() throws ClientProtocolException {
    assertThat(ScreenActions.openMasteryMenu(adapt.core().getAdaptServer().getSkillRegistry(), player, "discovery", SCHOLAR.toString()))
        .isFalse();
    buy();
    assertThat(ScreenActions.openMasteryMenu(adapt.core().getAdaptServer().getSkillRegistry(), player, "discovery",
        "adapt:discovery/field_guide")).isFalse();
    assertThat(ScreenActions.openMasteryMenu(adapt.core().getAdaptServer().getSkillRegistry(), player, "discovery", SCHOLAR.toString()))
        .isTrue();
    assertThat(opened.getLast().title()).isEqualTo("Scholar");
    opened.clear();

    AdaptPorts.install(ClientLink.class, new ClientLink() {
      @Override
      public boolean open(UUID playerId) {
        return true;
      }

      @Override
      public void send(UUID playerId, byte[] frame) {
      }
    });
    adapt.core().getClientUi().receive(player.uuid(),
        FrameCodec.encodeClient(new ClientFrame.Hello(ClientProtocol.VERSION, ClientProtocol.SCREENS, TestBuilds.CLIENT)));
    adapt.core().getClientUi().receive(player.uuid(), FrameCodec.encodeClient(new ClientFrame.OpenMastery("discovery", SCHOLAR.toString())));
    platform.scheduler().advance(1);

    assertThat(opened).singleElement().extracting(ChestMenu::title).isEqualTo("Scholar");
  }

  private void buy() {
    assertThat(Masteries.buy(profile.getData(), discovery, Masteries.group(discovery, SCHOLAR))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private MenuButton tile(String name) {
    Optional<MenuButton> found = opened.getLast().buttons().values().stream()
        .filter((MenuButton button) -> button.icon().name() != null && C.stripColor(button.icon().name()).equals(name)).findFirst();
    return found.orElseThrow();
  }

  private static List<String> lore(MenuButton button) {
    return button.icon().lore().stream().map(C::stripColor).toList();
  }
}
