package art.arcane.adapt.engine.tick;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.api.internal.HostPermissions;
import art.arcane.adapt.api.internal.HostPlatform;
import art.arcane.adapt.api.internal.HostRecipes;
import art.arcane.adapt.api.internal.HostScheduler;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.advancement.AdvancementHost;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.fx.FxHost;
import art.arcane.adapt.platform.protection.ProtectionHost;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.testkit.ManualScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TickedObjectCadenceTest {
  private final AtomicLong now = new AtomicLong();
  private final Ticker ticker = new Ticker(now::get);

  @AfterEach
  void clearCore() {
    ticker.shutdown();
    TestCores.clear();
  }

  @ParameterizedTest
  @ValueSource(longs = {50L, 97L, 100L, 250L})
  void inlineTicksUseTheDueCheckTime(long interval) throws Exception {
    install(new ManualScheduler());
    RecordingTicked object = new RecordingTicked(interval, null) {
      @Override
      public boolean hasTickDemand() {
        now.addAndGet(3L);
        return true;
      }
    };
    object.activateRuntime();
    long base = object.getLastTick();
    List<Long> expected = new ArrayList<>();

    for (int step = 1; step <= 40; step++) {
      long deadline = base + step * interval;
      passAt(deadline - 1L);
      assertThat(object.starts).containsExactlyElementsOf(expected);
      passAt(deadline);
      expected.add(deadline);
      assertThat(object.starts).containsExactlyElementsOf(expected);
    }
  }

  @Test
  void ownerHandoffStartsItsIntervalWhenTheCallbackRuns() throws Exception {
    OwnerHandoff owner = new OwnerHandoff();
    RecordingTicked object = new RecordingTicked(50L, owner.entity);
    object.activateRuntime();
    long base = object.getLastTick();

    passAt(base + 50L);
    passAt(base + 100L);
    assertThat(object.starts).isEmpty();
    owner.runAt(base + 149L);
    assertThat(object.starts).containsExactly(base + 149L);

    passAt(base + 150L);
    passAt(base + 198L);
    assertThat(owner.queued.get()).isNull();
    passAt(base + 199L);
    owner.runAt(base + 204L);
    assertThat(object.starts).containsExactly(base + 149L, base + 204L);
  }

  @Test
  void unregisteredObjectDoesNotRunAnAlreadyQueuedOwnerCallback() throws Exception {
    OwnerHandoff owner = new OwnerHandoff();
    RecordingTicked object = new RecordingTicked(50L, owner.entity);
    object.activateRuntime();
    long base = object.getLastTick();

    passAt(base + 50L);
    object.unregister();
    owner.runAt(base + 75L);
    passAt(base + 100L);

    assertThat(object.starts).isEmpty();
    assertThat(owner.queued.get()).isNull();
  }

  private void passAt(long at) throws ReflectiveOperationException {
    now.set(at);
    Method tick = Ticker.class.getDeclaredMethod("tick");
    tick.setAccessible(true);
    tick.invoke(ticker);
  }

  private void install(HostScheduler scheduler) {
    AdaptCore core = TestCores.install(new HostPlatform(mock(PlatformHost.class), scheduler,
        mock(FxHost.class), mock(ViewerHost.class), mock(HostMenus.class), mock(HostPermissions.class),
        mock(ProtectionHost.class), mock(HostRecipes.class), mock(AdvancementHost.class)));
    TestCores.setField(core, "ticker", ticker);
  }

  private final class OwnerHandoff {
    private final EntityRef entity = mock(EntityRef.class);
    private final AtomicBoolean ownsEntity = new AtomicBoolean();
    private final AtomicReference<Runnable> queued = new AtomicReference<>();

    private OwnerHandoff() {
      HostScheduler scheduler = mock(HostScheduler.class);
      when(scheduler.isRegionized()).thenReturn(true);
      when(scheduler.isTickThread()).thenReturn(true);
      when(scheduler.owns(entity)).thenAnswer(call -> ownsEntity.get());
      when(scheduler.runEntity(eq(entity), any(Runnable.class), eq(0L), isNull())).thenAnswer(call -> {
        assertThat(queued.compareAndSet(null, call.getArgument(1))).isTrue();
        return true;
      });
      install(scheduler);
    }

    private void runAt(long at) {
      now.set(at);
      Runnable callback = queued.getAndSet(null);
      assertThat(callback).isNotNull();
      ownsEntity.set(true);
      try {
        callback.run();
      } finally {
        ownsEntity.set(false);
      }
    }
  }

  private static class RecordingTicked extends TickedObject {
    private final List<Long> starts = new ArrayList<>();
    private final EntityRef owner;

    private RecordingTicked(long interval, EntityRef owner) {
      super("cadence", "recording", interval, false, true);
      this.owner = owner;
    }

    @Override
    protected EntityRef getTickOwner() {
      return owner;
    }

    @Override
    public void onTick() {
      starts.add(getLastTick());
    }
  }
}
