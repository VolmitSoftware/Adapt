package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Bound iron golems of the bench player, served by a stubbed golem registry. */
final class GolemFixture implements AutoCloseable {
  private final SignatureBench bench;
  private final List<GolemHandle> golems = new ArrayList<>();
  private final MockedStatic<GolemancyRuntime> runtime;

  GolemFixture(SignatureBench bench) {
    this.bench = bench;
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    when(registry.ownerOf(any(EntityRef.class))).thenAnswer(invocation -> owner(invocation.getArgument(0)));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  /** An iron golem of the bench player at {@code x}, {@code z}. */
  RangedMob golem(double x, double z) {
    RangedMob body = bench.world.add(new RangedMob(Id.minecraft("iron_golem"), new Loc(bench.world, x, SignatureBench.Y, z)));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.entity()).thenReturn(body);
    when(handle.state()).thenReturn(mock(GolemState.class));
    golems.add(handle);
    return body;
  }

  private Optional<UUID> owner(EntityRef entity) {
    for (GolemHandle handle : golems) {
      if (handle.entity().uuid().equals(entity.uuid())) {
        return Optional.of(handle.owner());
      }
    }
    return Optional.empty();
  }

  @Override
  public void close() {
    runtime.close();
  }
}
