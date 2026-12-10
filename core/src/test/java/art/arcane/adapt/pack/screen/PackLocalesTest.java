package art.arcane.adapt.pack.screen;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.KeptView;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.MasterworkPage;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.MutationWords;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.ToolView;
import art.arcane.adapt.engine.gui.MasterworkWords;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.MarkupPort;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.localization.catalog.GuideMessages;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.adapt.localization.catalog.MutatedMessages;
import art.arcane.adapt.localization.catalog.MutationMessages;
import art.arcane.adapt.pack.FakeMenuHost;
import art.arcane.adapt.pack.FakePackWindows;
import art.arcane.adapt.pack.PackResources;
import art.arcane.adapt.pack.PackSamples;
import art.arcane.adapt.pack.layout.Card;
import art.arcane.adapt.pack.layout.ScreenLayout;
import art.arcane.adapt.pack.layout.TextSpec;
import art.arcane.adapt.pack.menu.PackMenuHost;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.surface.PackSupport;
import art.arcane.adapt.pack.text.LegacyText;
import art.arcane.adapt.pack.text.TextScripts;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuMeta;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.util.common.format.C;
import art.arcane.volmlib.util.localization.MessageArgs;
import art.arcane.volmlib.util.localization.MessageArgument;
import art.arcane.volmlib.util.localization.TextKey;
import art.arcane.volmlib.util.localization.VolmitLocales;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * In every locale, with and without the player slots, each label of every pack screen reaches the player whole. Text
 * the pack can move off the title line is drawn in the title, never cut; text in a script it cannot move (Japanese,
 * Korean, Chinese, Hebrew) is left out of the title and carried by the tooltip of a control on the page.
 */
class PackLocalesTest extends AdaptTestBase {
  private static final Path BUNDLES = Path.of("../src/main/resources");
  private static final String CUT = "..";
  private static final String AGILITY = "adapt:agility";
  private static final String SUPER_JUMP = "adapt:agility/super_jump";
  private static final int PRIVATE_USE_FIRST = 0xE000;
  private static final int PRIVATE_USE_LAST = 0xF8FF;
  private static final int MAX_LEAVES = 20;
  private static final RecipeView.Item FEATHER = new RecipeView.Item(IconRef.item("minecraft:feather"), "", "", 2, List.of());
  private static final RecipeView.Item BOOTS = new RecipeView.Item(IconRef.item("minecraft:leather_boots"), "Springs", "", 1, List.of());

  private final FakePlayer player = new FakePlayer("Viewer", new Loc(new FakeWorld("world"), 0, 64, 0));
  private final FakePackWindows windows = new FakePackWindows();
  private final PackResources resources = PackSamples.resources();
  private final ScreenFixtures.Server server = new ScreenFixtures.Server();
  private final ScreenFixtures.Prompts prompts = new ScreenFixtures.Prompts();
  private final PackMenuHost host = new PackMenuHost(new FakeMenuHost(), windows, (PlayerRef ignored) -> true, () -> resources);
  private final PackScreens screens = new PackScreens(host, server, server, prompts, new ScreenFixtures.Clock(), new ScreenFixtures.Speaker());

  /** A label of the page and the slot of the control whose tooltip carries it when the title cannot, null for any control. */
  private record Label(String markup, PackSlot control) {
  }

  @BeforeEach
  void wire() {
    server.screens = screens;
    server.catalog = ScreenFixtures.withMasterwork(ScreenFixtures.catalog(), 10, 1);
  }

  @AfterEach
  void uninstall() throws IOException {
    AdaptPorts.uninstall(PackScreens.class);
    AdaptConfig.selectLanguage("en_US");
    AdaptLanguage.reloadPassive();
  }

  static List<Arguments> cases() {
    List<String> locales = new ArrayList<>(List.of("en_US"));
    locales.addAll(VolmitLocales.nonEnglish());
    List<Arguments> cases = new ArrayList<>();
    for (String locale : locales) {
      cases.add(Arguments.of(locale, true));
      cases.add(Arguments.of(locale, false));
    }
    return cases;
  }

  private void speak(String locale, boolean lower) throws IOException {
    windows.support = lower ? PackSupport.FULL : PackSupport.NONE;
    if (!locale.equals("en_US")) {
      Path file = AdaptLanguage.languageFolder().toPath().resolve(locale + ".toml");
      Files.createDirectories(file.getParent());
      Files.copy(BUNDLES.resolve(locale + ".toml"), file);
    }
    AdaptConfig.selectLanguage(locale);
    assertThat(AdaptLanguage.reloadPassive()).isTrue();
    assertThat(AdaptLanguage.activeLocale()).isEqualTo(locale);
    server.words = new MutationWords(plain(MutationMessages.MUTATE), plain(MutationMessages.LEAD_ROLE),
        plain(MutationMessages.PARTNER_ROLE), plain(MutationMessages.GAINS), plain(MutationMessages.LOSES), plain(MutationMessages.HOLD),
        plain(MutationMessages.PERMANENT), plain(MutationMessages.SWAP_LEAD),
        C.stripColor(AdaptLanguage.text(MutationMessages.LEVEL, args("level", "{level}"))));
    server.summary = C.stripColor(AdaptLanguage.text(MutationMessages.LEVEL, args("level", 4))) + " · "
        + C.stripColor(AdaptLanguage.text(MutationMessages.KNOWLEDGE, args("knowledge", 3)));
  }

