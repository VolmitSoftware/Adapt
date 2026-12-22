package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class GolemancyRuntimeHooksTest {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000c1a1");

  @Test
  void ownerReadsTheBoundHandle() {
    MobRef golem = mock(MobRef.class);
    MobRef stray = mock(MobRef.class);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(OWNER);
    try (MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS)) {
      runtime.when(() -> GolemancyRuntime.handle(golem)).thenReturn(Optional.of(handle));
      runtime.when(() -> GolemancyRuntime.handle(stray)).thenReturn(Optional.empty());

      assertThat(GolemancyRuntime.owner(golem)).isEqualTo(OWNER);
      assertThat(GolemancyRuntime.owner(stray)).isNull();
      assertThat(GolemancyRuntime.owner(null)).isNull();
    }
  }

  @Test
  void exclusionsClaimEntitiesUntilCleared() {
    Id source = Id.of("adapt", "test_sentinel");
    EntityRef sentinel = mock(EntityRef.class);
    EntityRef other = mock(EntityRef.class);
    GolemancyRuntime.exclude(source, (EntityRef entity) -> entity == sentinel);
    try {
      assertThat(GolemancyRuntime.excluded(sentinel)).isTrue();
      assertThat(GolemancyRuntime.excluded(other)).isFalse();
    } finally {
      GolemancyRuntime.clearExclusion(source);
    }
    assertThat(GolemancyRuntime.excluded(sentinel)).isFalse();
  }

  @Test
  void unbindListenersHearTheOwnerUntilCancelled() {
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(OWNER);
    List<UUID> heard = new ArrayList<>();
    Subscription subscription = GolemancyRuntime.onUnbind((UUID owner, GolemHandle golem) -> heard.add(owner));

    GolemancyRuntime.unbound(handle);
    subscription.cancel();
    GolemancyRuntime.unbound(handle);

    assertThat(heard).containsExactly(OWNER);
  }

  @Test
  void workRateDividesTheWorkInterval() {
    GolemHandle handle = mock(GolemHandle.class);
    Subscription doubled = GolemancyRuntime.workRate((GolemHandle golem) -> 2D);
    Subscription broken = GolemancyRuntime.workRate((GolemHandle golem) -> 0D);
    try {
      assertThat(GolemWorkSpeed.intervalMultiplier(handle)).isEqualTo(0.5D);
    } finally {
      doubled.cancel();
      broken.cancel();
    }
    assertThat(GolemWorkSpeed.intervalMultiplier(handle)).isEqualTo(1D);
  }
}
