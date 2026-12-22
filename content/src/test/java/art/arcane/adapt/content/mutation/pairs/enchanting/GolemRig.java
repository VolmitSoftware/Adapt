package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** The bench player's bound golems for the Enchanting and Golemancy tests, served through a mocked golem runtime. */
final class GolemRig implements AutoCloseable {
  private final SignatureBench bench;
  private final List<GolemHandle> handles = new ArrayList<>();
  private final Map<EntityRef, GolemHandle> byBody = new IdentityHashMap<>();
  private final MockedStatic<GolemancyRuntime> runtime;

  GolemRig(SignatureBench bench) {
    this.bench = bench;
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> List.copyOf(handles));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class)))
        .thenAnswer(invocation -> Optional.ofNullable(byBody.get(invocation.<EntityRef>getArgument(0))));
  }

  /** A bound golem of the bench player at full 20 health, {@code x} blocks east, following its owner. */
  TestMob golem(String type, GolemBody body, double x, GolemCoreType... cores) {
    TestMob mob = TestMob.spawn(bench.platform, type, x, 0D);
    GolemState state = mock(GolemState.class);
    when(state.cores()).thenReturn(List.of(cores));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.entity()).thenReturn(mob);
    when(handle.state()).thenReturn(state);
    when(handle.body()).thenReturn(body);
    when(handle.mode()).thenReturn(GolemMode.FOLLOW);
    handles.add(handle);
    byBody.put(mob, handle);
    return mob;
  }

  /** Sets how {@code golem} behaves toward its owner. */
  void mode(TestMob golem, GolemMode mode) {
    when(byBody.get(golem).mode()).thenReturn(mode);
  }

  @Override
  public void close() {
    runtime.close();
  }
}
