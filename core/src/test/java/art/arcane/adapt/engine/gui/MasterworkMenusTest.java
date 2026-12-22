package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.masterwork.MasterworkNotice;
import art.arcane.adapt.engine.mutation.PairKeys;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.notification.AdvancementNotification;
import art.arcane.adapt.engine.adaptation.AdaptationLearningTransaction;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.skill.UsePermissions;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import art.arcane.volmlib.util.format.Form;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.engine.masterwork.MasterworkSummary;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.platform.menu.MenuLayout;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class MasterworkMenusTest {
  private static final Id TEMPLATE = Id.minecraft("netherite_upgrade_smithing_template");

  @TempDir
  Path data;

  private final Menus menus = new Menus();
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private int required;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class, SkillStealth.class, SkillAxes.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    required = AdaptConfig.get().getMutations().getRequiredSkillLevel();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedSkillsTileGlintsUnderItsMasterworkNameWithThePerk() {
    level("swords", required);
    level("stealth", 3);
    masterwork("swords");

    SkillsGui.open(player);
    settle();

    MenuButton swords = tile(SkillHost.of(skill("swords")).masterworkTitle());
    assertThat(swords.icon().name()).isEqualTo(SkillHost.of(skill("swords")).masterworkDisplayName(0));
    assertThat(swords.icon().glint()).isTrue();
    assertThat(joined(swords)).contains(SkillHost.MASTERWORK_EMBLEM + " " + C.stripColor(SkillHost.of(skill("swords")).masterworkPerk()));
    assertThat(tile("Stealth").icon().glint()).isFalse();
  }

  @Test
  void aStartedSkillsTileShowsItsLevelAgainstTheMasterworkLevel() {
    level("stealth", 3);
    level("swords", required);

    SkillsGui.open(player);
    settle();

    assertThat(stripped(tile("Stealth"))).contains(SkillHost.MASTERWORK_EMBLEM + " Masterwork 3/" + required);
    assertThat(stripped(tile("Swords"))).contains(SkillHost.MASTERWORK_EMBLEM + " Masterwork ready");
  }

  @Test
  void theMasterworkButtonIsInvitingAtTheLevelAndShowsTheMissingLevelBefore() {
    level("swords", required);
    open("swords");
    MenuButton ready = menus.menu.button(MasterworkGui.COLUMN);
    assertThat(C.stripColor(ready.icon().name())).isEqualTo("Masterwork");
    assertThat(ready.icon().glint()).isTrue();
    assertThat(ready.clickable()).isTrue();
    assertThat(joined(ready)).isEqualTo(C.stripColor(SkillHost.of(skill("swords")).masterworkPerk())
        + " Adaptations +1 Masterwork or mutate, never both. Permanent.");

    level("stealth", 3);
    open("stealth");
    MenuButton blocked = menus.menu.button(MasterworkGui.COLUMN);
    assertThat(blocked.icon().glint()).isFalse();
    assertThat(joined(blocked)).endsWith("Needs level " + required + " Masterwork or mutate, never both. Permanent.");

    click(MasterworkGui.COLUMN);

    MenuButton action = tile("Masterwork");
    assertThat(action.clickable()).isFalse();
    assertThat(stripped(action)).containsExactly("Needs level " + required);
  }

  @Test
  void aMutatedSkillShowsMasterworkBlockedByTheMutation() {
    level("swords", required);
    level("stealth", required);
    SkillMutations.mutate(profile.getData(), skill("swords"), skill("stealth"), "Smith");

    ComponentHost.of(registry.getMutatedSkill(PairKeys.parse("swords+stealth"))).openGui(player);
    settle();

    MenuButton blocked = menus.menu.button(MasterworkGui.COLUMN);
    assertThat(blocked.clickable()).isFalse();
    assertThat(blocked.icon().lore()).map(C::stripColor).last().isEqualTo("Closed by mutation");
  }

  @Test
  void aMasterworkedSkillsPageShowsTheDoneMarkWithThePerk() {
    level("swords", required);
    masterwork("swords");
    open("swords");

    MenuButton done = menus.menu.button(MasterworkGui.COLUMN);
    assertThat(C.stripColor(done.icon().name())).isEqualTo(SkillHost.MASTERWORK_EMBLEM + " Masterworked");
    assertThat(done.icon().glint()).isTrue();
  }

  @Test
  void aMasterworkedSkillsBonusesPageShowsWhatItGaveAndOffersNoUndoOutsideDebugMode() {
    level("swords", required);
    Adaptation<?> learned = skill("swords").getAdaptations().getFirst();
    profile.getData().getSkillLine("swords").setAdaptation(learned, 1);
    masterwork("swords");
    open("swords");

    click(MasterworkGui.COLUMN);

    assertThat(names()).contains(SkillHost.MASTERWORK_EMBLEM + " Masterworked").doesNotContain("Undo masterwork");
    assertThat(stripped(seek(C.stripColor(learned.getDisplayName())))).first().asString().startsWith("II  (I +1)");
  }

  @Test
  void inDebugModeTheBonusesPageUndoesTheMasterworkOnTheSecondClick() {
    level("swords", required);
    masterwork("swords");
    AdaptDebugMode.setActive(player.uuid(), true);
    try {
      MasterworkBonuses.open(player, skill("swords"));
      settle();

      click(slotOf("Undo masterwork"));
      assertThat(profile.getData().isMasterworked(Id.adapt("swords"))).isTrue();
      click(slotOf("Confirm undo"));

      assertThat(profile.getData().isMasterworked(Id.adapt("swords"))).isFalse();
      assertThat(names()).contains("Masterwork").doesNotContain("Undo masterwork");
      assertThat(player.messages()).isEmpty();
    } finally {
      AdaptDebugMode.setActive(player.uuid(), false);
    }
  }

  @Test
  void theBonusesPageListsEverySectionWithAdaptationsThatGainNothingMarked() {
    level("swords", required);
    List<Adaptation<?>> adaptations = new ArrayList<>(skill("swords").getAdaptations());
    Adaptation<?> raised = adaptations.stream().filter((Adaptation<?> a) -> a.getMaxLevel() > 1).findFirst().orElseThrow();
    profile.getData().getSkillLine("swords").setAdaptation(raised, 1);
    MasterworkGains gains = MasterworkSummary.of(skill("swords"), profile.getData());
    MasterworkBonuses.open(player, skill("swords"));
    settle();

    assertThat(menus.menu.layout()).isEqualTo(MenuLayout.LIST);
    assertThat(names()).contains("Perk", gains.perkName());
    assertThat(stripped(tile("Masterwork"))).containsExactly("Skill level 15", "Knowledge 0", "Can never be mutated", "This cannot be undone");
    seek("Adaptations +1");
    MenuButton row = seek(C.stripColor(raised.getDisplayName()));
    assertThat(stripped(row)).first().asString().startsWith("I \u00bb II");
    for (MasterworkGains.Row still : gains.rows()) {
      if (still.to() > 0 && !still.gains()) {
        assertThat(stripped(seek(C.stripColor(still.name())))).containsExactly("No change");
      }
    }
  }

  @Test
  void theButtonOpensTheSkillsRitualAndOneClickMasterworks() {
    level("swords", required);
    open("swords");

    click(MasterworkGui.COLUMN);
    click(slotOf("Masterwork"));

    assertThat(menus.menu.theme()).isEqualTo(Id.adapt("swords"));
    assertThat(C.stripColor(menus.menu.title())).isEqualTo(C.stripColor(SkillHost.of(skill("swords")).masterworkDisplayName(0)));
    assertThat(menus.menu.button(ChestMenu.slot(1, 0)).icon().type()).isEqualTo(Id.minecraft("white_stained_glass_pane"));
    assertThat(menus.menu.button(ChestMenu.slot(1, 1)).icon().type()).isEqualTo(Id.minecraft("iron_sword"));
    assertThat(menus.menu.button(ChestMenu.slot(4, 1)).icon().type()).isEqualTo(Id.minecraft("light_gray_stained_glass_pane"));
    assertThat(menus.menu.button(ChestMenu.slot(4, 1)).meta().role()).isEqualTo(MenuRole.DECORATION);
    MenuButton confirm = menus.menu.button(MasterworkRitual.CONFIRM_SLOT);
    assertThat(confirm.icon().type()).isEqualTo(TEMPLATE);
    assertThat(joined(confirm)).isEqualTo(C.stripColor(SkillHost.of(skill("swords")).masterworkPerk())
        + " Adaptations +1 Skill level 15 Knowledge 0 Can never be mutated This cannot be undone");
    assertThat(profile.getData().isMasterworked(Id.adapt("swords"))).isFalse();

    click(MasterworkRitual.CONFIRM_SLOT);

    assertThat(profile.getData().isMasterworked(Id.adapt("swords"))).isTrue();
    assertThat(player.messages()).isEmpty();
    assertThat(menus.session == null || !menus.session.isOpen()).as("no menu hides the masterwork's title and ceremony").isTrue();
  }

  @Test
  void theRitualSaysWhatThisPlayerGets() {
    level("swords", required);
    Adaptation<?> learned = skill("swords").getAdaptations().getFirst();
    profile.getData().getSkillLine("swords").setAdaptation(learned, 1);
    MasterworkRitual.open(player, skill("swords"));
    settle();

    MenuButton perk = menus.menu.button(ChestMenu.slot(1, MasterworkRitual.PERK_COLUMN));
    assertThat(C.stripColor(perk.icon().name())).isEqualTo("Perk");
    assertThat(joined(perk)).isEqualTo(C.stripColor(SkillHost.of(skill("swords")).masterworkPerk()));
    MenuButton levels = menus.menu.button(ChestMenu.slot(1, MasterworkRitual.LEVELS_COLUMN));
    assertThat(C.stripColor(levels.icon().name())).isEqualTo("Adaptations +1");
    assertThat(stripped(levels)).containsExactly(C.stripColor(learned.getDisplayName()) + " I \u00bb II");
    assertThat(C.stripColor(menus.menu.button(ChestMenu.slot(1, MasterworkRitual.MUTATION_COLUMN)).icon().name())).isEqualTo("Can never be mutated");
    assertThat(C.stripColor(menus.menu.button(ChestMenu.slot(1, MasterworkRitual.PERMANENT_COLUMN)).icon().name()))
        .isEqualTo("This cannot be undone");
    MenuButton first = tile(C.stripColor(learned.getDisplayName()));
    assertThat(stripped(first)).first().isEqualTo("I \u00bb II");
    assertThat(first.clickable()).isFalse();
  }

  @Test
  void aRefusedMasterworkIsToldOnTheActionBarAndNotInChat() {
    level("swords", required);
    MasterworkRitual.open(player, skill("swords"));
    settle();
    masterwork("swords");

    click(MasterworkRitual.CONFIRM_SLOT);

    assertThat(player.messages()).isEmpty();
    assertThat(player.actionBars()).map(C::stripColor).anySatisfy((String line) -> assertThat(line).contains("already"));
    assertThat(menus.session.isOpen()).isTrue();
    assertThat(C.stripColor(menus.menu.title())).as("the skill's page is back")
        .isNotEqualTo(C.stripColor(SkillHost.of(skill("swords")).masterworkDisplayName(0)));
  }

  @Test
  void eachRitualWearsItsOwnSkillsColours() {
    level("stealth", required);
    MasterworkRitual.open(player, skill("stealth"));
    settle();

    assertThat(menus.menu.theme()).isEqualTo(Id.adapt("stealth"));
    assertThat(menus.menu.button(ChestMenu.slot(4, 1)).icon().type()).isEqualTo(Id.minecraft("black_stained_glass_pane"));
  }

  @Test
  void anAdaptationShowsItsMasterworkBonusApartFromItsLevel() {
    level("swords", required);
    Adaptation<?> adaptation = skill("swords").getAdaptations().getFirst();
    profile.getData().getSkillLine("swords").setAdaptation(adaptation, 1);

    assertThat(C.stripColor(MasterworkGui.levelLine(adaptation, profile.getData(), 1))).isEqualTo("Level I of "
        + Form.toRoman(adaptation.getMaxLevel()));
    masterwork("swords");
    assertThat(C.stripColor(MasterworkGui.levelLine(adaptation, profile.getData(), 1))).isEqualTo("Level I of "
        + Form.toRoman(adaptation.getMaxLevel()) + " +I");
    assertThat(C.stripColor(MasterworkGui.levelLine(adaptation, profile.getData(), 0))).isEqualTo("Not learned");
  }

  @Test
  void theToastNamesTheMasterworkedSkillWithItsPerk() {
    Skill<?> swords = skill("swords");
    AdvancementNotification toast = MasterworkNotice.toast(swords);

    assertThat(toast.getIcon()).isEqualTo(TEMPLATE);
    assertThat(toast.getFrameType()).isEqualTo(AdvancementFrame.GOAL);
    assertThat(toast.getSkill()).isEqualTo(SkillHost.lineKey(swords));
    assertThat(C.stripColor(toast.getTitle())).isEqualTo(SkillHost.of(swords).masterworkTitle() + " " + SkillHost.MASTERWORK_EMBLEM);
    assertThat(C.stripColor(toast.getDescription())).isEqualTo(C.stripColor(SkillHost.of(swords).masterworkPerk()));
  }

  @Test
  void theMasterworkListGivesEachSkillItsState() {
    level("swords", required);
    level("stealth", 3);
    level("axes", required);
    masterwork("axes");

    List<String> lines = MasterworkGui.listLines(List.of(skill("swords"), skill("stealth"), skill("axes")), profile.getData())
        .stream().map(C::stripColor).toList();

    assertThat(lines).containsExactly(
        "Masterwork",
        C.stripColor(skill("swords").getDisplayName()) + " " + SkillHost.MASTERWORK_EMBLEM + " Masterwork ready",
        C.stripColor(skill("stealth").getDisplayName()) + " " + SkillHost.MASTERWORK_EMBLEM + " Masterwork 3/" + required,
        C.stripColor(SkillHost.of(skill("axes")).masterworkDisplayName(0)) + " "
            + C.stripColor(SkillHost.of(skill("axes")).masterworkPerk()));
  }

  @Test
  void thePageListsEachMasteryLockedWithItsJointEffectOverItsMembersBeforeTheMasterwork() {
    level("swords", required);
    MasterworkBonuses.open(player, skill("swords"));
    settle();

    MenuButton mastery = seek("Venomed Edge");
    assertThat(joined(mastery)).contains("Locked \u00b7 20 knowledge", "poisoned and bleeding");
    assertThat(mastery.clickable()).isFalse();
    assertThat(names()).contains("Masteries", "Poisoned Blade", "Bloody Blade", "Hamstring");
  }

  @Test
  void everyIconOnTheMasterworkPageIsAnItemOnEverySupportedVersion() {
    level("swords", required);
    MasterworkBonuses.open(player, skill("swords"));
    settle();

    Set<Id> icons = new LinkedHashSet<>();
    String next = C.stripColor(AdaptLanguage.text(GuiMessages.NEXT));
    for (int turns = 0; turns < 8; turns++) {
      for (MenuButton button : menus.menu.buttons().values()) {
        if (button.icon().type().isMinecraft()) {
          icons.add(button.icon().type());
        }
      }
      Optional<MenuButton> more = menus.menu.buttons().values().stream()
          .filter((MenuButton button) -> button.icon().name() != null && C.stripColor(button.icon().name()).equals(next)).findFirst();
      if (more.isEmpty() || !more.get().clickable()) {
        break;
      }
      click(slotOf(next));
    }

    assertThat(icons).contains(Id.minecraft("iron_chain"));
    for (FakeGameContent game : List.of(FakeGameContent.v1_20_1(), FakeGameContent.v1_21_1(), FakeGameContent.v26_1_2(),
        FakeGameContent.v26_3(), FakeGameContent.v26_4())) {
      assertThat(icons).allSatisfy((Id icon) -> assertThat(game.exists(RegistryKind.ITEM, icon)).as(icon + " on " + game.version()).isTrue());
    }
  }

  @Test
  void aMasterworkedPlayerBuysAMasteryFromItsTileAndTheCapstoneAfterEveryMastery() {
    PlayerSkillLine line = level("swords", required);
    masterwork("swords");
    line.setKnowledge(90L);
    MasterworkBonuses.open(player, skill("swords"));
    settle();
    assertThat(seek("Parry", "Needs every Mastery").clickable()).isFalse();

    for (String name : List.of("Venomed Edge", "Bladedance", "Single Combat")) {
      MasterworkBonuses.open(player, skill("swords"));
      settle();
      MenuButton tile = seek(name, "20 knowledge");
      tile.action().click(new MenuClick(player, menus.session, 0, ClickKind.LEFT));
      settle();
    }
    assertThat(line.getKnowledge()).isEqualTo(30L);
    MasterworkBonuses.open(player, skill("swords"));
    settle();
    seek("Venomed Edge", "Owned");
    seek("Parry", "30 knowledge").action().click(new MenuClick(player, menus.session, 0, ClickKind.LEFT));
    settle();

    assertThat(line.getKnowledge()).isZero();
    assertThat(profile.getData().hasCapstone(Id.adapt("swords"))).isTrue();
  }

  @Test
  void withoutTheMasterworkPermissionTheBonusesPageBuysNoMastery() {
    PlayerSkillLine line = level("swords", required);
    masterwork("swords");
    line.setKnowledge(90L);
    player.deny(MasterworkGui.PERMISSION);

    MasterworkBonuses.open(player, skill("swords"));
    settle();
    seek("Venomed Edge", "20 knowledge").action().click(new MenuClick(player, menus.session, 0, ClickKind.LEFT));
    settle();

    assertThat(line.getKnowledge()).isEqualTo(90L);
    MasterworkBonuses.open(player, skill("swords"));
    settle();
    seek("Venomed Edge", "20 knowledge");
  }

  @Test
  void withoutTheSkillsUsePermissionTheBonusesPageBuysNoMastery() {
    PlayerSkillLine line = level("swords", required);
    masterwork("swords");
    line.setKnowledge(90L);
    player.setOp(false);
    player.grant(MasterworkGui.PERMISSION);
    player.deny(UsePermissions.useNode(Id.adapt("swords")));

    MasterworkBonuses.open(player, skill("swords"));
    settle();
    seek("Venomed Edge", "20 knowledge").action().click(new MenuClick(player, menus.session, 0, ClickKind.LEFT));
    settle();

    assertThat(line.getKnowledge()).isEqualTo(90L);
  }

  @Test
  void aBonusesRowOpensItsAdaptation() {
    level("swords", required);
    Adaptation<?> raised = skill("swords").getAdaptations().stream().filter((Adaptation<?> a) -> a.getMaxLevel() > 1).findFirst().orElseThrow();
    profile.getData().getSkillLine("swords").setAdaptation(raised, 1);
    masterwork("swords");
    MasterworkBonuses.open(player, skill("swords"));
    settle();

    MenuButton row = seek(C.stripColor(raised.getDisplayName()));
    assertThat(row.clickable()).isTrue();
    row.action().click(new MenuClick(player, menus.session, 0, ClickKind.LEFT));
    settle();

    assertThat(C.stripColor(menus.menu.title())).contains(C.stripColor(raised.getDisplayName()));
  }

  @Test
  void aMasterworkedSkillsTreeStillOpensLearnsAndUnlearns() {
    PlayerSkillLine line = level("swords", required);
    line.setKnowledge(500L);
    Adaptation<?> raised = skill("swords").getAdaptations().stream().filter((Adaptation<?> a) -> a.getMaxLevel() > 2).findFirst().orElseThrow();
    String id = raised.getId().toString();
    line.setAdaptation(raised, 1);
    masterwork("swords");

    open("swords");
    MenuButton tile = tile(C.stripColor(raised.getShortName(1)));
    assertThat(tile.clickable()).isTrue();
    tile.action().click(new MenuClick(player, menus.session, 0, ClickKind.LEFT));
    settle();
    assertThat(C.stripColor(menus.menu.title())).contains(C.stripColor(raised.getDisplayName()));

    assertThat(AdaptationLearningTransaction.learn(raised, player, 2, false)).isEqualTo(AdaptationLearningTransaction.Result.LEARNED);
    assertThat(line.getAdaptationLevel(id)).isEqualTo(2);
    assertThat(AdaptationLearningTransaction.unlearn(raised, player, 1, false)).isEqualTo(AdaptationLearningTransaction.Result.UNLEARNED);
    assertThat(line.getAdaptationLevel(id)).isEqualTo(1);
    assertThat(profile.getData().isMasterworked(Id.adapt("swords"))).isTrue();
  }

  private MenuButton tile(String name) {
    return menus.menu.buttons().values().stream()
        .filter((MenuButton button) -> button.icon().name() != null && C.stripColor(button.icon().name()).contains(name))
        .findFirst().orElseThrow();
  }

  /** The first tile named {@code name} on the open page or a later one. */
  private MenuButton seek(String name) {
    return seek(name, "");
  }

  /** The first tile named {@code name} whose lines hold {@code line}, on the open page or a later one. */
  private MenuButton seek(String name, String line) {
    String next = C.stripColor(AdaptLanguage.text(GuiMessages.NEXT));
    for (int turns = 0; turns < 8; turns++) {
      Optional<MenuButton> found = menus.menu.buttons().values().stream()
          .filter((MenuButton button) -> button.icon().name() != null && C.stripColor(button.icon().name()).contains(name)
              && joined(button).contains(line)).findFirst();
      if (found.isPresent()) {
        return found.get();
      }
      click(slotOf(next));
    }
    throw new AssertionError("No tile " + name);
  }

  private List<String> names() {
    return menus.menu.buttons().values().stream().filter((MenuButton button) -> button.icon().name() != null)
        .map((MenuButton button) -> C.stripColor(button.icon().name())).toList();
  }

  private int slotOf(String name) {
    return menus.menu.buttons().entrySet().stream()
        .filter((Map.Entry<Integer, MenuButton> entry) -> entry.getValue().icon().name() != null
            && C.stripColor(entry.getValue().icon().name()).equals(name))
        .map(Map.Entry::getKey).findFirst().orElseThrow();
  }

  private static List<String> stripped(MenuButton button) {
    return button.icon().lore().stream().map(C::stripColor).toList();
  }

  private static String joined(MenuButton button) {
    return String.join(" ", stripped(button));
  }

  private void open(String skill) {
    ComponentHost.of(skill(skill)).openGui(player);
    settle();
  }

  private void masterwork(String skill) {
    PlayerApi.directory().require(player).masterwork(Id.adapt(skill));
  }

  private void click(int slot) {
    MenuButton button = menus.menu.button(slot);
    assertThat(button).as("button at %s", slot).isNotNull();
    assertThat(button.clickable()).as("clickable at %s", slot).isTrue();
    button.action().click(new MenuClick(player, menus.session, slot, ClickKind.LEFT));
    settle();
  }

  private void settle() {
    platform.scheduler().advance(1);
  }

  private Skill<?> skill(String name) {
    return registry.getSkill(name);
  }

  private PlayerSkillLine level(String skill, int level) {
    PlayerSkillLine line = profile.getData().getSkillLine(skill);
    line.setXp(XP.getXpForLevel(level) + 1D);
    line.settleWithoutRewards();
    return line;
  }

  private static final class Menus implements HostMenus {
    private volatile ChestMenu menu;
    private volatile Session session;

    @Override
    public MenuSession open(PlayerRef viewer, ChestMenu opened) {
      menu = opened;
      session = new Session(viewer, opened);
      return session;
    }

    @Override
    public MenuSession current(PlayerRef viewer) {
      return session;
    }

    @Override
    public void closeAll() {
      session = null;
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
      return null;
    }

    @Override
    public StorageView currentStorage(PlayerRef viewer) {
      return null;
    }

    private final class Session implements MenuSession {
      private final PlayerRef viewer;
      private ChestMenu shown;
      private boolean open = true;

      private Session(PlayerRef viewer, ChestMenu shown) {
        this.viewer = viewer;
        this.shown = shown;
      }

      @Override
      public PlayerRef viewer() {
        return viewer;
      }

      @Override
      public ChestMenu menu() {
        return shown;
      }

      @Override
      public boolean isOpen() {
        return open && session == this;
      }

      @Override
      public void update(ChestMenu updated) {
        shown = updated;
        menu = updated;
      }

      @Override
      public void close() {
        open = false;
      }
    }
  }
}
