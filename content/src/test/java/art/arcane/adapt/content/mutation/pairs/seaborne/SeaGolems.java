package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemWorkStatus;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Binds a fake golem body to its owner behind a mocked Golemancy runtime; close the result to unbind it. */
final class SeaGolems {
  private SeaGolems() {
  }

  static MockedStatic<GolemancyRuntime> bind(SeaMob golem, PlayerRef owner, GolemBody body, GolemCoreType core) {
    GolemState state = mock(GolemState.class);
    when(state.cores()).thenReturn(List.of(core));
    when(state.body()).thenReturn(body);
    when(state.mode()).thenReturn(GolemMode.defaultFor(core));
    when(state.owner()).thenReturn(owner.uuid());
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.entityId()).thenReturn(golem.uuid());
    when(handle.owner()).thenReturn(owner.uuid());
    when(handle.entity()).thenReturn(golem);
    when(handle.state()).thenReturn(state);
    when(handle.body()).thenReturn(body);
    when(handle.core()).thenReturn(core);
    when(handle.workStatus()).thenReturn(GolemWorkStatus.WORKING);
    MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation ->
        invocation.getArgument(0) == golem ? Optional.of(handle) : Optional.empty());
    return runtime;
  }
}
