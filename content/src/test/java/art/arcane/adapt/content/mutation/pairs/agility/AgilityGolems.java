package art.arcane.adapt.content.mutation.pairs.agility;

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
final class AgilityGolems implements AutoCloseable {
  private final List<GolemHandle> golems = new ArrayList<>();
  private final Map<UUID, GolemBrain> brains = new HashMap<>();
  private final MockedStatic<GolemancyRuntime> runtime;
  private final SignatureBench bench;

  AgilityGolems(SignatureBench bench) {
    this.bench = bench;
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> golems.stream()
        .filter((GolemHandle handle) -> bench.player.uuid().equals(handle.owner())).toList());
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef asked = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle handle) -> handle.entity().uuid().equals(asked.uuid())).findFirst();
    });
    runtime.when(() -> GolemancyRuntime.brain(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef asked = invocation.getArgument(0);
      return Optional.ofNullable(brains.get(asked.uuid()));
    });
  }

  /** An awake following iron golem of the bench player with {@code core} at {@code x}, {@code z}. */
  AgilityMob golem(double x, double z, GolemCoreType core) {
    return golem(x, z, core, GolemMode.FOLLOW, bench.player.uuid());
  }

  /** An awake iron golem of the bench player in {@code mode} at {@code x}, {@code z}. */
  AgilityMob golem(double x, double z, GolemCoreType core, GolemMode mode) {
    return golem(x, z, core, mode, bench.player.uuid());
  }

  /** An awake following iron golem of somebody else at {@code x}, {@code z}. */
  AgilityMob stranger(double x, double z) {
    return golem(x, z, GolemCoreType.GUARDIAN, GolemMode.FOLLOW, UUID.randomUUID());
  }

  /** The recording brain of {@code golem}, which holds every command it was given. */
  GolemBrain brain(AgilityMob golem) {
    return brains.get(golem.uuid());
  }

  private AgilityMob golem(double x, double z, GolemCoreType core, GolemMode mode, UUID owner) {
    AgilityMob body = AgilityMob.at(bench, "iron_golem", x, z);
    body.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    body.setHealth(100D);
    body.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.25D);
    body.setAttributeBase(Attributes.ATTACK_DAMAGE, 15D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(owner);
    when(handle.entity()).thenReturn(body);
    when(handle.core()).thenReturn(core);
    when(handle.body()).thenReturn(GolemBody.IRON);
    when(handle.mode()).thenReturn(mode);
    when(handle.state()).thenReturn(mock(GolemState.class));
    golems.add(handle);
    brains.put(body.uuid(), mock(GolemBrain.class));
    return body;
  }

  @Override
  public void close() {
    runtime.close();
  }
}
