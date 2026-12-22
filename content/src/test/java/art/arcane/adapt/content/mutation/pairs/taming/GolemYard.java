package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** The bench player's golems for the Taming leading Golemancy tests, served through a mocked golem registry. */
final class GolemYard implements AutoCloseable {
  private static final double IRON_GOLEM_ATTACK = 15D;

  private final PetBench pets;
  private final List<GolemHandle> handles = new ArrayList<>();
  private final Map<UUID, GolemBrain> brains = new HashMap<>();
  private final GolemRegistry registry = mock(GolemRegistry.class);
  private final MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);

  GolemYard(PetBench pets) {
    this.pets = pets;
    when(registry.loadedOf(pets.player.uuid())).thenAnswer((InvocationOnMock call) -> List.copyOf(handles));
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer((InvocationOnMock call) -> {
      EntityRef asked = call.getArgument(0);
      return handles.stream().filter((GolemHandle each) -> each.entity().uuid().equals(asked.uuid())).findFirst();
    });
    runtime.when(() -> GolemancyRuntime.brain(any(EntityRef.class))).thenAnswer((InvocationOnMock call) -> {
      EntityRef asked = call.getArgument(0);
      return Optional.ofNullable(brains.get(asked.uuid()));
    });
  }

  /** An iron golem of the bench player at {@code x}, {@code z}, with its own brain to record commands. */
  Placed golem(double x, double z) {
    PetMob body = pets.animal("iron_golem", x, z);
    body.setAttributeBase(Attributes.ATTACK_DAMAGE, IRON_GOLEM_ATTACK);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(pets.player.uuid());
    when(handle.entity()).thenReturn(body);
    GolemState state = mock(GolemState.class);
    when(state.cores()).thenReturn(List.of());
    when(handle.state()).thenReturn(state);
    GolemBrain brain = mock(GolemBrain.class);
    when(registry.ownerOf(body)).thenReturn(Optional.of(pets.player.uuid()));
    brains.put(body.uuid(), brain);
    handles.add(handle);
    return new Placed(body, brain);
  }

  record Placed(PetMob body, GolemBrain brain) {
  }

  @Override
  public void close() {
    runtime.close();
  }
}
