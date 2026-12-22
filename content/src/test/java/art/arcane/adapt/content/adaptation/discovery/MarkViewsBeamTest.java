package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MarkViewsBeamTest extends AdaptTestBase {
  @AfterEach
  void uninstall() {
    AdaptPorts.uninstall(MarkPort.class);
  }

  @Test
  void aWaypointBeamIsWideEnoughToReadAtVillageRangeAndSeenThroughWalls() {
    MarkPort marks = mock(MarkPort.class);
    when(marks.line(anyString(), anyString(), any(PlayerRef.class), any(Loc.class), any(Loc.class), any(MarkStyle.class),
        anyInt())).thenReturn(true);
    AdaptPorts.install(MarkPort.class, marks);
    PlayerRef viewer = mock(PlayerRef.class);
    Loc village = new Loc(mock(WorldRef.class), 125.0D, 70.0D, 0.0D);

    assertThat(MarkViews.beam("adapt:discovery/cartographer_pulse", "waypoint", viewer, village, new Rgb(45, 220, 235), 1200))
        .isTrue();

    ArgumentCaptor<MarkStyle> style = ArgumentCaptor.forClass(MarkStyle.class);
    verify(marks).line(eq("adapt:discovery/cartographer_pulse"), eq("waypoint"), eq(viewer), eq(village), any(Loc.class),
        style.capture(), eq(1200));
    assertThat(style.getValue().width()).isGreaterThanOrEqualTo(8.0F);
    assertThat(style.getValue().throughWalls()).isTrue();
  }
}
