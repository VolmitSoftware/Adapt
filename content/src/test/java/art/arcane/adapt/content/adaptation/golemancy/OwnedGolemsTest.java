package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class OwnedGolemsTest {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000c0a1");
  private final WorldRef world = mock(WorldRef.class);

  @Test
  void withinListsAwakeGolemsInRangeNearestFirst() {
    GolemHandle far = golem(6, false);
    GolemHandle close = golem(2, false);
    GolemHandle asleep = golem(1, true);
    GolemHandle outside = golem(20, false);
    PlayerRef owner = owner();
    try (MockedStatic<GolemancyRuntime> runtime = runtimeWith(far, close, asleep, outside)) {
      List<GolemHandle> found = OwnedGolems.within(owner, at(0), 10D, (GolemHandle handle) -> true);

      assertThat(found).containsExactly(close, far);
      assertThat(OwnedGolems.nearest(owner, at(0), 10D, (GolemHandle handle) -> handle != close)).isSameAs(far);
      assertThat(OwnedGolems.near(owner, 10D)).containsExactly(close.entity(), far.entity());
    }
  }

  @Test
  void ownedByChecksTheBoundOwner() {
    GolemHandle handle = golem(0, false);
    try (MockedStatic<GolemancyRuntime> runtime = runtimeWith(handle)) {
      runtime.when(() -> GolemancyRuntime.handle(handle.entity())).thenReturn(Optional.of(handle));
      MobRef stranger = mock(MobRef.class);
      runtime.when(() -> GolemancyRuntime.handle(stranger)).thenReturn(Optional.empty());

      assertThat(OwnedGolems.ownedBy(handle.entity(), OWNER)).isTrue();
      assertThat(OwnedGolems.ownedBy(handle.entity(), UUID.randomUUID())).isFalse();
      assertThat(OwnedGolems.ownedBy(stranger, OWNER)).isFalse();
    }
  }

  private PlayerRef owner() {
    PlayerRef owner = mock(PlayerRef.class);
    when(owner.uuid()).thenReturn(OWNER);
    lenient().when(owner.location()).thenReturn(at(0));
    return owner;
  }

  private GolemHandle golem(double x, boolean dormant) {
    MobRef body = mock(MobRef.class);
    lenient().when(body.isValid()).thenReturn(true);
    lenient().when(body.location()).thenReturn(at(x));
    GolemHandle handle = mock(GolemHandle.class);
    lenient().when(handle.entity()).thenReturn(body);
    lenient().when(handle.isDormant()).thenReturn(dormant);
    lenient().when(handle.owner()).thenReturn(OWNER);
    return handle;
  }

  private Loc at(double x) {
    return new Loc(world, x, 64, 0);
  }

  private static MockedStatic<GolemancyRuntime> runtimeWith(GolemHandle... loaded) {
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(OWNER)).thenReturn(List.of(loaded));
    MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    return runtime;
  }
}
