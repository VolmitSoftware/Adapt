package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemCoreType;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** A stand-in Golemancy runtime that knows only the golems a test gives the bench player. */
final class AgilityGolems implements AutoCloseable {
  private final List<GolemHandle> golems = new ArrayList<>();
  private final MockedStatic<GolemancyRuntime> runtime;
  private final SignatureBench bench;

  AgilityGolems(SignatureBench bench) {
    this.bench = bench;
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.empty());
  }

  /** An awake golem of the bench player with {@code core} at {@code x}, {@code z}. */
  AgilityMob golem(double x, double z, GolemCoreType core) {
    AgilityMob body = AgilityMob.at(bench, "iron_golem", x, z);
    body.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    body.setHealth(100D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.entity()).thenReturn(body);
    when(handle.core()).thenReturn(core);
    when(handle.state()).thenReturn(mock(GolemState.class));
    golems.add(handle);
    return body;
  }

  @Override
  public void close() {
    runtime.close();
  }
}
