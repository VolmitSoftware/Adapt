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
import art.arcane.adapt.pack.FakeMenuHost;
import art.arcane.adapt.pack.FakePackWindows;
import art.arcane.adapt.pack.PackResources;
import art.arcane.adapt.pack.PackSamples;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.MasteryView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.pack.layout.TextSpec;
import art.arcane.adapt.pack.layout.Card;
import art.arcane.adapt.pack.layout.ScreenLayout;
import art.arcane.adapt.pack.menu.PackMenuHost;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.surface.PackSupport;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.text.LegacyText;
import art.arcane.adapt.pack.text.Placement;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.volmlib.util.localization.VolmitLocales;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.util.common.misc.MenuSounds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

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
    MasterworkView rules = new MasterworkView(10, 1, 20, 30, List.of(new MasterworkView.Entry("adapt:agility", "Windborne", "Falls never hurt",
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
        "Cost: Skill level 10, Knowledge 0", "Can never be mutated", "This cannot be undone");
    assertThat(rowLore("Super Jump")).contains("Jumps charge twice as fast");
    MenuButton perk = windows.window(player).button(layout(PackGuideScreen.SCREEN).slots(PackGuideScreen.ROWS).get(1));
    assertThat(LegacyText.plain(perk.icon().name())).isEqualTo("Falls never hurt");
    assertThat(perk.clickable()).isFalse();
    assertThat(LegacyText.plain(windows.window(player).button(confirm()).icon().name())).isEqualTo("Masterwork");
    assertThat(windows.window(player).button(confirm()).icon().lore().stream().map(LegacyText::plain))
        .containsExactly("Can never be mutated", "This cannot be undone");
  }

  @Test
  void theConfirmationsButtonMasterworksOnceAndClosesTheMenuForTheCeremony() {
    gains(3);
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    assertThat(windows.window(player).click(confirm(), ClickKind.LEFT)).isTrue();

    assertThat(server.calls).containsExactly("masterwork adapt:agility");
    assertThat(windows.window(player)).as("no menu hides the masterwork's title and ceremony").isNull();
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
    MasterworkView rules = new MasterworkView(10, 1, 20, 30, List.of(new MasterworkView.Entry("adapt:agility", "Windborne", "Falls never hurt", gains)));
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

  /** Agility with twelve learned adaptations in three Masteries of four, a long perk and a long capstone, not yet masterworked. */
  private void crowded() {
    CatalogView view = server.catalog.catalog();
    SkillView agility = view.skills().getFirst();
    List<AdaptationView> many = new ArrayList<>();
    List<MasterworkView.Gain> gains = new ArrayList<>();
    List<String> ids = new ArrayList<>();
    Map<String, Integer> levels = new HashMap<>();
    for (int index = 0; index < 12; index++) {
      String id = "adapt:agility/extra_" + index;
      ids.add(id);
      many.add(new AdaptationView(id, "adapt:agility", "Extra " + index, "", "", ScreenFixtures.JUMP_ICON, true, 3, false,
          List.of(1, 1, 1), List.of(1, 1, 1), List.of(0, 0, 0), List.of(), List.of(List.of(), List.of(), List.of()), List.of(), List.of()));
      gains.add(new MasterworkView.Gain(id, "Gain number " + index + " reaches twice as far and lasts twice as long as it used to", false));
      levels.put(id, 2);
    }
    List<MasteryView> masteries = new ArrayList<>();
    for (int index = 0; index < 3; index++) {
      masteries.add(new MasteryView("adapt:agility/set_" + index, "Set " + index, ScreenFixtures.JUMP_ICON, ids.subList(index * 4, index * 4 + 4),
          "Every member of set " + index + " shares a joint effect far too long for one line of the page", ""));
    }
    SkillView crowded = new SkillView(agility.id(), agility.name(), agility.description(), agility.icon(), agility.color(), agility.enabled(),
        agility.rowGroups(), agility.preferences(), many, masteries);
    MasterworkView rules = new MasterworkView(10, 1, 20, 30, List.of(new MasterworkView.Entry("adapt:agility", "Windborne",
        "Windborne: swing within 0.25s before a hit lands to negate it and arm the next strike, on a 2s cooldown", gains,
        "Windborne also knocks arrows out of the air and widens its timing to 0.35s")));
    server.catalog = new CatalogIndex(new CatalogView(view.revision(), view.locale(), List.of(crowded), view.preferences(), rules),
        server.catalog.shortNames());
    server.player = new PlayerView(server.player.header(), server.player.skills(), levels, server.player.preferences(), server.player.access());
    state(MasterworkState.AVAILABLE);
  }

  /** The letters, digits and punctuation of every leaf of the open page, and the entries named on each. */
  private List<List<String>> leafNames(StringBuilder text) {
    List<List<String>> leaves = new ArrayList<>();
    for (boolean more = true; more; ) {
      String shown = page();
      text.append(shown.replaceAll("[^\\p{Alnum}\\p{Punct}]", "")).append('|');
      leaves.add(cells().stream().map(this::name).filter((String name) -> name != null && !name.isBlank()).toList());
      PackSlot next = layout(PackGuideScreen.SCREEN).slot("foot.next");
      more = windows.window(player).button(next) != null && windows.window(player).button(next).clickable()
          && windows.window(player).click(next, ClickKind.LEFT) && !page().equals(shown);
    }
    return leaves;
  }

  @Test
  void aMasterysJointEffectThePerkAndTheCapstoneAreWrittenWholeOnThePage() {
    crowded();
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    StringBuilder text = new StringBuilder();
    leafNames(text);

    assertThat(text.toString()).contains("Everymemberofset1sharesajointeffectfartoolongforonelineofthepage",
        "Swingwithin0.25sbeforeahitlandstonegateitandarmthenextstrike,ona2scooldown",
        "alsoknocksarrowsoutoftheairandwidensitstimingto0.35s");
  }

  @Test
  void aPerkLongerThanALeafStartsUnderItsHeadingAndRunsOn() {
    String perk = String.join(" ", IntStream.range(0, 90).mapToObj((int word) -> "word" + word).toList());
    CatalogView view = server.catalog.catalog();
    MasterworkView rules = new MasterworkView(10, 1, 20, 30, List.of(new MasterworkView.Entry("adapt:agility", "Windborne", "Windborne: " + perk, List.of())));
    server.catalog = new CatalogIndex(new CatalogView(view.revision(), view.locale(), view.skills(), view.preferences(), rules),
        server.catalog.shortNames());
    state(MasterworkState.AVAILABLE);
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    assertThat(page()).contains("Perk", "Word0 ", "Cost: Skill level 10, Knowledge 0", "Can never be mutated", "This cannot be undone");
    StringBuilder text = new StringBuilder();
    leafNames(text);
    String[] leaves = text.toString().split("\\|");
    assertThat(leaves).hasSizeGreaterThan(2);
    assertThat(leaves).allSatisfy((String leaf) -> assertThat(leaf).contains("word", "Canneverbemutated", "Thiscannotbeundone"));
    for (int word = 1; word < 90; word++) {
      assertThat(text).contains("word" + word);
    }
  }

  @Test
  void aMasteryThatFitsALeafStaysOnOneLeafWithItsMembers() {
    crowded();
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    List<List<String>> leaves = leafNames(new StringBuilder());

    for (int set = 1; set < 3; set++) {
      String head = "Set " + set;
      List<String> leaf = leaves.stream().filter((List<String> names) -> names.contains(head)).findFirst().orElseThrow();
      for (int member = set * 4; member < set * 4 + 4; member++) {
        assertThat(leaf).as("%s in %s", head, leaves).contains("Extra " + member);
      }
    }
  }

  @Test
  void aSkillWithManyMasteriesAndGainsFillsItsLeavesUnderOneMasteriesHeading() {
    crowded();
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    List<PackSlot> rows = layout(PackGuideScreen.SCREEN).slots(PackGuideScreen.ROWS);
    List<Integer> entries = new ArrayList<>();
    int headings = 0;
    for (boolean more = true; more; ) {
      String text = page();
      assertThat(text).as("leaf " + entries.size()).contains("Cost: Skill level 10, Knowledge 0", "Can never be mutated", "This cannot be undone");
      assertThat(windows.window(player).button(confirm())).as("button on leaf " + entries.size()).isNotNull();
      entries.add((int) cells().stream().map(this::name).filter((String name) -> name != null && !name.isBlank()).count());
      headings += text.split("Masteries", -1).length - 1;
      PackSlot next = layout(PackGuideScreen.SCREEN).slot("foot.next");
      more = windows.window(player).button(next) != null && windows.window(player).button(next).clickable()
          && windows.window(player).click(next, ClickKind.LEFT) && !page().equals(text);
    }

    assertThat(entries.stream().mapToInt(Integer::intValue).sum()).as("entries per leaf %s", entries).isEqualTo(29);
    assertThat(entries.size()).as("entries per leaf %s", entries).isLessThanOrEqualTo(9);
    assertThat(entries).allSatisfy((Integer count) -> assertThat(count).isPositive());
    assertThat(entries).filteredOn((Integer count) -> count >= 4).hasSizeGreaterThanOrEqualTo(5);
    assertThat(headings).isEqualTo(1);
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
    assertThat(lore(PackSkillScreen.MUTATE)).containsExactly("Masterworked", "Falls never hurt", "Adaptations +1");
    assertThat(LegacyText.plain(button("icon").icon().name())).isEqualTo("Windborne ⚜");
    assertThat(windows.window(player).menu.title()).isEqualTo("Windborne");
  }

  @Test
  void aMasterworkedSkillDrawsItsDoneLabelWhole() {
    state(MasterworkState.MASTERWORKED);
    screens.openSkill(player, "adapt:agility");

    assertThat(page()).contains("Masterworked").doesNotContain("Masterwork..");
  }

  @Test
  void theDoneLabelFitsItsPlaceInEveryLocale() throws IOException {
    Map<String, String> labels = new HashMap<>();
    labels.put("en_US", MasterworkMessages.MASTERWORKED.english());
    assertThat(VolmitLocales.nonEnglish()).hasSize(17);
    for (String locale : VolmitLocales.nonEnglish()) {
      labels.put(locale, translation(Path.of("../src/main/resources").resolve(locale + ".toml")));
    }
    for (String screen : List.of(PackSkillScreen.SCREEN, PackSkillScreen.SHELF)) {
      for (boolean lowerSlots : List.of(true, false)) {
        TextSpec spec = resources.layout().screen(screen, lowerSlots).text(PackSkillScreen.MASTERWORKED);
        for (Map.Entry<String, String> label : labels.entrySet()) {
          assertThat(resources.name(resources.composer(), spec, label.getValue()).status())
              .as("%s %s %s", screen, lowerSlots, label.getKey()).isNotEqualTo(Placement.Status.TRUNCATED);
        }
      }
    }
  }

  /** The {@code gui.masterwork.masterworked} text of one locale bundle. */
  private static String translation(Path bundle) throws IOException {
    boolean inSection = false;
    for (String line : Files.readAllLines(bundle)) {
      if (line.startsWith("[")) {
        inSection = line.equals("[adapt.gui.masterwork]");
      } else if (inSection && line.startsWith("masterworked = \"")) {
        return line.substring("masterworked = \"".length(), line.length() - 1);
      }
    }
    throw new IllegalStateException("no masterworked label in " + bundle);
  }

  @Test
  void whatIsNotLearnedYetTurnsOverWithTheCostAndClosureStillBesideTheButton() {
    gains(3);
    screens.openSkill(player, "adapt:agility");
    click(PackSkillScreen.MUTATE);

    for (int turns = 0; turns < 6 && !page().contains("When learned"); turns++) {
      assertThat(windows.window(player).click(layout(PackGuideScreen.SCREEN).slot("foot.next"), ClickKind.LEFT)).isTrue();
    }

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
  void aMasterworkedSkillWithMasteriesShowsItsBonusLevelsAsGoldPips() {
    leaps(MasterworkState.MASTERWORKED, 40L);
    screens.openAdaptation(player, "adapt:agility/super_jump");
    List<PackSlot> pips = resources.layout().screen(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS,
        windows.support.lowerSlots()).slots("pips");

    int gold = ToneRule.toned(PackArt.MASTERWORK_GOLD);
    assertThat(windows.window(player).surface.look(pips.get(1)).colours()).containsExactly(gold);
    assertThat(windows.window(player).surface.look(pips.get(2)).colours()).doesNotContain(gold);
  }

  @Test
  void anUnmasterworkedAdaptationShowsNoBonusPips() {
    state(MasterworkState.AVAILABLE);
    screens.openAdaptation(player, "adapt:agility/super_jump");
    List<PackSlot> pips = resources.layout().screen(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS,
        windows.support.lowerSlots()).slots("pips");

    assertThat(windows.window(player).surface.look(pips.get(2)).colours()).doesNotContain(ToneRule.toned(PackArt.MASTERWORK_GOLD));
  }

  private String name(PackSlot slot) {
    MenuButton button = windows.window(player).button(slot);
    return button == null ? null : LegacyText.plain(button.icon().name());
  }

  /** Every slot of the page's rows but the button's, each row from its first slot to the right edge. */
  private List<PackSlot> cells() {
    List<PackSlot> rows = layout(PackGuideScreen.SCREEN).slots(PackGuideScreen.ROWS);
    List<PackSlot> cells = new ArrayList<>();
    for (PackSlot row : rows.subList(0, rows.size() - 1)) {
      for (int column = 0; column < 9 - (row.index() % 9); column++) {
        cells.add(PackGuideScreen.column(row, column));
      }
    }
    return cells;
  }

  /** The slot of the entry named {@code name} on the open leaf or a later one. */
  private PackSlot row(String name) {
    for (int turns = 0; turns < 6; turns++) {
      Optional<PackSlot> found = cells().stream().filter((PackSlot slot) -> name.equals(name(slot))).findFirst();
      if (found.isPresent()) {
        return found.get();
      }
      assertThat(windows.window(player).click(layout(PackGuideScreen.SCREEN).slot("foot.next"), ClickKind.LEFT)).as(name).isTrue();
    }
    throw new AssertionError("No row " + name);
  }

  /** The tooltip lines of the entry named {@code name} on the open leaf or a later one. */
  private List<String> rowLore(String name) {
    return windows.window(player).button(row(name)).icon().lore().stream().map(LegacyText::plain).toList();
  }

  private void leaps(MasterworkState state, long knowledge) {
    server.catalog = ScreenFixtures.withLeaps(server.catalog);
    server.player = ScreenFixtures.player(1, knowledge);
    state(state);
  }

  @Test
  void aSkillWithMasteriesKeepsItsBonusAndListsEachMasteryAndTheCapstoneLockedBeforeTheMasterwork() {
    leaps(MasterworkState.AVAILABLE, 40L);
    screens.openSkill(player, "adapt:agility");

    assertThat(lore(PackSkillScreen.MUTATE)).containsExactly("Falls never hurt", "Adaptations +1", "Masterwork or mutate, never both. Permanent.");
    click(PackSkillScreen.MUTATE);

    assertThat(page()).contains("Masteries", "Leaps", "Locked \u00b7 20 knowledge");
    assertThat(windows.window(player).button(row("Leaps")).clickable()).isFalse();
    assertThat(rowLore("Leaps")).contains("Soft landings");
    row("Wall Jump");
    row("Capstone");
    assertThat(page()).contains("Capstone", "Locked \u00b7 30 knowledge");
    assertThat(rowLore("Capstone")).contains("Falls heal");
  }

  @Test
  void aMasterworkedPlayerBuysAMasteryFromItsRow() {
    leaps(MasterworkState.MASTERWORKED, 40L);
    assertThat(screens.openMasterwork(player, "adapt:agility")).isTrue();

    assertThat(page()).contains("Leaps", "20 knowledge").doesNotContain("Needs 20 knowledge");
    assertThat(windows.window(player).click(row("Leaps"), ClickKind.LEFT)).isTrue();

    assertThat(server.calls).containsExactly("buyMastery adapt:agility " + ScreenFixtures.LEAPS);
  }

  @Test
  void aMasteryThePlayerCannotPayForSaysWhatItNeedsAndDoesNotClick() {
    leaps(MasterworkState.MASTERWORKED, 19L);
    assertThat(screens.openMasterwork(player, "adapt:agility")).isTrue();

    assertThat(page()).contains("Leaps", "Needs 20 knowledge");
    assertThat(windows.window(player).button(row("Leaps")).clickable()).isFalse();
  }

  @Test
  void aBoughtMasteryTakesOnePowerSlotAndOpensTheCapstone() {
    leaps(MasterworkState.MASTERWORKED, 40L);
    Map<String, Integer> levels = new HashMap<>(server.player.adaptationLevels());
    levels.put("adapt:agility/wall_jump", 1);
    server.player = ScreenFixtures.leaping(new PlayerView(server.player.header(), server.player.skills(), levels,
        server.player.preferences(), server.player.access()));
    SkillView agility = server.catalog.skill("adapt:agility");

    assertThat(CatalogIndex.powerUsed(server.player, agility)).isEqualTo(1);
    assertThat(screens.openMasterwork(player, "adapt:agility")).isTrue();
    assertThat(page()).contains("Leaps: Owned");

    assertThat(windows.window(player).click(row("Capstone"), ClickKind.LEFT)).isTrue();
    assertThat(server.calls).containsExactly("buyMastery adapt:agility null");
  }

  @Test
  void aBoughtMasteryWithItsOwnMenuOpensItFromItsRow() {
    server.catalog = ScreenFixtures.withLeaps(server.catalog, "Choose leaps");
    server.player = ScreenFixtures.player(1, 40L);
    state(MasterworkState.MASTERWORKED);
    server.player = ScreenFixtures.leaping(server.player);
    assertThat(screens.openMasterwork(player, "adapt:agility")).isTrue();

    assertThat(rowLore("Leaps")).contains("Choose leaps");
    assertThat(windows.window(player).click(row("Leaps"), ClickKind.LEFT)).isTrue();

    assertThat(server.calls).containsExactly("openMasteryMenu adapt:agility " + ScreenFixtures.LEAPS);
  }

  @Test
  void anUnboughtMasteryWithItsOwnMenuIsStillBoughtFromItsRow() {
    server.catalog = ScreenFixtures.withLeaps(server.catalog, "Choose leaps");
    server.player = ScreenFixtures.player(1, 40L);
    state(MasterworkState.MASTERWORKED);
    assertThat(screens.openMasterwork(player, "adapt:agility")).isTrue();

    assertThat(rowLore("Leaps")).doesNotContain("Choose leaps");
    assertThat(windows.window(player).click(row("Leaps"), ClickKind.LEFT)).isTrue();

    assertThat(server.calls).containsExactly("buyMastery adapt:agility " + ScreenFixtures.LEAPS);
  }

  @Test
  void aMemberRowOfAMasteryOpensThatAdaptation() {
    leaps(MasterworkState.MASTERWORKED, 40L);
    assertThat(screens.openMasterwork(player, "adapt:agility")).isTrue();

    assertThat(windows.window(player).click(row("Wall Jump"), ClickKind.LEFT)).isTrue();

    assertThat(name(layout(PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS).slot("icon"))).isEqualTo("Wall Jump");
  }

  @Test
  void theSecondMemberOfABoughtMasteryCostsNoPower() {
    leaps(MasterworkState.MASTERWORKED, 40L);
    AdaptationView wallJump = server.catalog.adaptation("adapt:agility/wall_jump");

    assertThat(LearnRules.learn(server.catalog, server.player, wallJump, 1, null).powerCost()).isEqualTo(1);
    assertThat(LearnRules.learn(server.catalog, ScreenFixtures.leaping(server.player), wallJump, 1, null).powerCost()).isZero();
  }
}
