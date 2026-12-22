package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/** A Golemancy registry for a Nether-led ability test, holding the golems {@link #golem} binds to the bench player. */
final class NetherGolems implements AutoCloseable {
  private final NetherBench nether;
  private final GolemRegistry registry = mock(GolemRegistry.class);
  private final MockedStatic<GolemancyRuntime> runtime;
  private final Map<UUID, GolemHandle> handles = new HashMap<>();
  private final List<GolemHandle> owned = new ArrayList<>();

  NetherGolems(NetherBench nether) {
    this.nether = nether;
    when(registry.ownerOf(any(EntityRef.class))).thenAnswer((org.mockito.invocation.InvocationOnMock call) ->
        handles.containsKey(call.getArgument(0, EntityRef.class).uuid()) ? Optional.of(nether.bench.player.uuid())
            : Optional.empty());
    when(registry.handle(any(EntityRef.class))).thenAnswer((org.mockito.invocation.InvocationOnMock call) ->
        Optional.ofNullable(handles.get(call.getArgument(0, EntityRef.class).uuid())));
    when(registry.loadedOf(any(UUID.class))).thenAnswer((org.mockito.invocation.InvocationOnMock call) ->
        call.getArgument(0, UUID.class).equals(nether.bench.player.uuid()) ? List.copyOf(owned) : List.of());
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  /** A golem following the bench player, standing {@code x} blocks east of the spawn. */
  NetherMob golem(double x) {
    return golem(x, GolemMode.FOLLOW);
  }

  NetherMob golem(double x, GolemMode mode) {
    NetherMob golem = nether.bench.world.add(spy(new NetherMob(Id.minecraft("iron_golem"),
        new Loc(nether.bench.world, x, SignatureBench.Y, 0.5D))));
    bind(golem, mode);
    return golem;
  }

  /** The golem can find no path to anyone, as across a lava lake. */
  NetherMob stranded(double x) {
    NetherMob golem = golem(x);
    doReturn(false).when(golem).pathTo(any(Loc.class), anyDouble());
    return golem;
  }

  /** Stone under the bench player, for golems to be moved onto. */
  void floor() {
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        nether.bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("stone"));
      }
    }
  }

  void bind(MobRef golem, GolemMode mode) {
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.entity()).thenReturn(golem);
    when(handle.owner()).thenReturn(nether.bench.player.uuid());
    when(handle.mode()).thenReturn(mode);
    handles.put(golem.uuid(), handle);
    owned.add(handle);
  }

  @Override
  public void close() {
    runtime.close();
  }
}
