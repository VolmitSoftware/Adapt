package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A learn or unlearn on an adaptation's chest page shows its result on the next tick, in the same window. */
class LearnPageRefreshTest {
  @TempDir
  Path data;

  private final List<ChestMenu> opened = new ArrayList<>();
  private final List<MenuSession> sessions = new ArrayList<>();
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private Adaptation<?> adaptation;
  private PlayerSkillLine line;

  @BeforeEach
  void start() {
    HostMenus menus = mock(HostMenus.class);
    when(menus.open(any(), any())).thenAnswer((InvocationOnMock invocation) -> {
      opened.add(invocation.getArgument(1));
      MenuSession session = mock(MenuSession.class);
      when(session.isOpen()).thenReturn(true);
      sessions.add(session);
      return session;
    });
    when(menus.current(any())).thenAnswer((InvocationOnMock invocation) -> sessions.isEmpty() ? null : sessions.getLast());
    platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Learner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    line = adapt.join(player).getData().getSkillLine("swords");
    adaptation = adapt.core().getAdaptServer().getSkillRegistry().getSkill("swords").getAdaptations().stream()
        .filter((Adaptation<?> candidate) -> !candidate.isPermanent() && candidate.getRequirements().isEmpty())
        .findFirst().orElseThrow();
    line.setXp(XP.getXpForLevel(30) + 1D);
    line.settleWithoutRewards();
    line.giveKnowledge(10_000L);
    AdaptDebugMode.setActive(player.uuid(), true);
  }

  @AfterEach
  void stop() {
    AdaptDebugMode.setActive(player.uuid(), false);
    adapt.close();
  }

  /** The slot of level {@code level}'s tile: below the header row, named for the level. */
  private int slot(ChestMenu menu, int level) {
    String name = C.stripColor(adaptation.getShortName(level));
    return menu.buttons().entrySet().stream()
        .filter((Map.Entry<Integer, MenuButton> entry) -> entry.getKey() >= ChestMenu.COLUMNS && entry.getValue().icon().name() != null
            && C.stripColor(entry.getValue().icon().name()).equals(name))
        .map(Map.Entry::getKey).findFirst().orElseThrow();
  }

  private MenuButton level(ChestMenu menu, int level) {
    return menu.button(slot(menu, level));
  }

  private void click(int level) {
    ChestMenu menu = opened.getLast();
    menu.button(slot(menu, level)).action().click(new MenuClick(player, sessions.getLast(), slot(menu, level), ClickKind.LEFT));
  }

  @Test
  void aLearnedLevelShowsAsOwnedOnTheNextTickWithoutClosingTheWindow() {
    AdaptationGuiSupport.openGui(adaptation, player, 0);
    platform.scheduler().advance(1);
    MenuSession first = sessions.getLast();
    assertThat(level(opened.getLast(), 1).icon().glint()).isFalse();

    click(1);
    platform.scheduler().advance(1);

    assertThat(line.getAdaptationLevel(adaptation.getId().toString())).isEqualTo(1);
    assertThat(level(opened.getLast(), 1).icon().glint()).as("the page shows level I owned one tick after the click").isTrue();
    verify(first, never()).close();

    click(1);
    platform.scheduler().advance(1);

    assertThat(line.getAdaptationLevel(adaptation.getId().toString())).isZero();
    assertThat(level(opened.getLast(), 1).icon().glint()).isFalse();
  }
}
