package art.arcane.adapt.engine.fx;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PrivateBlockDisplaysTest {
  @Test
  void clearingAQueuedDisplayStopsTheRegionTaskBeforeSpawn() {
    WorldRef world = mock(WorldRef.class);
    Loc location = new Loc(world, 1, 60, 3);
    PlayerRef viewer = mock(PlayerRef.class);
    when(viewer.uuid()).thenReturn(UUID.randomUUID());
    when(viewer.isOnline()).thenReturn(true);
    AtomicReference<Runnable> queued = new AtomicReference<>();
    try (MockedStatic<Tasks> tasks = mockStatic(Tasks.class)) {
      tasks.when(() -> Tasks.runAt(same(location), any(Runnable.class))).thenAnswer(invocation -> {
        queued.set(invocation.getArgument(1));
        return true;
      });
      PrivateBlockDisplays displays = PrivateBlockDisplays.INSTANCE;
      assertThat(displays.showBlock("sense", "ore", viewer, location, mock(BlockStateRef.class), null, 20)).isTrue();
      displays.clearViewerKey("sense", "ore", viewer.uuid());
      queued.get().run();
      verifyNoInteractions(world);
    }
  }
}
