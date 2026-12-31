package art.arcane.adapt.util.common.world;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class BlockScanSchedulerTest {
  @AfterEach
  void reset() {
    BlockScanScheduler.reset();
  }

  @Test
  void hundredConcurrentScansCanSpendTheFullHundredTickBudget() {
    // Unloaded chunks still spend samples. Avoid retaining hundreds of thousands of mock calls.
    WorldRef world = mock(WorldRef.class, withSettings().stubOnly());
    when(world.minHeight()).thenReturn(-64);
    when(world.maxHeight()).thenReturn(320);
    var completed = new ArrayList<BlockScanScheduler.ScanResult>();
    var ticks = new ArrayDeque<Runnable>();
    try (var tasks = mockStatic(Tasks.class)) {
      tasks.when(() -> Tasks.s(any(Runnable.class), eq(1))).thenAnswer(call -> {
        ticks.add(call.getArgument(0));
        return null;
      });
      var request = BlockScanScheduler.ScanRequest.builder(new Loc(world, 0, 60, 0))
          .radius(12).denseRadius(12).maxSamples(4096).matcher(id -> true)
          .completion(completed::add).build();
      for (int i = 0; i < 100; i++) {
        BlockScanScheduler.submit(this, new UUID(0L, i), request);
      }
      for (int i = 0; i < 100; i++) {
        ticks.remove().run();
      }
      assertThat(completed).hasSizeLessThan(100);
      ticks.remove().run(); // Deliver the last pass on the next global tick.
      assertThat(completed).hasSize(100).noneMatch(BlockScanScheduler.ScanResult::budgetExpired);
      assertThat(ticks).isEmpty();
    }
  }
}
