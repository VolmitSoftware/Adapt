package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeWorld;
import org.jetbrains.annotations.Nullable;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** A player's bound golems for the golemancy ability tests, served through a mocked golem registry. */
final class PickaxeGolems implements AutoCloseable {
  private final List<GolemHandle> golems = new ArrayList<>();
  private final MockedStatic<GolemancyRuntime> runtime;
  private final FakeWorld world;
  private final PlayerRef owner;

  PickaxeGolems(FakeWorld world, PlayerRef owner) {
    this.world = world;
    this.owner = owner;
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(owner.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  /** A bound golem of the owner standing at {@code x}, with the health, runes, cores and home chest given. */
  PickaxeMob golem(GolemBody body, double x, double health, List<GolemRune> runes, List<GolemCoreType> cores,
                   @Nullable GolemAnchor homeChest) {
    PickaxeMob entity = world.add(new PickaxeMob(Id.minecraft("iron_golem"), new Loc(world, x, 61D, 0.5D)));
    entity.setHealth(health);
    MobOrigin.record(entity, CreatureSpawnEvent.Reason.SPAWNER);
    GolemState state = mock(GolemState.class);
    when(state.runes()).thenReturn(runes);
    when(state.cores()).thenReturn(cores);
    when(state.homeChest()).thenReturn(homeChest);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(owner.uuid());
    when(handle.entity()).thenReturn(entity);
    when(handle.state()).thenReturn(state);
    when(handle.body()).thenReturn(body);
    golems.add(handle);
    return entity;
  }

  @Override
  public void close() {
    runtime.close();
  }
}
