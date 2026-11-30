package art.arcane.adapt.pack.surface;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSession;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SurfaceSessionShiftTest {
  @Test
  void anInventoryShiftOnTheSessionsWindowReachesTheMenuWithThatSession() {
    List<Integer> shifted = new ArrayList<>();
    List<MenuSession> sessions = new ArrayList<>();
    ChestMenu menu = ChestMenu.builder("Golem", 3).freePlayerInventory(true)
        .onInventoryShift((MenuSession session, int slot) -> {
          sessions.add(session);
          shifted.add(slot);
        }).build();
    SurfaceWindow window = window();
    SurfaceSession session = open(menu, window);

    session.shifted(window, 14);
    session.shifted(mock(SurfaceWindow.class), 15);

    assertThat(shifted).containsExactly(14);
    assertThat(sessions).containsExactly(session);
  }

  @Test
  void aMenuWithoutAnInventoryShiftIgnoresIt() {
    SurfaceWindow window = window();
    SurfaceSession session = open(ChestMenu.builder("Golem", 3).build(), window);

    session.shifted(window, 14);

    assertThat(session.isOpen()).isTrue();
  }

  private static SurfaceWindow window() {
    SurfaceWindow window = mock(SurfaceWindow.class);
    when(window.isOpen()).thenReturn(true);
    when(window.rows()).thenReturn(3);
    return window;
  }

  private static SurfaceSession open(ChestMenu menu, SurfaceWindow window) {
    SurfaceSession.Host host = mock(SurfaceSession.Host.class);
    PackSurface surface = PackSurface.builder().build();
    SurfaceSession session = new SurfaceSession(host, mock(PlayerRef.class), menu, surface);
    when(host.openChest(any(ChestMenu.class), anyList(), anyMap(), any(SurfaceSession.class))).thenReturn(window);
    session.render(menu, surface);
    return session;
  }
}