  private static String plain(TextKey key) {
    return C.stripColor(AdaptLanguage.text(key));
  }

  private static String text(TextKey key) {
    return AdaptLanguage.text(key);
  }

  private static MessageArgs args(String name, Object value) {
    return MessageArgs.builder().add(MessageArgument.trusted(name, value)).build();
  }

  private static String text(TextKey key, String name, Object value) {
    return AdaptLanguage.text(key, args(name, value));
  }

  private FakePackWindows.Window window() {
    return windows.window(player);
  }

  private ScreenLayout layout(String screen) {
    return resources.layout().screen(screen, windows.support.lowerSlots());
  }

  private PackSlot slot(String screen, String role) {
    return layout(screen).slot(role);
  }

  /** {@code markup} as a label of {@code screen}'s text {@code role}, carried by {@code control}; none when the layout lacks the role. */
  private List<Label> label(String screen, String role, String markup, PackSlot control) {
    return layout(screen).text(role) == null ? List.of() : List.of(new Label(markup, control));
  }

  /** The name and lore of the control in {@code slot}, or of every control on the page for none, as plain lines. */
  private List<String> tooltip(PackSlot slot) {
    List<MenuButton> buttons = new ArrayList<>();
    if (slot != null) {
      buttons.add(window().button(slot));
    } else {
      buttons.addAll(window().menu.buttons().values());
      buttons.addAll(window().surface.lower().values());
    }
    List<String> lines = new ArrayList<>();
    for (MenuButton button : buttons) {
      if (button == null) {
        continue;
      }
      lines.add(LegacyText.plain(MarkupPort.current().legacy(button.icon().name() == null ? "" : button.icon().name())));
      for (String line : button.icon().lore()) {
        lines.add(LegacyText.plain(MarkupPort.current().legacy(line)));
      }
    }
    return lines;
  }

  /** {@code text} without spaces and without the private-use glyphs of page art and pen shifts. */
  private static String letters(String text) {
    StringBuilder out = new StringBuilder();
    text.codePoints().filter((int point) -> point != ' ' && (point < PRIVATE_USE_FIRST || point > PRIVATE_USE_LAST))
        .forEach(out::appendCodePoint);
    return out.toString();
  }

  /**
   * The title is never cut, and each label is drawn whole in it or, when its script cannot leave the title line, is
   * absent from it and shown in its control's tooltip. Lines of the title are joined by pen shifts, not spaces, so
   * both are left out of the comparison.
   */
  private void assertComplete(String locale, List<Label> labels) {
    String title = window().surface.titleText();
    SoftAssertions softly = new SoftAssertions();
    softly.assertThat(cuts(title)).as("%s cut", locale).isEmpty();
    for (Label label : labels) {
      String plain = LegacyText.plain(MarkupPort.current().legacy(label.markup()));
      if (TextScripts.movable(plain)) {
        softly.assertThat(letters(title)).as("%s title draws %s", locale, plain).contains(letters(plain));
      } else {
        softly.assertThat(letters(title)).as("%s title leaves out %s", locale, plain).doesNotContain(letters(plain));
        softly.assertThat(tooltip(label.control())).as("%s tooltip carries %s", locale, plain).anyMatch((String line) -> line.contains(plain));
      }
    }
    softly.assertAll();
  }

  /** Each run of title text that ends cut short, from the last page glyph before it. */
  private static List<String> cuts(String title) {
    List<String> cuts = new ArrayList<>();
    int at = title.indexOf(CUT);
    while (at >= 0) {
      int start = at;
      while (start > 0 && (title.charAt(start - 1) < PRIVATE_USE_FIRST || title.charAt(start - 1) > PRIVATE_USE_LAST)) {
        start--;
      }
      cuts.add(title.substring(start, at + CUT.length()));
      at = title.indexOf(CUT, at + CUT.length());
    }
    return cuts;
  }

  /**
   * {@link #assertComplete} over every leaf of the open page, from the shown one: no title is cut, and each label is
   * drawn whole in some leaf's title or, when its script cannot leave the title line, left out of every title and
   * carried by its control's tooltip on some leaf.
   */
  private void assertCompleteOnSomeLeaf(String locale, List<Label> labels) {
    assertCompleteOnSomeLeaf(locale, labels, (int leaf) -> screens.page(player, leaf));
  }

