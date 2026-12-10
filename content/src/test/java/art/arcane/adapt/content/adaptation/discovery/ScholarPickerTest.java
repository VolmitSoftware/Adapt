package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.ThrowingPresentation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScholarPickerTest {
  private static final String UNITY = DiscoveryUnity.ID.toString();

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
    when(menus.open(any(), any())).thenAnswer(invocation -> {
      opened.add(invocation.getArgument(1));
      return session;
    });
    platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Scholar", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class, SkillStealth.class, SkillAgility.class, SkillSwords.class,
        SkillAxes.class, SkillHunter.class));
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
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void onlyScholarHasAMenuAndItOpensOnceBought() {
    assertThat(discovery.masteryMenu(Scholar.ID)).map(Text::resolve).contains("Choose skills");
    assertThat(discovery.masteryMenu(FieldGuide.ID)).isEmpty();
    assertThat(discovery.openMasteryMenu(player, Scholar.ID)).isFalse();
    assertThat(opened).isEmpty();

    buy();

    assertThat(discovery.openMasteryMenu(player, FieldGuide.ID)).isFalse();
    assertThat(discovery.openMasteryMenu(player, Scholar.ID)).isTrue();
    assertThat(opened).hasSize(1);
  }

  @Test
  void thePickerIsAGridOfEverySkillWithItsIconUnderACountHeader() {
    ChestMenu menu = open();

    assertThat(menu.layout()).isEqualTo(MenuLayout.GRID);
    assertThat(menu.theme()).isEqualTo(SkillDiscovery.ID);
    assertThat(menu.title()).isEqualTo("Scholar");
    MenuButton header = header(menu);
    assertThat(header.icon().name()).isEqualTo("Scholar 0/5");
    assertThat(header.meta().label()).isEqualTo("Scholar");
    assertThat(header.meta().value()).isEqualTo("0/5");
    List<MenuButton> skills = skills(menu);
    assertThat(skills).extracting((MenuButton button) -> button.icon().name())
        .containsExactly(name("agility"), name("axes"), name("discovery"), name("hunter"), name("stealth"), name("swords"));
    Skill<?> stealth = adapt.core().getAdaptServer().getSkillRegistry().getSkill("stealth");
    assertThat(skills.get(4).icon().type()).isEqualTo(stealth.getIcon().item());
    assertThat(skills).allSatisfy((MenuButton button) -> {
      assertThat(button.meta().role()).isEqualTo(MenuRole.SETTING);
      assertThat(button.hint()).isEqualTo(MenuHint.toggle(false));
      assertThat(button.meta().actions()).containsEntry(ClickKind.LEFT, "Skip");
    });
  }

  @Test
  void aClickTogglesASkillInAndOutAndSavesIt() {
    open();

    click("stealth");

    assertThat(profile.getData().getPreferences().get(UNITY, "scholar-skip-1")).isEqualTo("STEALTH");
    ChestMenu shown = last();
    MenuButton stealth = skill(shown, "stealth");
    assertThat(stealth.hint()).isEqualTo(MenuHint.toggle(true));
    assertThat(stealth.icon().glint()).isTrue();
    assertThat(stealth.icon().lore()).containsExactly("Skipped");
    assertThat(stealth.meta().value()).isEqualTo("Skipped");
    assertThat(stealth.meta().actions()).containsEntry(ClickKind.LEFT, "Feed");
    assertThat(header(shown).icon().name()).isEqualTo("Scholar 1/5");
    assertThat(header(shown).meta().value()).isEqualTo("1/5");

    click("stealth");

    assertThat(profile.getData().getPreferences().get(UNITY, "scholar-skip-1")).isNull();
    assertThat(skill(last(), "stealth").hint()).isEqualTo(MenuHint.toggle(false));
    assertThat(skill(last(), "stealth").icon().glint()).isFalse();
    assertThat(skill(last(), "stealth").icon().lore()).isEmpty();
    assertThat(header(last()).icon().name()).isEqualTo("Scholar 0/5");
    assertThat(header(last()).meta().value()).isEqualTo("0/5");
  }

  @Test
  void theSixthPickIsRefusedWithAFullStateAndNoChat() {
    open();
    for (String skill : List.of("agility", "axes", "discovery", "hunter", "stealth")) {
      click(skill);
    }
    ChestMenu full = last();
    assertThat(header(full).icon().name()).isEqualTo("Scholar 5/5");
    assertThat(header(full).meta().value()).isEqualTo("5/5");
    assertThat(skill(full, "swords").icon().lore()).containsExactly("Full");
    assertThat(skill(full, "swords").icon().glint()).isFalse();
    assertThat(skill(full, "swords").meta().value()).isEqualTo("Full");
    assertThat(skill(full, "swords").meta().role()).isEqualTo(MenuRole.INFO);

    click("swords");

    List<String> picks = List.of("AGILITY", "AXES", "DISCOVERY", "HUNTER", "STEALTH");
    for (int index = 0; index < picks.size(); index++) {
      assertThat(profile.getData().getPreferences().get(UNITY, "scholar-skip-" + (index + 1))).isEqualTo(picks.get(index));
    }
    assertThat(header(last()).icon().name()).isEqualTo("Scholar 5/5");
    assertThat(skill(last(), "swords").hint()).isEqualTo(MenuHint.toggle(false));
    assertThat(player.heardSounds()).contains(Sounds.BLOCK_NOTE_BLOCK_BASS);
    assertThat(player.messages()).isEmpty();
    assertThat(player.actionBars()).isEmpty();

    click("stealth");

    assertThat(header(last()).icon().name()).isEqualTo("Scholar 4/5");
    assertThat(header(last()).meta().value()).isEqualTo("4/5");
    assertThat(skill(last(), "swords").icon().lore()).isEmpty();
    assertThat(skill(last(), "swords").meta().value()).isEmpty();
    assertThat(skill(last(), "swords").meta().role()).isEqualTo(MenuRole.SETTING);
  }

  @Test
  void aClickSoundThatFailsStillSavesThePickAndRedrawsThePicker() {
    open();
    RuntimeException failure = ThrowingPresentation.on(player);

    click("stealth");

    assertThat(profile.getData().getPreferences().get(UNITY, "scholar-skip-1")).isEqualTo("STEALTH");
    assertThat(skill(last(), "stealth").hint()).isEqualTo(MenuHint.toggle(true));
    assertThat(header(last()).meta().value()).isEqualTo("1/5");
    assertThat(platform.log().errors()).contains(failure);
  }

  @Test
  void choicesSavedBeforeThePickerShowAsChosenAndAFreedSlotIsReused() {
    profile.getData().getPreferences().set(UNITY, "scholar-skip-2", "AGILITY");
    profile.getData().getPreferences().set(UNITY, "scholar-skip-4", "NONE");

    ChestMenu menu = open();

    assertThat(skill(menu, "agility").hint()).isEqualTo(MenuHint.toggle(true));
    assertThat(header(menu).meta().value()).isEqualTo("1/5");

    click("swords");

    assertThat(profile.getData().getPreferences().get(UNITY, "scholar-skip-1")).isEqualTo("SWORDS");
    assertThat(profile.getData().getPreferences().get(UNITY, "scholar-skip-2")).isEqualTo("AGILITY");
  }

  @Test
  void unityNeverFeedsAPickedSkill() {
    open();
    click("stealth");
    DiscoveryUnity unity = unity();
    profile.getData().getSkillLine("discovery").setAdaptation(unity, 3);
    PlayerSkillLine stealth = profile.getData().getSkillLine("stealth");
    PlayerSkillLine agility = profile.getData().getSkillLine("agility");
    double stealthBefore = stealth.getXp();
    double agilityBefore = agility.getXp();

    for (int orb = 0; orb < 8; orb++) {
      adapt.post(new PlayerExpChangeEvent(player, 3));
      platform.scheduler().advance(2);
    }
    stealth.flushXpPool(null);
    agility.flushXpPool(null);

    assertThat(stealth.getXp()).isEqualTo(stealthBefore);
    assertThat(agility.getXp()).isGreaterThan(agilityBefore);
  }

  @Test
  void unityKeepsNoScholarPreferences() {
    assertThat(unity().getPlayerPreferences()).extracting((PlayerPreference<?> preference) -> preference.id())
        .noneMatch((String id) -> id.startsWith("scholar"));
  }

  private DiscoveryUnity unity() {
    return discovery.getAdaptations().stream().filter(DiscoveryUnity.class::isInstance).map(DiscoveryUnity.class::cast)
        .findFirst().orElseThrow();
  }

  private void buy() {
    assertThat(Masteries.buy(profile.getData(), discovery, Masteries.group(discovery, Scholar.ID)))
        .isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private ChestMenu open() {
    buy();
    assertThat(discovery.openMasteryMenu(player, Scholar.ID)).isTrue();
    when(session.menu()).thenAnswer(invocation -> last());
    when(session.isOpen()).thenReturn(true);
    doAnswer(invocation -> {
      opened.add(invocation.getArgument(0));
      return null;
    }).when(session).update(any());
    return last();
  }

  private ChestMenu last() {
    return opened.get(opened.size() - 1);
  }

  private void click(String skillId) {
    ChestMenu menu = last();
    int slot = slot(menu, skillId);
    menu.button(slot).action().click(new MenuClick(player, session, slot, ClickKind.LEFT));
  }

  private static MenuButton header(ChestMenu menu) {
    return menu.buttons().values().stream().filter((MenuButton button) -> button.meta().role() == MenuRole.HEADER)
        .findFirst().orElseThrow();
  }

  private static List<MenuButton> skills(ChestMenu menu) {
    return menu.buttons().values().stream().filter((MenuButton button) -> button.meta().role() != MenuRole.HEADER)
        .toList();
  }

  private MenuButton skill(ChestMenu menu, String skillId) {
    return menu.button(slot(menu, skillId));
  }

  private String name(String skillId) {
    return adapt.core().getAdaptServer().getSkillRegistry().getSkill(skillId).getDisplayName();
  }

  private int slot(ChestMenu menu, String skillId) {
    String name = name(skillId);
    Optional<Map.Entry<Integer, MenuButton>> found = menu.buttons().entrySet().stream()
        .filter((Map.Entry<Integer, MenuButton> entry) -> entry.getValue().meta().role() != MenuRole.HEADER
            && name.equals(entry.getValue().icon().name()))
        .findFirst();
    return found.orElseThrow().getKey();
  }
}
