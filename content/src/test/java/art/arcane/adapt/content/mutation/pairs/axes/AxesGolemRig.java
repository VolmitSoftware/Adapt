package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** The player's bound golems for the Axes and Golemancy ability tests, served through a mocked golem registry. */
final class AxesGolemRig implements AutoCloseable {
  private final AxesBench axes;
  private final List<GolemHandle> golems = new ArrayList<>();
  private final MockedStatic<GolemancyRuntime> runtime;

  AxesGolemRig(AxesBench axes) {
    this.axes = axes;
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(axes.bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.empty());
  }

  /** A bound iron golem of the player at {@code x, z} in {@code mode} with {@code cores}, at the mob's full 20 health. */
  AxesMob golem(double x, double z, GolemMode mode, GolemCoreType... cores) {
    AxesMob mob = AxesMob.animal(axes.bench.platform, Id.minecraft("iron_golem"), x, z);
    mob.trait(EntityTrait.GOLEM);
    GolemState state = mock(GolemState.class);
    when(state.cores()).thenReturn(List.of(cores));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(axes.bench.player.uuid());
    when(handle.entity()).thenReturn(mob);
    when(handle.state()).thenReturn(state);
    when(handle.body()).thenReturn(GolemBody.IRON);
    when(handle.mode()).thenReturn(mode);
    golems.add(handle);
    runtime.when(() -> GolemancyRuntime.handle(mob)).thenReturn(Optional.of(handle));
    return mob;
  }

  /** A following golem with a blank core. */
  AxesMob follower(double x, double z) {
    return golem(x, z, GolemMode.FOLLOW, GolemCoreType.BLANK);
  }

  @Override
  public void close() {
    runtime.close();
  }
}
