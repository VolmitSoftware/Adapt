package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeMob;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Bound golems of the bench player for the Brewing and Golemancy ability tests, standing on the bench row. */
final class BrewGolems implements AutoCloseable {
  final List<GolemHandle> handles = new ArrayList<>();
  private final SignatureBench bench;
  private final GolemRegistry registry = mock(GolemRegistry.class);
  private final MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);

  BrewGolems(SignatureBench bench) {
    this.bench = bench;
    when(registry.loadedOf(bench.player.uuid())).thenAnswer((invocation) -> List.copyOf(handles));
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  /** An iron golem of the bench player at {@code x}, with full health. */
  GolemHandle golem(double x) {
    return golem(bench.player.uuid(), x);
  }

  /** An iron golem bound to {@code owner} at {@code x}. */
  GolemHandle golem(UUID owner, double x) {
    FakeMob body = FakeMob.at(bench.world, Id.minecraft("iron_golem"), x, SignatureBench.Y, 0.5D);
    body.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    body.setHealth(100D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.owner()).thenReturn(owner);
    when(handle.entity()).thenReturn(body);
    when(handle.body()).thenReturn(GolemBody.IRON);
    when(handle.state()).thenReturn(mock(GolemState.class));
    runtime.when(() -> GolemancyRuntime.handle(body)).thenReturn(Optional.of(handle));
    when(registry.handle(body)).thenReturn(Optional.of(handle));
    if (owner.equals(bench.player.uuid())) {
      handles.add(handle);
    }
    return handle;
  }

  /** The brain steering {@code handle}'s golem. */
  GolemBrain brain(GolemHandle handle) {
    GolemBrain brain = mock(GolemBrain.class);
    EntityRef body = handle.entity();
    runtime.when(() -> GolemancyRuntime.brain(body)).thenReturn(Optional.of(brain));
    return brain;
  }

  FakeMob body(GolemHandle handle) {
    return (FakeMob) handle.entity();
  }

  @Override
  public void close() {
    runtime.close();
  }
}
