package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.gui.GolemElement;
import art.arcane.adapt.content.golem.gui.GolemTheme;
import art.arcane.adapt.content.golem.gui.GolemWindow;
import art.arcane.adapt.content.golem.gui.MenuReplay;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class RuneLatticeGuiTest extends AdaptTestBase {
  private static final UUID VIEWER = UUID.fromString("00000000-0000-0000-0000-0000000000e1");

  private MockedConstruction<GolemWindow> windows;
  private MockedStatic<GolemTheme> themes;
  private MockedStatic<AdaptApi> scheduling;
  private final AdaptScheduler adaptScheduler = mock(AdaptScheduler.class);
  private final PlayerRef player = mock(PlayerRef.class);

  @BeforeEach
  void setUp() {
    lenient().when(player.uuid()).thenReturn(VIEWER);
    lenient().when(player.isOnline()).thenReturn(true);
    scheduling = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    scheduling.when(AdaptApi::scheduler).thenReturn(adaptScheduler);
    when(adaptScheduler.owns(any(PlayerRef.class))).thenReturn(true);
    themes = mockStatic(GolemTheme.class, invocation -> "element".equals(invocation.getMethod().getName())
        ? new GolemElement(invocation.getArgument(0)).setMaterial(invocation.getArgument(1))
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
  void openDrawsAnEmptySocketForEachFreeSlotOfTheHolder() {
    RuneLatticeGui.open(player, holder(2));

    PanelView view = MenuReplay.view(windows.constructed().getFirst());

    List<PanelTile> sockets = view.tiles().stream().filter((PanelTile tile) -> tile.role() == TileRole.ACTION).toList();
    assertThat(sockets).hasSize(2);
    assertThat(sockets).allMatch((PanelTile tile) -> Id.minecraft("magenta_stained_glass_pane").toString().equals(tile.icon().itemId()));
  }

  @Test
  void anOfflinePlayerGetsNoWindow() {
    when(player.isOnline()).thenReturn(false);

    RuneLatticeGui.open(player, holder(2));

    assertThat(windows.constructed()).isEmpty();
  }

  private static RuneLatticeGui.RuneHolder holder(int slots) {
    return new RuneLatticeGui.RuneHolder() {
      @Override
      public int slots() {
        return slots;
      }

      @Override
      public List<GolemRune> runes() {
        return List.of();
      }

      @Override
      public boolean set(int index, @Nullable GolemRune rune) {
        return false;
      }
    };
  }
}
