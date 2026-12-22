package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.mockito.MockedStatic;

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

/** A stand-in Golemancy runtime that knows only the golems a test gives it, each with a recording brain. */
final class DiscoveryGolems implements AutoCloseable {
  private final List<GolemHandle> golems = new ArrayList<>();
  private final Map<UUID, GolemBrain> brains = new HashMap<>();
  private final Map<UUID, GolemHandle> handles = new HashMap<>();
  private final MockedStatic<GolemancyRuntime> runtime;
  private final SignatureBench bench;

  DiscoveryGolems(SignatureBench bench) {
    this.bench = bench;
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> golems.stream()
        .filter((GolemHandle handle) -> bench.player.uuid().equals(handle.owner())).toList());
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef asked = invocation.getArgument(0);
      return Optional.ofNullable(handles.get(asked.uuid()));
    });
    runtime.when(() -> GolemancyRuntime.brain(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef asked = invocation.getArgument(0);
      return Optional.ofNullable(brains.get(asked.uuid()));
    });
  }

  /** An awake following iron guardian golem of the bench player at {@code x}, {@code z}. */
  DiscoveryMob golem(double x, double z) {
    return golem(x, z, GolemMode.FOLLOW, bench.player.uuid());
  }

  /** An awake iron guardian golem of the bench player in {@code mode} at {@code x}, {@code z}. */
  DiscoveryMob golem(double x, double z, GolemMode mode) {
    return golem(x, z, mode, bench.player.uuid());
  }

  /** An awake following iron golem of somebody else at {@code x}, {@code z}. */
  DiscoveryMob stranger(double x, double z) {
    return golem(x, z, GolemMode.FOLLOW, UUID.randomUUID());
  }

  GolemBrain brain(DiscoveryMob golem) {
    return brains.get(golem.uuid());
  }

  GolemHandle handle(DiscoveryMob golem) {
    return handles.get(golem.uuid());
  }

  private DiscoveryMob golem(double x, double z, GolemMode mode, UUID owner) {
    DiscoveryMob body = bench.world.add(new DiscoveryMob(Id.minecraft("iron_golem"), new Loc(bench.world, x, SignatureBench.Y, z)));
    body.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    body.setHealth(100D);
    body.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.25D);
    body.setAttributeBase(Attributes.ATTACK_DAMAGE, 15D);
    bench.platform.host().track(body);
    GolemState state = mock(GolemState.class);
    when(state.cores()).thenReturn(List.of(GolemCoreType.GUARDIAN));
    when(state.mode()).thenReturn(mode);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.owner()).thenReturn(owner);
    when(handle.entity()).thenReturn(body);
    when(handle.core()).thenReturn(GolemCoreType.GUARDIAN);
    when(handle.body()).thenReturn(GolemBody.IRON);
    when(handle.mode()).thenReturn(mode);
    when(handle.state()).thenReturn(state);
    golems.add(handle);
    handles.put(body.uuid(), handle);
    brains.put(body.uuid(), mock(GolemBrain.class));
    return body;
  }

  @Override
  public void close() {
    runtime.close();
  }
}
