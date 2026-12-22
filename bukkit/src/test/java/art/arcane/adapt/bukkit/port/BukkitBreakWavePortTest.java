package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BukkitBreakWavePortTest {
  private static final Id OAK_LEAVES = Id.minecraft("oak_leaves");
  private static final Id AIR = Id.minecraft("air");

  private final TreeMap<Integer, List<Runnable>> queue = new TreeMap<>();
  private final List<String> timeline = new ArrayList<>();
  private final Map<BlockRef, String> names = new HashMap<>();
  private final Map<BlockRef, Id> types = new HashMap<>();
  private int now;
  private final BukkitBreakWavePort port = new BukkitBreakWavePort((Loc at, Runnable task, int ticks) -> {
    queue.computeIfAbsent(now + ticks, (Integer key) -> new ArrayList<>()).add(task);
    return true;
  }, (BlockRef block, float progress, int source) -> timeline.add(now + " " + names.get(block) + " stage " + progress));

  @Test
  void blocksShowRisingStagesThenBreakInOrderOneTickApart() {
    BlockRef first = block("a");
    BlockRef second = block("b");
    AtomicInteger done = new AtomicInteger();

    assertThat(port.available()).isTrue();
    assertThat(port.start(null, List.of(first, second), new BreakWaveSpec(1, 2,
        (BlockRef block) -> {
          types.put(block, AIR);
          timeline.add(now + " " + names.get(block) + " broken");
        }, done::incrementAndGet))).isTrue();
    runAll();

    assertThat(timeline).containsExactly(
        "0 a stage 0.33333334",
        "1 a stage 0.6666667",
        "1 b stage 0.33333334",
        "2 a stage 0.0",
        "2 a broken",
        "2 b stage 0.6666667",
        "3 b stage 0.0",
        "3 b broken");
    assertThat(done.get()).isEqualTo(1);
  }

  @Test
  void aBlockSwappedWhileStagedIsNeitherShownNorBroken() {
    BlockRef swapped = block("a");
    List<BlockRef> broken = new ArrayList<>();
    AtomicInteger done = new AtomicInteger();

    port.start(null, List.of(swapped), new BreakWaveSpec(1, 1, broken::add, done::incrementAndGet));
    types.put(swapped, Id.minecraft("stone"));
    runAll();

    assertThat(broken).isEmpty();
    assertThat(timeline).containsExactly("1 a stage 0.0");
    assertThat(done.get()).isEqualTo(1);
  }

  @Test
  void anEmptyOrOversizedWaveIsRefused() {
    List<BlockRef> many = new ArrayList<>();
    for (int i = 0; i <= BukkitBreakWavePort.MAX_BLOCKS; i++) {
      many.add(block("b" + i));
    }
    BreakWaveSpec spec = new BreakWaveSpec(1, 1, null, null);

    assertThat(port.start(null, List.of(), spec)).isFalse();
    assertThat(port.start(null, many, spec)).isFalse();
    assertThat(queue).isEmpty();
  }

  private BlockRef block(String name) {
    BlockRef block = mock(BlockRef.class);
    names.put(block, name);
    types.put(block, OAK_LEAVES);
    when(block.type()).thenAnswer((InvocationOnMock invocation) -> types.get(block));
    when(block.isAir()).thenAnswer((InvocationOnMock invocation) -> AIR.equals(types.get(block)));
    when(block.location()).thenReturn(null);
    return block;
  }

  private void runAll() {
    while (!queue.isEmpty()) {
      Map.Entry<Integer, List<Runnable>> next = queue.pollFirstEntry();
      now = next.getKey();
      for (Runnable task : next.getValue()) {
        task.run();
      }
    }
  }
}