  /** {@link #assertCompleteOnSomeLeaf(String, List)} turning the leaves with {@code turn}, given the leaf to show. */
  private void assertCompleteOnSomeLeaf(String locale, List<Label> labels, IntConsumer turn) {
    List<String> titles = new ArrayList<>();
    List<List<String>> tooltips = new ArrayList<>();
    for (int index = 0; index < labels.size(); index++) {
      tooltips.add(new ArrayList<>());
    }
    String title = window().surface.titleText();
    for (int leaf = 1; !titles.contains(title) && leaf <= MAX_LEAVES; leaf++) {
      titles.add(title);
      for (int index = 0; index < labels.size(); index++) {
        tooltips.get(index).addAll(tooltip(labels.get(index).control()));
      }
      turn.accept(leaf);
      title = window().surface.titleText();
    }
    SoftAssertions softly = new SoftAssertions();
    for (String each : titles) {
      softly.assertThat(cuts(each)).as("%s cut", locale).isEmpty();
    }
    for (int index = 0; index < labels.size(); index++) {
      String plain = LegacyText.plain(MarkupPort.current().legacy(labels.get(index).markup()));
      if (TextScripts.movable(plain)) {
        softly.assertThat(titles).as("%s a title draws %s", locale, plain).anyMatch((String each) -> letters(each).contains(letters(plain)));
      } else {
        softly.assertThat(titles).as("%s titles leave out %s", locale, plain).noneMatch((String each) -> letters(each).contains(letters(plain)));
        softly.assertThat(tooltips.get(index)).as("%s tooltip carries %s", locale, plain).anyMatch((String line) -> line.contains(plain));
      }
    }
    softly.assertAll();
  }

  private static List<Label> all(List<List<Label>> groups) {
    List<Label> labels = new ArrayList<>();
    groups.forEach(labels::addAll);
    return labels;
  }

  /** The skill page's level and its learned count, the words or, where they do not fit or cannot be drawn, the numbers. */
  private List<Label> skillPage(int level) {
    return skillPage(level, "learned");
  }

  /** As {@link #skillPage(int)} with the learned count at the text role {@code learnedRole}. */
  private List<Label> skillPage(int level, String learnedRole) {
    String words = AdaptLanguage.text(GuiMessages.PACK_LEARNED_COUNT, MessageArgs.builder()
        .add(MessageArgument.trusted("learned", 1)).add(MessageArgument.trusted("total", 2)).build());
    String plain = LegacyText.plain(words);
    TextSpec learned = layout(PackSkillScreen.SCREEN).text(learnedRole);
    String shown = learned == null || (TextScripts.movable(plain) && resources.metrics().fits(plain, learned.width())) ? words : "1/2";
    return all(List.of(identityLevel(level), label(PackSkillScreen.SCREEN, learnedRole, shown, slot(PackSkillScreen.SCREEN, "icon"))));
  }

  private List<Label> identityLevel(int level) {
    return List.of(new Label(text(GuiMessages.PACK_LEVEL, "level", level), slot(PackSkillScreen.SCREEN, "icon")));
  }

  // The skills list.

  @ParameterizedTest
  @MethodSource("cases")
  void theSkillsListIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    screens.openSkills(player);

    List<Label> labels = new ArrayList<>(label(PackSkillsScreen.SCREEN, "search", text(GuiMessages.PACK_SEARCH),
        slot(PackSkillsScreen.SCREEN, "search")));
    List<Card> cards = layout(PackSkillsScreen.SCREEN).cards();
    labels.add(new Label(text(GuiMessages.PACK_LV, "level", 5), cards.get(0).icon()));
    labels.add(new Label(text(GuiMessages.PACK_LV, "level", 0), cards.get(1).icon()));
    assertComplete(locale, labels);
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aSearchWithoutMatchesIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    prompts.answer = "zzz";
    screens.openSkills(player);
    assertThat(window().click(slot(PackSkillsScreen.SCREEN, "search"), ClickKind.LEFT)).isTrue();

    assertComplete(locale, label(PackSkillsScreen.SCREEN, "empty", text(GuiMessages.PACK_NO_MATCHES), slot(PackSkillsScreen.SCREEN, "search")));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aListWithoutSkillsIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    PlayerView started = ScreenFixtures.player(0, 0L);
    server.player = new PlayerView(started.header(), List.of(), Map.of(), started.preferences(), started.access());
    server.inactive = false;
    screens.openSkills(player);

