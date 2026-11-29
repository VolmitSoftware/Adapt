package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuSkin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class GolemConfirmTest extends AdaptTestBase {
  private MockedConstruction<GolemWindow> windows;
  private MockedStatic<GolemTheme> themes;
  private MockedStatic<AdaptApi> scheduling;
  private PlayerRef player;

  @BeforeEach
  void setUp() {
    player = mock(PlayerRef.class);
    AdaptScheduler adaptScheduler = mock(AdaptScheduler.class);
    when(adaptScheduler.isTickThread()).thenReturn(true);
    scheduling = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    scheduling.when(AdaptApi::scheduler).thenReturn(adaptScheduler);
    themes = mockStatic(GolemTheme.class, invocation -> "element".equals(invocation.getMethod().getName())
        ? new GolemElement(invocation.getArgument(0))
        : null);
    windows = mockConstruction(GolemWindow.class);
  }

  @AfterEach
  void tearDown() {
    windows.close();
    themes.close();
    scheduling.close();
  }

  @Test
  void theConfirmationDrawsTheQuestionAndLabelsBothAnswers() {
    GolemConfirm.open(player, "Release", "Release this golem?", () -> {
    }, () -> {
    });
    GolemWindow window = windows.constructed().getFirst();

    MenuSkin skin = MenuReplay.skin(window);

    assertThat(skin.id()).isEqualTo(GolemConfirm.SKIN);
    assertThat(MenuReplay.cell(window, 0, 0)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.NONE));
    assertThat(MenuReplay.cell(window, GolemConfirm.YES_SLOT, GolemConfirm.ANSWER_ROW)).isEqualTo(new MenuSkin.Cell(MenuSkin.Role.BUTTON, MenuSkin.Tone.BROKEN, ""));
    assertThat(MenuReplay.cell(window, GolemConfirm.NO_SLOT, GolemConfirm.ANSWER_ROW)).isEqualTo(MenuSkin.Cell.of(MenuSkin.Role.BUTTON));
    assertThat(skin.labels()).extracting(MenuSkin.Label::column, MenuSkin.Label::row, MenuSkin.Label::width, MenuSkin.Label::text)
        .containsExactly(
            tuple(0, 0, 9, "Release this golem?"),
            tuple(1, 2, 3, "Release"),
            tuple(6, 2, 3, Text.key("adapt.gui.common.cancel").resolve()));
    ChestMenu menu = MenuReplay.menu(window);
    for (int column = 0; column < ChestMenu.COLUMNS; column++) {
      assertThat(menu.button(ChestMenu.slot(1, column))).as("the question's second row stays free to wrap into").isNull();
    }
    for (MenuSkin.Label label : skin.labels().subList(1, 3)) {
      for (int column = label.column(); column < label.column() + label.width(); column++) {
        assertThat(menu.button(ChestMenu.slot(label.row(), column))).as("no button under a label").isNull();
      }
    }
  }

  @Test
  void bothAnswersKeepTheirActions() {
    List<String> ran = new ArrayList<>();
    GolemConfirm.open(player, null, null, () -> ran.add("yes"), () -> ran.add("no"));
    ChestMenu menu = MenuReplay.menu(windows.constructed().getFirst());

    int yes = ChestMenu.slot(GolemConfirm.ANSWER_ROW, GolemConfirm.YES_SLOT + 4);
    assertThat(menu.button(yes).hint().kind()).isEqualTo(MenuHint.Kind.DESTRUCTIVE);
    menu.button(yes).action().click(new MenuClick(player, null, yes, ClickKind.LEFT));
    int no = ChestMenu.slot(GolemConfirm.ANSWER_ROW, GolemConfirm.NO_SLOT + 4);
    menu.button(no).action().click(new MenuClick(player, null, no, ClickKind.LEFT));

    assertThat(ran).containsExactly("yes", "no");
  }
}
