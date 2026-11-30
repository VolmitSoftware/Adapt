package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** The bench player's golems for hunter ability tests, served through a mocked golem registry. */
final class HunterGolems implements AutoCloseable {
  private final HunterBench hunter;
  private final List<GolemHandle> golems = new ArrayList<>();
  private final MockedStatic<GolemancyRuntime> runtime;

  HunterGolems(HunterBench hunter) {
    this.hunter = hunter;
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(hunter.bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  /** An awake iron golem of the bench player at full 100 health, running {@code core}. */
  HunterMob golem(double x, double z, GolemCoreType core) {
    HunterMob body = hunter.mob("iron_golem", x, z);
    body.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    body.setHealth(100D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(hunter.bench.player.uuid());
    when(handle.entity()).thenReturn(body);
    when(handle.core()).thenReturn(core);
    golems.add(handle);
    return body;
  }

  @Override
  public void close() {
    runtime.close();
  }
}
