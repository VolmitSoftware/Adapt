package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GolemLeapTest {
  private final Deque<Runnable> ticks = new ArrayDeque<>();
  private final WorldRef world = mock(WorldRef.class);
  private MockedStatic<AdaptApi> api;
  private MockedStatic<GolemancyRuntime> runtime;
  private GolemHandle golem;
  private MobRef body;
  private GolemBrain brain;

  @BeforeEach
  void setUp() {
    AdaptScheduler scheduler = mock(AdaptScheduler.class);
    when(scheduler.runEntity(any(EntityRef.class), any(Runnable.class), anyLong(), any(Runnable.class))).thenAnswer(invocation -> {
      ticks.add(invocation.getArgument(1));
      return true;
    });
    api = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    api.when(AdaptApi::scheduler).thenReturn(scheduler);
    body = mock(MobRef.class);
    when(body.isValid()).thenReturn(true);
    when(body.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    golem = mock(GolemHandle.class);
    when(golem.entity()).thenReturn(body);
    brain = mock(GolemBrain.class);
    runtime = mockStatic(GolemancyRuntime.class);
    runtime.when(() -> GolemancyRuntime.brain(body)).thenReturn(Optional.of(brain));
  }

  @AfterEach
  void tearDown() {
    runtime.close();
    api.close();
  }

  @Test
  void leapLaunchesHoldsNavigationAndLandsOnceOnGround() {
    AtomicInteger landed = new AtomicInteger();

    boolean launched = GolemLeap.leap(golem, new Loc(world, 6D, 64D, 0D), 2D, (GolemHandle g) -> landed.incrementAndGet());

    assertThat(launched).isTrue();
    ArgumentCaptor<Vec3> velocity = ArgumentCaptor.forClass(Vec3.class);
    verify(body).setVelocity(velocity.capture());
    assertThat(velocity.getValue().x()).isPositive();
    assertThat(velocity.getValue().y()).isCloseTo(Math.sqrt(2D * 0.08D * 2D), within(1.0E-9D));
    ticks.poll().run();
    when(body.isOnGround()).thenReturn(true);
    ticks.poll().run();
    assertThat(landed).hasValue(0);
    ticks.poll().run();
    assertThat(landed).hasValue(1);
    assertThat(ticks).isEmpty();
    InOrder order = inOrder(brain);
    order.verify(brain).holdNavigation(true);
    order.verify(brain).holdNavigation(false);
  }

  @Test
  void leapRefusesRetiredGolemsAndOtherWorlds() {
    AtomicInteger landed = new AtomicInteger();

    boolean otherWorld = GolemLeap.leap(golem, new Loc(mock(WorldRef.class), 6D, 64D, 0D), 2D, (GolemHandle g) -> landed.incrementAndGet());
    when(golem.isRetired()).thenReturn(true);
    boolean retired = GolemLeap.leap(golem, new Loc(world, 6D, 64D, 0D), 2D, (GolemHandle g) -> landed.incrementAndGet());

    assertThat(otherWorld).isFalse();
    assertThat(retired).isFalse();
    verify(body, never()).setVelocity(any(Vec3.class));
    verify(brain, never()).holdNavigation(true);
    assertThat(landed).hasValue(0);
  }

  @Test
  void launchArcReachesTheTargetHorizontally() {
    Loc from = new Loc(world, 0D, 64D, 0D);
    Loc to = new Loc(world, 4D, 66D, 3D);

    Vec3 launch = GolemLeap.launch(from, to, 1.5D);

    double up = launch.y();
    double airTicks = up / 0.08D + Math.sqrt(2D * 1.5D / 0.08D);
    assertThat(launch.x() * airTicks).isCloseTo(4D, within(1.0E-9D));
    assertThat(launch.z() * airTicks).isCloseTo(3D, within(1.0E-9D));
    assertThat(up * up / (2D * 0.08D)).isCloseTo(3.5D, within(1.0E-9D));
  }
}
