package art.arcane.adapt.engine.gui;

import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.preference.HudLines;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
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
import static org.mockito.Mockito.when;

class PlayerSettingsGuiTest {
  @TempDir
  Path data;

  private final List<ChestMenu> opened = new ArrayList<>();
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    HostMenus menus = mock(HostMenus.class);
    when(menus.open(any(), any())).thenAnswer((InvocationOnMock invocation) -> {
      opened.add(invocation.getArgument(1));
      return mock(MenuSession.class);
    });
    TestPlatform platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Setter", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void thePlayerSettingsAreAPlainFormOfToggles() {
    PlayerSettingsGui.open(player);

    ChestMenu menu = opened.getLast();
    assertThat(menu.layout()).isEqualTo(MenuLayout.FORM);
    assertThat(menu.theme()).isNull();
    List<MenuButton> settings = menu.buttons().values().stream()
        .filter((MenuButton button) -> button.meta().role() == MenuRole.SETTING).toList();
    assertThat(settings).hasSize(5);
    assertThat(settings).allSatisfy((MenuButton button) -> assertThat(button.hint().kind()).isEqualTo(MenuHint.Kind.TOGGLE));
    assertThat(settings).map((MenuButton button) -> C.stripColor(button.icon().name()))
        .contains("Skill XP gains", "Level-up notices", "HUD widgets");
  }

  @Test
  void aPlayerHidesTheirOwnXpLineFromTheSettings() {
    PlayerSettingsGui.open(player);
    ChestMenu menu = opened.getLast();
    int slot = menu.buttons().entrySet().stream()
        .filter((Map.Entry<Integer, MenuButton> entry) -> entry.getValue().icon().name() != null
            && C.stripColor(entry.getValue().icon().name()).equals("Skill XP gains"))
        .map(Map.Entry::getKey).findFirst().orElseThrow();
    assertThat(HudLines.shows(HudLines.Line.XP, player.uuid())).isTrue();

    menu.button(slot).action().click(new MenuClick(player, mock(MenuSession.class), slot, ClickKind.LEFT));

    assertThat(HudLines.shows(HudLines.Line.XP, player.uuid())).isFalse();
    assertThat(HudLines.shows(HudLines.Line.LEVEL, player.uuid())).isTrue();
  }
}
