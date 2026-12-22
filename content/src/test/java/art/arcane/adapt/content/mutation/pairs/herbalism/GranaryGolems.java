package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeMob;
import org.jetbrains.annotations.Nullable;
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

/** A stubbed golem runtime for the Herbalism and Golemancy pair tests: a registry over the golems a test adds. */
final class GranaryGolems implements AutoCloseable {
  final List<GolemHandle> golems = new ArrayList<>();
  final GolemRegistry registry = mock(GolemRegistry.class);
  private final SignatureBench bench;
  private final MockedStatic<GolemancyRuntime> runtime;
  private final Clock clock = new Clock(System.currentTimeMillis());

  GranaryGolems(SignatureBench bench) {
    this.bench = bench;
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    when(registry.loadedOf(any(UUID.class))).thenAnswer(invocation -> {
      UUID owner = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle h) -> owner.equals(h.owner())).toList();
    });
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef entity = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle h) -> h.entity() == entity).findFirst();
    });
  }

  /** A chest at {@code x, z} on the bench floor. */
  InventoryRef chest(int x, int z) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of("chest"));
    return bench.world.blockAt(x, SignatureBench.Y, z).container();
  }

  /** An iron golem of {@code owner} at {@code x}, 100 health and 10 attack, homed on {@code home}. */
  FakeMob golem(UUID owner, double x, @Nullable InventoryRef home) {
    FakeMob mob = bench.world.add(new FakeMob(GolemBody.IRON.entityType(), new Loc(bench.world, x, SignatureBench.Y, 0.5D)) {
      @Override
      public double maxHealth() {
        return 100D;
      }
    });
    mob.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    mob.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    mob.setHealth(100D);
    bench.platform.host().track(mob);
    adopt(owner, mob, GolemBody.IRON, home);
    return mob;
  }

  /** Registers {@code mob} as a golem of {@code owner}. */
  GolemHandle adopt(UUID owner, FakeMob mob, GolemBody body, @Nullable InventoryRef home) {
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.entityId()).thenReturn(mob.uuid());
    when(handle.owner()).thenReturn(owner);
    when(handle.entity()).thenReturn(mob);
    when(handle.body()).thenReturn(body);
    when(handle.homeInventory()).thenReturn(home);
    when(handle.state()).thenReturn(mock(GolemState.class));
    golems.add(handle);
    return handle;
  }

  /** Runs {@code ticks} ticks with the wall clock moving along. */
  void pass(int ticks) {
    clock.millis += ticks * 50L;
    bench.advance(ticks);
  }

  @Override
  public void close() {
    runtime.close();
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
