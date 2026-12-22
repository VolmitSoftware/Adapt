package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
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

/** Bound golems for the Stealth ability tests: a mocked golem registry that lists the bench player's golems. */
final class PairGolems implements AutoCloseable {
  private final SignatureBench bench;
  private final List<GolemHandle> golems = new ArrayList<>();
  private final MockedStatic<GolemancyRuntime> runtime;

  PairGolems(SignatureBench bench) {
    this.bench = bench;
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> golems.stream()
        .filter((GolemHandle handle) -> bench.player.uuid().equals(handle.owner())).toList());
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef asked = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle handle) -> handle.entity() != null
          && handle.entity().uuid().equals(asked.uuid())).findFirst();
    });
    runtime.when(() -> GolemancyRuntime.brain(any(EntityRef.class))).thenReturn(Optional.of(mock(GolemBrain.class)));
  }

  /** An awake iron golem of the bench player {@code x} blocks east of it, with its handle. */
  GolemHandle golem(double x) {
    return golem(x, bench.player.uuid());
  }

  /** An awake iron golem of {@code owner} {@code x} blocks east of the bench player, with its handle. */
  GolemHandle golem(double x, UUID owner) {
    StealthPairMob body = StealthPairMob.at(bench.world, 0.5D + x, SignatureBench.Y, 0.5D, "iron_golem");
    body.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    body.setHealth(100D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(owner);
    when(handle.entity()).thenReturn(body);
    when(handle.state()).thenReturn(mock(GolemState.class));
    golems.add(handle);
    return handle;
  }

  @Override
  public void close() {
    runtime.close();
  }
}
