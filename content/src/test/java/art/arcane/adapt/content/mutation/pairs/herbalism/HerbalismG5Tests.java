package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.content.golem.node.NodeService;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.mockito.MockedStatic;

import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** A golem runtime with one Deposit Node and the Harvester golems a test adds, for the Golemancy pair tests. */
final class HerbalismG5Tests {
  private HerbalismG5Tests() {
  }

  /** Stubs the runtime with a Deposit Node chest of the bench player at {@code x, z}; close the result after. */
  static MockedStatic<GolemancyRuntime> runtime(SignatureBench bench, int x, int z) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of("chest"));
    NodeIndex index = new NodeIndex();
    NodeKey key = new NodeKey(bench.world.uid(), x, SignatureBench.Y, z, BlockFace.UP);
    long generation = index.beginLoad(bench.world.uid(), key.chunkKey());
    index.completeLoad(bench.world.uid(), key.chunkKey(), generation,
        Map.of(key, NodeRecord.builder(bench.player.uuid(), NodeType.DEPOSIT, BlockFace.UP).build()));
    NodeService service = mock(NodeService.class);
    when(service.index()).thenReturn(index);
    MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.empty());
    runtime.when(GolemancyRuntime::nodes).thenReturn(Optional.of(service));
    return runtime;
  }

  /** A Harvester golem of the bench player standing at {@code x, z}. */
  static HerbalismMob harvester(SignatureBench bench, MockedStatic<GolemancyRuntime> runtime, double x, double z) {
    HerbalismMob body = HerbalismMob.animal(bench.platform, Id.minecraft("iron_golem"), x, z);
    GolemHandle golem = mock(GolemHandle.class);
    when(golem.owner()).thenReturn(bench.player.uuid());
    when(golem.core()).thenReturn(GolemCoreType.HARVESTER);
    when(golem.entity()).thenReturn(body);
    runtime.when(() -> GolemancyRuntime.handle(body)).thenReturn(Optional.of(golem));
    return body;
  }

  static BlockRef chest(SignatureBench bench, int x, int z) {
    return bench.world.blockAt(x, SignatureBench.Y, z);
  }
}
