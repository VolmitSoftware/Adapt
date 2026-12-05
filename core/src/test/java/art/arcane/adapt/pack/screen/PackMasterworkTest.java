package art.arcane.adapt.pack.screen;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.theme.ToneRule;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.client.view.LearnRules;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.pack.FakeMenuHost;
import art.arcane.adapt.pack.FakePackWindows;
import art.arcane.adapt.pack.PackResources;
import art.arcane.adapt.pack.PackSamples;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.pack.layout.TextSpec;
import art.arcane.adapt.pack.layout.Card;
import art.arcane.adapt.pack.layout.ScreenLayout;
import art.arcane.adapt.pack.menu.PackMenuHost;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.surface.PackSupport;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.text.LegacyText;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.util.common.misc.MenuSounds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PackMasterworkTest {
  private static final int LINE_HEIGHT = 9;
  private final FakePlayer player = new FakePlayer("Viewer", new Loc(new FakeWorld("world"), 0, 64, 0));
  private final FakePackWindows windows = new FakePackWindows();
  private final PackResources resources = PackSamples.resources();
  private final Set<PlayerRef> book = new HashSet<>(Set.of(player));
  private final PackMenuHost host = new PackMenuHost(new FakeMenuHost(), windows, book::contains, () -> resources);
  private final ScreenFixtures.Server server = new ScreenFixtures.Server();
  private final ScreenFixtures.Clock clock = new ScreenFixtures.Clock();
  private final ScreenFixtures.Speaker speaker = new ScreenFixtures.Speaker();
  private final PackScreens screens = new PackScreens(host, server, server, new ScreenFixtures.Prompts(), clock, speaker);

  PackMasterworkTest() {
    server.screens = screens;
    server.mutateOffered = false;
    server.catalog = ScreenFixtures.withMasterwork(ScreenFixtures.catalog(), 10, 1);
  }

  @AfterEach
  void uninstall() {
    AdaptPorts.uninstall(PackScreens.class);
  }

  private void state(MasterworkState state) {
    server.player = ScreenFixtures.masterwork(server.player, state);
  }

  private ScreenLayout layout(String screen) {
    return resources.layout().screen(screen, windows.support.lowerSlots());
  }

  private MenuButton button(String role) {
    return windows.window(player).button(layout(PackSkillScreen.SCREEN).slot(role));
  }

  private void click(String role) {
    assertThat(windows.window(player).click(layout(PackSkillScreen.SCREEN).slot(role), ClickKind.LEFT)).as(role).isTrue();
  }

  private List<String> lore(String role) {
    return button(role).icon().lore().stream().map(LegacyText::plain).toList();
  }

  private boolean noticeShown(String text) {
    return player.actionBars().stream().anyMatch((String line) -> LegacyText.plain(line).contains(text));
  }

  private PackSlot confirm() {
    List<PackSlot> rows = layout(PackGuideScreen.SCREEN).slots(PackGuideScreen.ROWS);
    return PackGuideScreen.column(rows.getLast(), PackMasterworkScreen.BUTTON_FROM);
  }

  private String page() {
    return windows.window(player).surface.titleText();
  }

  /** Agility's masterwork with a gain on each of its adaptations, the player holding {@code superJump} levels of Super Jump. */
  private void gains(int superJump) {
    CatalogView view = server.catalog.catalog();
    MasterworkView rules = new MasterworkView(10, 1, List.of(new MasterworkView.Entry("adapt:agility", "Windborne", "Falls never hurt",
        List.of(new MasterworkView.Gain("adapt:agility/super_jump", "Jumps charge twice as fast", true),
            new MasterworkView.Gain("adapt:agility/wall_jump", "One more wall jump", false)))));
    server.catalog = new CatalogIndex(new CatalogView(view.revision(), view.locale(), view.skills(), view.preferences(), rules),
        server.catalog.shortNames());
    server.player = ScreenFixtures.player(superJump, 40L);
    state(MasterworkState.AVAILABLE);
  }

  @Test
  void anAvailableMasterworkShowsItsButtonWithThePerkAndTheBonus() {
    state(MasterworkState.AVAILABLE);
    screens.openSkill(player, "adapt:agility");

    assertThat(LegacyText.plain(button(PackSkillScreen.MUTATE).icon().name())).isEqualTo("Masterwork");
    assertThat(lore(PackSkillScreen.MUTATE)).containsExactly("Falls never hurt", "Adaptations +1", "Masterwork or mutate, never both. Permanent.");
  }

  @Test
  void thePageSaysWhatThisPlayerGetsBeforeAnythingIsMasterworked() {
    gains(3);
    screens.openSkill(player, "adapt:agility");

    click(PackSkillScreen.MUTATE);

    assertThat(server.calls).isEmpty();
    assertThat(page()).contains("Perk", "Falls never hurt", "Adaptations +1", "Super Jump:", "III \u00bb IV Past max",
        "Jumps charge twice as fast", "Cost: Skill level 10, Knowledge 0", "Can never be mutated", "This cannot be undone");
    MenuButton perk = windows.window(player).button(layout(PackGuideScreen.SCREEN).slots(PackGuideScreen.ROWS).get(1));
    assertThat(LegacyText.plain(perk.icon().name())).isEqualTo("Falls never hurt");
    assertThat(perk.clickable()).isFalse();
    assertThat(LegacyText.plain(windows.window(player).button(confirm()).icon().name())).isEqualTo("Masterwork");
    assertThat(windows.window(player).button(confirm()).icon().lore().stream().map(LegacyText::plain))
        .containsExactly("Can never be mutated", "This cannot be undone");
  }

  @Test
  void theConfirmationsButtonMasterworksOnceAndReturnsToTheSkill() {
    gains(3);
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    assertThat(windows.window(player).click(confirm(), ClickKind.LEFT)).isTrue();

    assertThat(server.calls).containsExactly("masterwork adapt:agility");
    assertThat(noticeShown("Agility masterworked")).isTrue();
    assertThat(page()).doesNotContain("This cannot be undone");
  }

  @Test
  void backFromTheConfirmationReturnsToTheSkillWithNothingMasterworked() {
    gains(3);
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    assertThat(windows.window(player).click(layout(PackGuideScreen.SCREEN).slot("foot.back"), ClickKind.LEFT)).isTrue();

    assertThat(server.calls).isEmpty();
    assertThat(server.routes).containsExactly(new Route.Skill("adapt:agility"));
  }

  @Test
  void aLongConfirmationRunsOnToFurtherLeavesAndEveryLeafKeepsTheWarningsAndTheButton() {
    CatalogView view = server.catalog.catalog();
    SkillView agility = view.skills().getFirst();
    List<AdaptationView> many = new ArrayList<>();
    List<MasterworkView.Gain> gains = new ArrayList<>();
    Map<String, Integer> levels = new HashMap<>();
    for (int index = 0; index < 30; index++) {
      String id = "adapt:agility/extra_" + index;
      many.add(new AdaptationView(id, "adapt:agility", "Extra " + index, "", "", ScreenFixtures.JUMP_ICON, true, 3, false,
          List.of(1, 1, 1), List.of(1, 1, 1), List.of(0, 0, 0), List.of(), List.of(List.of(), List.of(), List.of()), List.of(), List.of()));
      gains.add(new MasterworkView.Gain(id, "Gain number " + index, false));
      levels.put(id, 2);
    }
    SkillView crowded = new SkillView(agility.id(), agility.name(), agility.description(), agility.icon(), agility.color(), agility.enabled(),
        agility.rowGroups(), agility.preferences(), many, List.of());
    MasterworkView rules = new MasterworkView(10, 1, List.of(new MasterworkView.Entry("adapt:agility", "Windborne", "Falls never hurt", gains)));
    server.catalog = new CatalogIndex(new CatalogView(view.revision(), view.locale(), List.of(crowded), view.preferences(), rules),
        server.catalog.shortNames());
    server.player = new PlayerView(server.player.header(), server.player.skills(), levels, server.player.preferences(), server.player.access());
    state(MasterworkState.AVAILABLE);
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    Set<String> seen = new HashSet<>();
    int leaves = 0;
    for (boolean more = true; more; leaves++) {
      String text = page();
      assertThat(text).as("leaf " + leaves).contains("Cost: Skill level 10, Knowledge 0", "Can never be mutated", "This cannot be undone");
      assertThat(windows.window(player).button(confirm())).as("button on leaf " + leaves).isNotNull();
      for (int index = 0; index < 30; index++) {
        if (text.contains("Extra " + index + ": II \u00bb III")) {
          seen.add("level " + index);
        }
        if (text.contains("Gain number " + index)) {
          seen.add("gain " + index);
        }
      }
      PackSlot next = layout(PackGuideScreen.SCREEN).slot("foot.next");
      more = windows.window(player).button(next) != null && windows.window(player).button(next).clickable()
          && windows.window(player).click(next, ClickKind.LEFT) && !page().equals(text);
    }

    assertThat(leaves).isGreaterThan(1);
    assertThat(seen).hasSize(60);
  }

  @Test
  void theConfirmationAlsoFitsTheTopRowsAlone() {
    windows.support = PackSupport.NONE;
    gains(3);
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    assertThat(page()).contains("Perk", "Can never be mutated", "This cannot be undone");
    assertThat(windows.window(player).click(confirm(), ClickKind.LEFT)).isTrue();
    assertThat(server.calls).containsExactly("masterwork adapt:agility");
  }

  @Test
  void theMasterworkEmblemOnASkillCardStaysClearOfItsLevelLabel() {
    for (Card card : layout(PackSkillsScreen.SCREEN).cards()) {
      TextSpec level = card.text("level");
      int left = resources.layout().grid().x(card.icon()) + PackArt.EMBLEM_DX;
      int top = resources.layout().grid().y(card.icon()) + PackArt.EMBLEM_DY;
      boolean apart = left + PackArt.EMBLEM_SIZE <= level.x() || level.x() + level.width() <= left
          || top + PackArt.EMBLEM_SIZE <= level.y() || level.y() + LINE_HEIGHT <= top;
      assertThat(apart).as("emblem over the level of the card at " + card.icon()).isTrue();
    }
  }

  @Test
  void aBonusOfNoLevelsLeavesTheBonusLineOut() {
    server.catalog = ScreenFixtures.withMasterwork(ScreenFixtures.catalog(), 10, 0);
    state(MasterworkState.AVAILABLE);
    screens.openSkill(player, "adapt:agility");

    assertThat(lore(PackSkillScreen.MUTATE)).containsExactly("Falls never hurt", "Masterwork or mutate, never both. Permanent.");
    click(PackSkillScreen.MUTATE);
    assertThat(page()).doesNotContain("Adaptations +");
  }

  @Test
  void aRefusedMasterworkSaysItIsUnavailable() {
    state(MasterworkState.AVAILABLE);
    server.masterwork = null;
    screens.openSkill(player, "adapt:agility");

    click(PackSkillScreen.MUTATE);
    clock.now += 500L;
    assertThat(windows.window(player).click(confirm(), ClickKind.LEFT)).isTrue();

    assertThat(server.calls).containsExactly("masterwork adapt:agility");
    assertThat(noticeShown("not available")).isTrue();
    assertThat(speaker.heard).endsWith(MenuSounds.Action.REFUSE);
  }

  @Test
  void aSkillBelowTheLevelShowsTheLevelAndOpensThePageWithNothingToConfirm() {
    state(MasterworkState.LEVEL_TOO_LOW);
    screens.openSkill(player, "adapt:agility");

    assertThat(LegacyText.plain(button(PackSkillScreen.MUTATE).icon().name())).isEqualTo("Masterwork");
    assertThat(lore(PackSkillScreen.MUTATE)).containsExactly("Level 10", "Masterwork or mutate, never both. Permanent.");
    click(PackSkillScreen.MUTATE);

    assertThat(page()).contains("Falls never hurt", "Adaptations +1", "Level 10", "Can never be mutated");
    assertThat(windows.window(player).button(confirm()).clickable()).isFalse();
    assertThat(server.calls).isEmpty();
  }

  @Test
  void aMutatedSkillShowsMasterworkBlockedByTheMutation() {
    state(MasterworkState.MUTATED);
    screens.openSkill(player, "adapt:agility");

    assertThat(lore(PackSkillScreen.MUTATE)).containsExactly("Closed by mutation");
    click(PackSkillScreen.MUTATE);
    assertThat(server.calls).isEmpty();
  }

  @Test
  void aMasterworkedSkillShowsItsTitledDoneMarkWithThePerk() {
    state(MasterworkState.MASTERWORKED);
    screens.openSkill(player, "adapt:agility");

    MenuButton done = button(PackSkillScreen.MUTATE);
    assertThat(LegacyText.plain(done.icon().name())).isEqualTo("Windborne ⚜");
    assertThat(lore(PackSkillScreen.MUTATE)).containsExactly("Falls never hurt", "Adaptations +1");
    assertThat(LegacyText.plain(button("icon").icon().name())).isEqualTo("Windborne ⚜");
    assertThat(windows.window(player).menu.title()).isEqualTo("Windborne");
  }

  @Test
  void whatIsNotLearnedYetTurnsOverWithTheCostAndClosureStillBesideTheButton() {
    gains(3);
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    assertThat(windows.window(player).click(layout(PackGuideScreen.SCREEN).slot("foot.next"), ClickKind.LEFT)).isTrue();

    assertThat(page()).contains("When learned", "Wall Jump", "One more wall jump", "Cost: Skill level 10, Knowledge 0",
        "Can never be mutated", "This cannot be undone");
  }

  @Test
  void aMasterworkedSkillShowsMutateClosedWithTheReason() {
    state(MasterworkState.MASTERWORKED);
    screens.openSkill(player, "adapt:agility");

    assertThat(LegacyText.plain(button(PackSkillScreen.MUTATE_UNDER).icon().name())).isEqualTo("Mutate");
    assertThat(lore(PackSkillScreen.MUTATE_UNDER)).containsExactly("Closed by masterwork");
    click(PackSkillScreen.MUTATE_UNDER);

    assertThat(noticeShown("Closed by masterwork")).isTrue();
    assertThat(server.calls).isEmpty();
  }

  @Test
  void anAdaptationRowOfThePageOpensThatAdaptation() {
    gains(3);
    state(MasterworkState.MASTERWORKED);
    assertThat(screens.openMasterwork(player, "adapt:agility")).isTrue();

    PackSlot row = layout(PackGuideScreen.SCREEN).slots(PackGuideScreen.ROWS).stream()
        .filter((PackSlot slot) -> windows.window(player).button(slot) != null
            && LegacyText.plain(windows.window(player).button(slot).icon().name()).equals("Super Jump"))
        .findFirst().orElseThrow();
    assertThat(windows.window(player).click(row, ClickKind.LEFT)).isTrue();

    assertThat(name(layout(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS).slot("icon"))).isEqualTo("Super Jump");
  }

  @Test
  void aMasterworkedSkillsCardsStillLearnAndUnlearn() {
    server.player = ScreenFixtures.player(1, 40L);
    state(MasterworkState.MASTERWORKED);
    screens.openSkill(player, "adapt:agility");

    ScreenLayout skill = layout(PackSkillScreen.SCREEN);
    assertThat(windows.window(player).click(skill.cards().get(1).icon(), ClickKind.SHIFT_LEFT)).isTrue();
    assertThat(windows.window(player).click(skill.cards().get(1).icon(), ClickKind.SHIFT_RIGHT)).isTrue();

    assertThat(server.calls).containsExactly("learn adapt:agility/super_jump 2", "unlearn adapt:agility/super_jump 0");
  }

  @Test
  void aMasterworkedSkillsPageShowsTheLevelInForceOverTheLevelHeld() {
    gains(3);
    state(MasterworkState.MASTERWORKED);

    assertThat(screens.openMasterwork(player, "adapt:agility")).isTrue();

    assertThat(page()).contains("IV (III +1) Past max").doesNotContain("III \u00bb IV");
  }

  @Test
  void aMasterworkedSkillsPageShowsWhatItGaveAndNoActionOutsideDebugMode() {
    state(MasterworkState.MASTERWORKED);
    screens.openSkill(player, "adapt:agility");

    click(PackSkillScreen.MUTATE);

    assertThat(page()).contains("Falls never hurt", "Adaptations +1", "Masterworked").doesNotContain("Undo masterwork");
    assertThat(windows.window(player).button(confirm()).clickable()).isFalse();
  }

  @Test
  void inDebugModeAMasterworkedSkillsPageUndoesItOnTheSecondClick() {
    state(MasterworkState.MASTERWORKED);
    server.unmasterworkOffered = true;
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    assertThat(LegacyText.plain(windows.window(player).button(confirm()).icon().name())).isEqualTo("Undo masterwork");
    assertThat(windows.window(player).click(confirm(), ClickKind.LEFT)).isTrue();
    assertThat(server.calls).isEmpty();
    assertThat(LegacyText.plain(windows.window(player).button(confirm()).icon().name())).isEqualTo("Confirm undo");

    assertThat(windows.window(player).click(confirm(), ClickKind.LEFT)).isTrue();

    assertThat(server.calls).containsExactly("unmasterwork adapt:agility");
    assertThat(noticeShown("Undone")).isTrue();
  }

  @Test
  void theRouteOpensThePageDirectly() {
    gains(3);

    assertThat(screens.openMasterwork(player, "adapt:agility")).isTrue();

    assertThat(page()).contains("III \u00bb IV Past max", "This cannot be undone");
  }

  @Test
  void aHiddenMasterworkLeavesTheHeaderToMutate() {
    server.mutateOffered = true;
    screens.openSkill(player, "adapt:agility");

    assertThat(LegacyText.plain(button(PackSkillScreen.MUTATE).icon().name())).isEqualTo("Mutate");
    assertThat(button(PackSkillScreen.MUTATE_UNDER)).isNull();
  }

  @Test
  void withMutateAlsoOfferedMutateMovesUnderTheHeaderAndStillOpensTheSpread() {
    server.mutateOffered = true;
    state(MasterworkState.AVAILABLE);
    screens.openSkill(player, "adapt:agility");

    assertThat(LegacyText.plain(button(PackSkillScreen.MUTATE).icon().name())).isEqualTo("Masterwork");
    assertThat(LegacyText.plain(button(PackSkillScreen.MUTATE_UNDER).icon().name())).isEqualTo("Mutate");
    click(PackSkillScreen.MUTATE_UNDER);
    assertThat(server.routes).containsExactly(new Route.Mutate("adapt:agility"));
  }

  @Test
  void topRowsOnlyAlsoKeepsBothControls() {
    windows.support = PackSupport.NONE;
    server.mutateOffered = true;
    state(MasterworkState.AVAILABLE);
    screens.openSkill(player, "adapt:agility");

    assertThat(LegacyText.plain(button(PackSkillScreen.MUTATE).icon().name())).isEqualTo("Masterwork");
    assertThat(LegacyText.plain(button(PackSkillScreen.MUTATE_UNDER).icon().name())).isEqualTo("Mutate");
  }

  @Test
  void theHeaderPlaceGoesToUnmutateThenMasterworkThenMutate() {
    assertThat(PackSkillScreen.header(true, true, MasterworkState.MUTATED))
        .isEqualTo(new PackSkillScreen.Header(PackSkillScreen.Place.UNMUTATE, false));
    assertThat(PackSkillScreen.header(false, true, MasterworkState.AVAILABLE))
        .isEqualTo(new PackSkillScreen.Header(PackSkillScreen.Place.MASTERWORK, true));
    assertThat(PackSkillScreen.header(false, false, MasterworkState.LEVEL_TOO_LOW))
        .isEqualTo(new PackSkillScreen.Header(PackSkillScreen.Place.MASTERWORK, false));
    assertThat(PackSkillScreen.header(false, true, MasterworkState.HIDDEN))
        .isEqualTo(new PackSkillScreen.Header(PackSkillScreen.Place.MUTATE, false));
    assertThat(PackSkillScreen.header(false, false, MasterworkState.HIDDEN))
        .isEqualTo(new PackSkillScreen.Header(PackSkillScreen.Place.NONE, false));
  }

  @Test
  void aMasterworkedAdaptationShowsItsBonusLevelsAsGoldPips() {
    state(MasterworkState.MASTERWORKED);
    screens.openAdaptation(player, "adapt:agility/super_jump");
    List<PackSlot> pips = resources.layout().screen(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS,
        windows.support.lowerSlots()).slots("pips");

    SlotLook learned = windows.window(player).surface.look(pips.get(0));
    SlotLook bonus = windows.window(player).surface.look(pips.get(1));
    SlotLook beyond = windows.window(player).surface.look(pips.get(2));
    int gold = ToneRule.toned(PackArt.MASTERWORK_GOLD);
    assertThat(learned.colours()).doesNotContain(gold);
    assertThat(bonus.itemModel()).isEqualTo(resources.item(PackArt.pipRing(PackArt.PIP_LEARNED, 2), "adapt:agility").itemModel());
    assertThat(bonus.colours()).containsExactly(gold);
    assertThat(beyond.colours()).doesNotContain(gold);
  }

  @Test
  void anUnmasterworkedAdaptationShowsNoBonusPips() {
    state(MasterworkState.AVAILABLE);
    screens.openAdaptation(player, "adapt:agility/super_jump");
    List<PackSlot> pips = resources.layout().screen(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS,
        windows.support.lowerSlots()).slots("pips");

    assertThat(windows.window(player).surface.look(pips.get(2)).colours()).doesNotContain(ToneRule.toned(PackArt.MASTERWORK_GOLD));
  }

  @Test
  void aSkillWithMasterworkGroupsOffersTheGroupsInPlaceOfTheBonus() {
    server.catalog = ScreenFixtures.withLeaps(server.catalog);
    state(MasterworkState.AVAILABLE);
    screens.openSkill(player, "adapt:agility");

    assertThat(lore(PackSkillScreen.MUTATE)).containsExactly("Falls never hurt", "Grouped: Leaps", "Masterwork or mutate, never both. Permanent.");
    click(PackSkillScreen.MUTATE);
    assertThat(page()).contains("Grouped: 1", "Leaps", "Super Jump, Wall Jump", "Can never be mutated").doesNotContain("Adaptations +1");
  }

  @Test
  void aGroupsPageSaysWhatItIsItsPerkAndWhatTheNextLevelGivesEachMember() {
    openLeaps(1, Map.of());
    screens.openAdaptation(player, ScreenFixtures.LEAPS);
    ScreenLayout levels = layout(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS);

    assertThat(page()).contains("Every way you leave", "Perk: Soft landings", "Super Jump I \u00bb II", "+2 blocks", "Walls I \u00bb II", "+2 jumps")
        .doesNotContain("+ Super Jump", "+ Walls");
    List<String> third = windows.window(player).button(levels.slots("pips").get(2)).icon().lore().stream().map(LegacyText::plain).toList();
    assertThat(third).contains("Super Jump II \u00bb III", "+3 blocks", "Walls II").doesNotContain("+ Walls II");
  }

  @Test
  void aMasterworkedPlayerSeesEachGroupAsOneEntryInOnePowerSlot() {
    server.catalog = ScreenFixtures.withLeaps(server.catalog);
    state(MasterworkState.MASTERWORKED);
    server.player = ScreenFixtures.leaping(server.player, 1);
    CatalogIndex catalog = server.catalog;
    SkillView agility = catalog.skill("adapt:agility");

    assertThat(catalog.groups(server.player, "adapt:agility")).singleElement()
        .satisfies((List<AdaptationView> row) -> assertThat(row).extracting(AdaptationView::id).containsExactly(ScreenFixtures.LEAPS));
    assertThat(catalog.entries(server.player, agility)).extracting(AdaptationView::id).containsExactly(ScreenFixtures.LEAPS);
    assertThat(CatalogIndex.powerUsed(server.player, agility)).isEqualTo(1);
    AdaptationView leaps = catalog.adaptation(ScreenFixtures.LEAPS);
    assertThat(LearnRules.learn(catalog, server.player, leaps, 2, null).knowledgeCost()).isEqualTo(7);
    assertThat(screens.openAdaptation(player, ScreenFixtures.LEAPS)).isTrue();
  }

  @Test
  void aMasterworkedGroupShowsNoBonusPips() {
    server.catalog = ScreenFixtures.withLeaps(server.catalog);
    state(MasterworkState.MASTERWORKED);
    server.player = ScreenFixtures.leaping(server.player, 1);
    screens.openAdaptation(player, ScreenFixtures.LEAPS);
    List<PackSlot> pips = resources.layout().screen(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS,
        windows.support.lowerSlots()).slots("pips");

    assertThat(windows.window(player).surface.look(pips.get(1)).colours()).doesNotContain(ToneRule.toned(PackArt.MASTERWORK_GOLD));
  }

  private void openLeaps(int level, Map<String, List<Integer>> refunds) {
    server.catalog = ScreenFixtures.withLeaps(server.catalog);
    state(MasterworkState.MASTERWORKED);
    PlayerView leaping = ScreenFixtures.leaping(server.player, level);
    server.player = new PlayerView(leaping.header(), leaping.skills(), leaping.adaptationLevels(), leaping.preferences(),
        leaping.access(), refunds);
  }

  private String name(PackSlot slot) {
    MenuButton button = windows.window(player).button(slot);
    return button == null ? null : LegacyText.plain(button.icon().name());
  }

  @Test
  void aMemberOpenedDirectlyLandsOnItsGroupsPage() {
    openLeaps(1, Map.of());

    assertThat(screens.openAdaptation(player, "adapt:agility/super_jump")).isTrue();

    assertThat(name(layout(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS).slot("icon"))).isEqualTo("Leaps");
  }

  @Test
  void aGroupsUnlearnOffersTheRefundTheServerReported() {
    openLeaps(1, Map.of(ScreenFixtures.LEAPS, List.of(9)));
    screens.openAdaptation(player, ScreenFixtures.LEAPS);

    MenuButton unlearn = windows.window(player).button(layout(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS)
        .slot(PackAdaptationScreen.UNLEARN));
    assertThat(unlearn.icon().lore().stream().map(LegacyText::plain).toList()).contains("Refund 9 Knowledge");
  }

  @Test
  void aGroupPagesSettingsListTheMembersWithPreferencesEachOpeningItsOwnAndBackReturnsToTheList() {
    openLeaps(3, Map.of());
    screens.openAdaptation(player, ScreenFixtures.LEAPS);
    List<PackSlot> tabs = layout(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS).slots("foot.tabs");
    windows.window(player).click(tabs.get(tabs.size() - 1), ClickKind.LEFT);
    ScreenLayout settings = layout(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.SETTINGS);
    List<PackSlot> rows = settings.slots(PackAdaptationScreen.PREF_ROWS);

    assertThat(name(rows.get(0))).isEqualTo("Super Jump");
    assertThat(name(rows.get(1))).isNull();

    windows.window(player).click(rows.get(0), ClickKind.LEFT);
    assertThat(name(rows.get(0))).isEqualTo("Mode");
    windows.window(player).click(rows.get(0), ClickKind.LEFT);
    assertThat(server.calls).containsExactly("set ADAPTATION adapt:agility/super_jump mode HARD");

    windows.window(player).click(settings.slot("foot.back"), ClickKind.LEFT);
    assertThat(name(rows.get(0))).isEqualTo("Super Jump");
    assertThat(server.routes).isEmpty();
  }

  @Test
  void aGroupPagesRecipesListEveryMembersRecipesInMemberOrder() {
    openLeaps(3, Map.of());
    RecipeView.Item string = new RecipeView.Item(IconRef.item("minecraft:string"), "", "item.minecraft.string", 1, List.of());
    RecipeView.Item hook = new RecipeView.Item(IconRef.item("minecraft:tripwire_hook"), "Hook", "", 1, List.of());
    List<RecipeView> recipes = new ArrayList<>(List.of(new RecipeView("adapt:agility/wall_jump", RecipeView.Kind.SHAPELESS, 1, "", 0,
        List.of(string, string), hook)));
    recipes.addAll(ScreenFixtures.recipes());
    server.recipes = recipes;
    screens.openAdaptation(player, ScreenFixtures.LEAPS);
    List<PackSlot> tabs = layout(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS).slots("foot.tabs");

    PackSlot recipesTab = tabs.stream().filter((PackSlot tab) -> "Recipes".equals(name(tab))).findFirst().orElseThrow();
    windows.window(player).click(recipesTab, ClickKind.LEFT);
    List<PackSlot> picks = layout(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.RECIPES).slots("recipe.pick");

    assertThat(List.of(name(picks.get(0)), name(picks.get(1)), name(picks.get(2)))).containsExactly("Springs", "Pads", "Hook");
  }

  @Test
  void anUnmasterworkedPlayerSeesTheMembersOfAGroup() {
    server.catalog = ScreenFixtures.withLeaps(server.catalog);
    state(MasterworkState.AVAILABLE);
    SkillView agility = server.catalog.skill("adapt:agility");

    assertThat(server.catalog.groups(server.player, "adapt:agility")).singleElement()
        .satisfies((List<AdaptationView> row) -> assertThat(row).extracting(AdaptationView::id)
            .containsExactly("adapt:agility/super_jump", "adapt:agility/wall_jump"));
    assertThat(server.catalog.entries(server.player, agility)).hasSize(2);
    assertThat(screens.openAdaptation(player, ScreenFixtures.LEAPS)).isFalse();
  }
}