    assertComplete(locale, all(List.of(
        label(PackSkillsScreen.SCREEN, "search", text(GuiMessages.PACK_SEARCH), slot(PackSkillsScreen.SCREEN, "search")),
        label(PackSkillsScreen.SCREEN, "empty", text(GuiMessages.NO_SKILLS_AVAILABLE), slot(PackSkillsScreen.SCREEN, "search")))));
  }

  // The skill page.

  @ParameterizedTest
  @MethodSource("cases")
  void aMasterworkedSkillPageIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.player = ScreenFixtures.masterwork(ScreenFixtures.player(1, 3L), MasterworkState.MASTERWORKED);
    screens.openSkill(player, AGILITY);

    assertComplete(locale, all(List.of(skillPage(5),
        label(PackSkillScreen.SCREEN, PackSkillScreen.MASTERWORKED, text(MasterworkMessages.MASTERWORKED),
            slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE)),
        label(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE_UNDER, text(GuiMessages.PACK_MUTATE),
            slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE_UNDER)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aSkillPageOfferingMasterworkIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.player = ScreenFixtures.masterwork(ScreenFixtures.player(1, 3L), MasterworkState.AVAILABLE);
    screens.openSkill(player, AGILITY);

    assertComplete(locale, all(List.of(skillPage(5),
        label(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE, text(MasterworkMessages.MASTERWORK), slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE)),
        label(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE_UNDER, text(GuiMessages.PACK_MUTATE),
            slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE_UNDER)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aSkillPageBelowTheMasterworkLevelIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.player = ScreenFixtures.masterwork(ScreenFixtures.player(1, 3L), MasterworkState.LEVEL_TOO_LOW);
    screens.openSkill(player, AGILITY);

    assertComplete(locale, all(List.of(skillPage(5),
        label(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE, text(MasterworkMessages.MASTERWORK), slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aMutatedSkillPageRefusingMasterworkIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.mutateOffered = false;
    server.player = ScreenFixtures.masterwork(ScreenFixtures.player(1, 3L), MasterworkState.MUTATED);
    screens.openSkill(player, AGILITY);

    assertComplete(locale, all(List.of(skillPage(5),
        label(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE, text(MasterworkMessages.MASTERWORK), slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aSkillPageWithAGuideIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.catalog = ScreenFixtures.catalog();
    server.guides = Map.of(AGILITY, guide());
    screens.openSkill(player, AGILITY);

    assertComplete(locale, all(List.of(skillPage(5, "learned.guide"),
        label(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE, text(GuiMessages.PACK_MUTATE), slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aSkillPageOfferingMutateIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.catalog = ScreenFixtures.catalog();
    screens.openSkill(player, AGILITY);

    assertComplete(locale, all(List.of(skillPage(5),
        label(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE, text(GuiMessages.PACK_MUTATE), slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aSkillPageOfferingUnmutateIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.catalog = ScreenFixtures.catalog();
    server.unmutateOffered = true;
    screens.openSkill(player, AGILITY);

    assertComplete(locale, all(List.of(skillPage(5),
        label(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE, text(GuiMessages.PACK_UNMUTATE), slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void anArmedUnmutateIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.catalog = ScreenFixtures.catalog();
    server.unmutateOffered = true;
    screens.openSkill(player, AGILITY);
    assertThat(window().click(slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE), ClickKind.LEFT)).isTrue();

    assertComplete(locale, all(List.of(skillPage(5), label(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE,
        text(GuiMessages.PACK_CONFIRM_UNMUTATE), slot(PackSkillScreen.SCREEN, PackSkillScreen.MUTATE)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void theShelfLeafIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.catalog = ScreenFixtures.catalog();
    server.kept = List.of(new KeptView(AGILITY, "adapt:agility/wall_jump", 1));
    server.tools = List.of(new ToolView(SUPER_JUMP, "adapt:springs", "Springs", ScreenFixtures.JUMP_ICON, 2));
    screens.openSkill(player, AGILITY);
    screens.page(player, Integer.MAX_VALUE);

    assertComplete(locale, all(List.of(identityLevel(5),
        label(PackSkillScreen.SHELF, "kept.heading", text(MutatedMessages.KEPT), layout(PackSkillScreen.SHELF).slots("kept").get(0)),
        label(PackSkillScreen.SHELF, "tools.heading", text(GuiMessages.PACK_TOOLS), layout(PackSkillScreen.SHELF).slots("tools").get(0)))));
  }

  // The adaptation page.

  private static final String LEVELS = PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.LEVELS;
  private static final String RECIPES = PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.RECIPES;
  private static final String SETTINGS = PackAdaptationScreen.SCREEN + "." + PackAdaptationScreen.SETTINGS;

  private List<Label> adaptation(String state, int target) {
    return all(List.of(
        label(LEVELS, "state", state, slot(LEVELS, "icon")),
        label(LEVELS, PackAdaptationScreen.FOOT_COUNT, text(GuiMessages.PACK_LEVEL, "level", PackLabels.roman(target)),
            layout(LEVELS).slots("pips").get(target - 1))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aLearnedAdaptationIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    screens.openAdaptation(player, SUPER_JUMP);

    assertComplete(locale, all(List.of(
        adaptation(AdaptLanguage.text(GuiMessages.PACK_LEVEL_OF, MessageArgs.builder().add(MessageArgument.trusted("level", "I"))
            .add(MessageArgument.trusted("maximum", "III")).build()), 2),
        label(LEVELS, PackAdaptationScreen.LEARN, text(GuiMessages.PACK_LEARN, "level", "II"), slot(LEVELS, PackAdaptationScreen.LEARN)),
        label(LEVELS, PackAdaptationScreen.UNLEARN, text(GuiMessages.PACK_UNLEARN), slot(LEVELS, PackAdaptationScreen.UNLEARN)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void anAdaptationNotLearnedIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.player = ScreenFixtures.player(0, 3L);
    screens.openAdaptation(player, SUPER_JUMP);

    assertComplete(locale, all(List.of(adaptation(text(GuiMessages.PACK_NOT_LEARNED), 1),
        label(LEVELS, PackAdaptationScreen.LEARN, text(GuiMessages.PACK_LEARN, "level", "I"), slot(LEVELS, PackAdaptationScreen.LEARN)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aMaxedAdaptationIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.player = ScreenFixtures.player(3, 3L);
    screens.openAdaptation(player, SUPER_JUMP);

    assertComplete(locale, all(List.of(
        adaptation(AdaptLanguage.text(GuiMessages.PACK_LEVEL_OF, MessageArgs.builder().add(MessageArgument.trusted("level", "III"))
            .add(MessageArgument.trusted("maximum", "III")).build()), 3),
        label(LEVELS, PackAdaptationScreen.UNLEARN, text(GuiMessages.PACK_UNLEARN), slot(LEVELS, PackAdaptationScreen.UNLEARN)))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void anArmedLearnIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.catalog = ScreenFixtures.withMasterwork(ScreenFixtures.catalog(true), 10, 1);
    screens.openAdaptation(player, SUPER_JUMP);
    assertThat(window().click(slot(LEVELS, PackAdaptationScreen.LEARN), ClickKind.LEFT)).isTrue();

    assertComplete(locale, label(LEVELS, PackAdaptationScreen.LEARN, text(GuiMessages.PACK_CONFIRM_LEARN), slot(LEVELS, PackAdaptationScreen.LEARN)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void theRecipesTabIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    screens.openAdaptation(player, SUPER_JUMP);
    screens.tab(player, 1);

    assertComplete(locale, label(RECIPES, PackAdaptationScreen.FOOT_COUNT, text(GuiMessages.PACK_RECIPE_COUNT, "count", 2),
        layout(RECIPES).slots("recipe.pick").get(0)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void theSettingsTabIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    screens.openAdaptation(player, SUPER_JUMP);
    screens.tab(player, 2);

    assertComplete(locale, label(SETTINGS, PackAdaptationScreen.RESET, text(GuiMessages.PACK_RESET), slot(SETTINGS, PackAdaptationScreen.RESET)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void anArmedResetIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    screens.openAdaptation(player, SUPER_JUMP);
    screens.tab(player, 2);
    assertThat(window().click(slot(SETTINGS, PackAdaptationScreen.RESET), ClickKind.LEFT)).isTrue();

    assertComplete(locale, label(SETTINGS, PackAdaptationScreen.RESET, text(GuiMessages.PACK_CONFIRM_RESET),
        slot(SETTINGS, PackAdaptationScreen.RESET)));
  }

  // Mutate.

  private List<Label> picks(int... levels) {
    List<Label> labels = new ArrayList<>();
    List<Card> cards = layout(PackMutateScreen.PICK).cards();
    for (int index = 0; index < levels.length; index++) {
      labels.add(new Label(text(GuiMessages.PACK_LV, "level", levels[index]), cards.get(index).icon()));
    }
    return labels;
  }

  @ParameterizedTest
  @MethodSource("cases")
  void theLeadPickerIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    screens.openMutateLeads(player);

    assertComplete(locale, all(List.of(picks(5),
        label(PackMutateScreen.PICK, "heading", text(MutationMessages.PICK_LEAD), layout(PackMutateScreen.PICK).cards().get(0).icon()))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void thePartnerPickerIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    screens.openMutate(player, AGILITY);

    assertComplete(locale, all(List.of(picks(4, 5),
        label(PackMutateScreen.PICK, "heading", text(MutationMessages.PICK_PARTNER), layout(PackMutateScreen.PICK).cards().get(0).icon()))));
  }

  /** The spread's roles, the mutated skill's name and summary, the seal's label and the warning under it. */
  private List<Label> spread(String seal) {
    String screen = PackMutateScreen.SCREEN;
    String brief = text(MutationMessages.SEAL_SHORT);
    TextSpec warning = layout(screen).text("seal.warning");
    String shown = warning != null && resources.namesWhole(warning, LegacyText.plain(brief)) ? brief : server.words.permanent();
    return all(List.of(
        label(screen, "lead.role", server.words.lead(), slot(screen, "lead")),
        label(screen, "partner.role", server.words.partner(), slot(screen, "partner")),
        label(screen, "result", ScreenFixtures.RESULT, slot(screen, "seal.mark")),
        label(screen, "level", server.summary, slot(screen, "seal.mark")),
        label(screen, "seal.label", seal, slot(screen, "seal.mark")),
        label(screen, "seal.warning", shown, slot(screen, "seal.mark"))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void theSpreadIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    screens.openMutate(player, AGILITY);
    screens.partner(player, AGILITY, "adapt:rift");

    assertComplete(locale, spread(server.words.title()));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void anArmedSealIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    screens.openMutate(player, AGILITY);
    screens.partner(player, AGILITY, "adapt:rift");
    PackSlot mark = slot(PackMutateScreen.SCREEN, "seal.mark");
    if (mark != null) {
      assertThat(window().click(mark, ClickKind.LEFT)).isTrue();
    }

    assertComplete(locale, spread(text(GuiMessages.PACK_CONFIRM_MUTATE)));
  }

  // The guide.

  private static GuideView guide() {
    return new GuideView(AGILITY, List.of(
        new GuideView.Entry("leap", "How to", FEATHER, "Leap far", "", 0, "", List.of(
            new GuideView.Line("Sprint, then jump."),
            new GuideView.Step(1, "Hold feathers.", List.of(FEATHER), BOOTS))),
        new GuideView.Entry("springs", "Items", BOOTS, "Springs", SUPER_JUMP, 1, "Unlocks with Super Jump I", List.of(
            new GuideView.Recipe(new RecipeView(SUPER_JUMP, RecipeView.Kind.SHAPELESS, 1, "", 0, List.of(FEATHER, FEATHER), BOOTS)),
            new GuideView.Row("Fits", List.of(BOOTS, FEATHER))))));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void theGuideIndexIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.guides = Map.of(AGILITY, guide());
    screens.openGuide(player, AGILITY, "");

    assertComplete(locale, label(PackGuideScreen.INDEX, "title", text(GuideMessages.TITLE), slot(PackGuideScreen.INDEX, "icon")));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aGuidePageIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.guides = Map.of(AGILITY, guide());
    screens.openGuide(player, AGILITY, "springs");

    assertComplete(locale, label(PackGuideScreen.SCREEN, "title", "Springs", slot(PackGuideScreen.SCREEN, "icon")));
  }

  // Masterwork.

  /**
   * The masterwork page's title, its section headings and the lines over its action. A heading's leaf depends on the
   * layout, so it is carried by whichever control its leaf shows.
   */
  private List<Label> masterwork(MasterworkState state) {
    String screen = PackGuideScreen.SCREEN;
    PackSlot icon = slot(screen, "icon");
    List<PackSlot> rows = layout(screen).slots(PackGuideScreen.ROWS);
    PackSlot action = rows.isEmpty() ? null : PackGuideScreen.column(rows.get(rows.size() - 1), PackMasterworkScreen.BUTTON_FROM);
    List<Label> labels = new ArrayList<>(label(screen, "title", text(MasterworkMessages.MASTERWORK), icon));
    CatalogIndex catalog = server.catalog;
    boolean owned = state == MasterworkState.MASTERWORKED;
    List<MasterworkPage.Section> sections = MasterworkPage.of(MasterworkGains.of(catalog.skill(AGILITY), catalog.catalog().masterwork(),
        server.player), MasterworkWords.INSTANCE, owned, catalog.catalog().masterwork().requiredLevel());
    for (MasterworkPage.Section section : sections) {
      if (section.kind() != MasterworkPage.Kind.CLOSES && section.kind() != MasterworkPage.Kind.COST) {
        labels.add(new Label(section.heading(), null));
      }
    }
    for (String term : PackMasterworkScreen.terms(sections, !owned)) {
      labels.add(new Label(term, action));
    }
    return labels;
  }

  private void openMasterwork(MasterworkState state) {
    server.catalog = ScreenFixtures.withLeaps(ScreenFixtures.withMasterwork(ScreenFixtures.catalog(), 10, 1));
    server.player = ScreenFixtures.masterwork(ScreenFixtures.player(1, 3L), state);
    screens.openMasterwork(player, AGILITY);
  }

  private PackSlot masterworkAction() {
    List<PackSlot> rows = layout(PackGuideScreen.SCREEN).slots(PackGuideScreen.ROWS);
    return PackGuideScreen.column(rows.get(rows.size() - 1), PackMasterworkScreen.BUTTON_FROM);
  }

  @ParameterizedTest
  @MethodSource("cases")
  void theMasterworkOfferIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    openMasterwork(MasterworkState.AVAILABLE);

    List<Label> labels = masterwork(MasterworkState.AVAILABLE);
    labels.add(new Label(text(MasterworkMessages.MASTERWORK), masterworkAction()));
    assertCompleteOnSomeLeaf(locale, labels);
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aMasterworkBelowItsLevelIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    openMasterwork(MasterworkState.LEVEL_TOO_LOW);

    List<Label> labels = masterwork(MasterworkState.LEVEL_TOO_LOW);
    labels.add(new Label(text(GuiMessages.PACK_LEVEL, "level", 10), masterworkAction()));
    assertCompleteOnSomeLeaf(locale, labels);
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aMasterworkDoneIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    openMasterwork(MasterworkState.MASTERWORKED);

    List<Label> labels = masterwork(MasterworkState.MASTERWORKED);
    labels.add(new Label(text(MasterworkMessages.MASTERWORKED), masterworkAction()));
    assertCompleteOnSomeLeaf(locale, labels);
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aMasterworkUndoIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.unmasterworkOffered = true;
    openMasterwork(MasterworkState.MASTERWORKED);

    List<Label> labels = masterwork(MasterworkState.MASTERWORKED);
    labels.add(new Label(text(GuiMessages.PACK_UNMASTERWORK), masterworkAction()));
    assertCompleteOnSomeLeaf(locale, labels);
  }

  @ParameterizedTest
  @MethodSource("cases")
  void anArmedUndoIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    server.unmasterworkOffered = true;
    openMasterwork(MasterworkState.MASTERWORKED);
    assertThat(window().click(masterworkAction(), ClickKind.LEFT)).isTrue();

    List<Label> labels = masterwork(MasterworkState.MASTERWORKED);
    labels.add(new Label(text(GuiMessages.PACK_CONFIRM_UNMASTERWORK), masterworkAction()));
    assertCompleteOnSomeLeaf(locale, labels);
  }

  // Panel pages: the list and form menus of the server's own menus, with Adapt's words.

  private static MenuButton row(String name, MenuRole role, String section, String value) {
    return new MenuButton(MenuIcon.of(Id.minecraft("paper"), name, List.of()), (MenuClick click) -> { })
        .withMeta(MenuMeta.role(role).withSection(section).withValue(value));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aPanelListIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    String heading = text(GuiMessages.PREFERENCE_RESET);
    String name = text(GuiMessages.PREFERENCE_SERVER_CONTROLLED);
    String value = text(MutationMessages.LEVEL, "level", 3);
    String header = text(GuiMessages.CONFIRM);
    String summary = text(GuiMessages.APPLY_CHANGE);
    ChestMenu menu = ChestMenu.builder(text(GuiMessages.SKILLS), 3).layout(MenuLayout.LIST)
        .set(0, row(header, MenuRole.HEADER, "", summary))
        .set(9, row(name, MenuRole.ENTRY, heading, value))
        .set(10, row(text(GuiMessages.CANCEL), MenuRole.ENTRY, heading, ""))
        .build();
    host.open(player, menu);

    assertComplete(locale, List.of(new Label(header, null), new Label(summary, null), new Label(heading, null), new Label(name, null),
        new Label(value, null), new Label(text(GuiMessages.CANCEL), null)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aPanelListWithoutHeaderIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    String heading = text(GuiMessages.PREFERENCE_RESET);
    String name = text(GuiMessages.PREFERENCE_SERVER_CONTROLLED);
    String value = text(MutationMessages.LEVEL, "level", 3);
    ChestMenu menu = ChestMenu.builder(text(GuiMessages.SKILLS), 2).layout(MenuLayout.LIST)
        .set(0, row(name, MenuRole.ENTRY, heading, value))
        .set(1, row(text(GuiMessages.CANCEL), MenuRole.ENTRY, heading, ""))
        .build();
    host.open(player, menu);

    assertComplete(locale, List.of(new Label(heading, null), new Label(name, null), new Label(value, null),
        new Label(text(GuiMessages.CANCEL), null)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aPanelFormIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    String toggle = text(GuiMessages.PREFERENCE_RESET);
    String choice = text(GuiMessages.PREFERENCE_SERVER_CONTROLLED);
    String value = text(GuiMessages.PACK_ON);
    ChestMenu menu = ChestMenu.builder(text(GuiMessages.PACK_SETTINGS), 2).layout(MenuLayout.FORM)
        .set(1, row(toggle, MenuRole.ENTRY, "", "").withHint(MenuHint.toggle(true)))
        .set(2, row(choice, MenuRole.ENTRY, "", "").withHint(MenuHint.choice(value, List.of(value, text(GuiMessages.PACK_OFF)), null)))
        .build();
    host.open(player, menu);

    assertComplete(locale, List.of(new Label(toggle, null), new Label(choice, null), new Label(value, null)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void anEmptyPanelIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    String empty = text(GuiMessages.NO_SKILLS_AVAILABLE);
    ChestMenu menu = ChestMenu.builder(text(GuiMessages.SKILLS), 1).layout(MenuLayout.LIST)
        .set(4, MenuButton.display(MenuIcon.of(Id.minecraft("paper"), empty, List.of()))).build();
    host.open(player, menu);

    assertComplete(locale, List.of(new Label(empty, null)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aPanelHeaderNamedAsItsMenuIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    String title = text(GuiMessages.PACK_SETTINGS);
    String summary = text(GuiMessages.APPLY_CHANGE);
    String heading = text(GuiMessages.PREFERENCE_RESET);
    String name = text(GuiMessages.PREFERENCE_SERVER_CONTROLLED);
    ChestMenu menu = ChestMenu.builder(title, 2).layout(MenuLayout.LIST)
        .set(0, row(title, MenuRole.HEADER, "", summary))
        .set(9, row(name, MenuRole.ENTRY, heading, ""))
        .build();
    host.open(player, menu);

    assertComplete(locale, List.of(new Label(summary, null), new Label(heading, null), new Label(name, null)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aPanelHeadedByActionsIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    String title = text(GuiMessages.APPLY_CHANGE);
    String name = text(GuiMessages.PREFERENCE_SERVER_CONTROLLED);
    String value = text(GuiMessages.PACK_ON);
    ChestMenu menu = ChestMenu.builder(title, 2).layout(MenuLayout.LIST)
        .set(0, row(text(GuiMessages.CANCEL), MenuRole.ACTION, "", ""))
        .set(1, row(text(GuiMessages.CONFIRM), MenuRole.ACTION, "", ""))
        .set(9, row(name, MenuRole.ENTRY, "", value))
        .build();
    host.open(player, menu);

    assertComplete(locale, List.of(new Label(title, null), new Label(name, null), new Label(value, null)));
  }

  /** Short words as rows, enough to need more than one column. */
  private List<String> shortWords() {
    return List.of(text(GuiMessages.PACK_ON), text(GuiMessages.PACK_OFF), text(GuiMessages.PACK_FREE), text(GuiMessages.PACK_LEARNED),
        text(GuiMessages.PACK_DISABLED), text(GuiMessages.CANCEL), text(GuiMessages.CONFIRM), text(GuiMessages.SKILLS),
        text(GuiMessages.LEVELS), text(GuiMessages.PACK_TOOLS), text(GuiMessages.PACK_SEARCH), text(GuiMessages.PACK_RECIPES));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aPanelInColumnsIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    String heading = text(GuiMessages.PREFERENCE_RESET);
    ChestMenu.Builder builder = ChestMenu.builder(text(GuiMessages.SKILLS), 3).layout(MenuLayout.LIST)
        .set(0, row(text(GuiMessages.CONFIRM), MenuRole.HEADER, "", ""));
    List<Label> labels = new ArrayList<>(List.of(new Label(heading, null)));
    List<String> words = shortWords();
    for (int index = 0; index < words.size(); index++) {
      builder.set(9 + index, row(words.get(index), MenuRole.ENTRY, heading, ""));
      labels.add(new Label(words.get(index), null));
    }
    host.open(player, builder.build());

    assertCompleteOnSomeLeaf(locale, labels, (int ignored) -> nextLeaf());
  }

  @ParameterizedTest
  @MethodSource("cases")
  void aPanelOverSeveralLeavesIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    String first = text(GuiMessages.PREFERENCE_RESET);
    String second = text(GuiMessages.PACK_SETTINGS);
    String name = text(GuiMessages.PREFERENCE_SERVER_CONTROLLED);
    String value = text(MutationMessages.LEVEL, "level", 3);
    ChestMenu.Builder builder = ChestMenu.builder(text(GuiMessages.SKILLS), 6).layout(MenuLayout.LIST)
        .set(0, row(text(GuiMessages.CONFIRM), MenuRole.HEADER, "", text(GuiMessages.APPLY_CHANGE)));
    for (int index = 0; index < 20; index++) {
      builder.set(9 + index, row(name, MenuRole.ENTRY, index < 12 ? first : second, value));
    }
    host.open(player, builder.build());

    assertCompleteOnSomeLeaf(locale, List.of(new Label(first, null), new Label(second, null), new Label(name, null), new Label(value, null)),
        (int ignored) -> nextLeaf());
  }

  /** Clicks the open panel's next-leaf control, wherever the page put it. */
  private void nextLeaf() {
    String next = LegacyText.plain(text(GuiMessages.NEXT));
    for (Map.Entry<Integer, MenuButton> entry : window().menu.buttons().entrySet()) {
      if (next.equals(LegacyText.plain(MarkupPort.current().legacy(String.valueOf(entry.getValue().icon().name()))))) {
        window().click(PackSlot.top(entry.getKey()), ClickKind.LEFT);
        return;
      }
    }
    for (Map.Entry<Integer, MenuButton> entry : window().surface.lower().entrySet()) {
      if (next.equals(LegacyText.plain(MarkupPort.current().legacy(String.valueOf(entry.getValue().icon().name()))))) {
        window().click(PackSlot.lower(entry.getKey()), ClickKind.LEFT);
        return;
      }
    }
  }

  // The ledger: every other server menu, its title on the ribbon, which is on the title line and draws every script.

  @ParameterizedTest
  @MethodSource("cases")
  void everyLedgerIsComplete(String locale, boolean lower) throws IOException {
    speak(locale, lower);
    List<String> titles = List.of(text(MutationMessages.MUTATE), text(MutatedMessages.KEPT), text(GuiMessages.PACK_RECIPES),
        text(GuideMessages.TITLE), text(GuiMessages.PACK_SETTINGS), text(MasterworkMessages.MASTERWORK));
    SoftAssertions softly = new SoftAssertions();
    for (int rows = 1; rows <= ChestMenu.MAX_ROWS; rows++) {
      for (String title : titles) {
        ChestMenu menu = ChestMenu.builder(title, rows).layout(MenuLayout.GRID).breadcrumb(List.of(text(GuiMessages.SKILLS)))
            .set(0, MenuButton.display(MenuIcon.of(Id.minecraft("paper"), text(GuiMessages.CANCEL), List.of()))).build();
        host.open(player, menu);
        String drawn = window().surface.titleText();
        String plain = LegacyText.plain(MarkupPort.current().legacy(title));
        softly.assertThat(cuts(drawn)).as("%s ledger%d cut", locale, rows).isEmpty();
        softly.assertThat(letters(drawn)).as("%s ledger%d draws %s", locale, rows, plain).contains(letters(plain));
      }
    }
    softly.assertAll();
  }
}
