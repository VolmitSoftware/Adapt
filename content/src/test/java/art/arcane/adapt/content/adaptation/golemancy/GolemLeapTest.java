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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
    when(body.velocity()).thenReturn(Vec3.ZERO);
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

  @ParameterizedTest
  @CsvSource({"10.4, 0, 1.5", "15, 0, 1.5", "3, 0, 1.5", "6, 2, 1.5", "6, -3, 2.5", "12, 0, 6", "8, 12, 3"})
  void theLeapLandsOnItsTargetUnderVanillaDrag(double distance, double rise, double apex) {
    Loc from = new Loc(world, 0D, 64D, 0D);
    Loc to = new Loc(world, distance * 0.6D, 64D + rise, distance * 0.8D);

    Vec3 grounded = GolemLeap.launch(from, to, apex, 0.6D);
    Vec3 airborne = GolemLeap.launch(from, to, apex, 1D);

    Vec3 fromGround = new VanillaFlight(from.position(), grounded, true).land(to.y()).position();
    Vec3 fromAir = new VanillaFlight(from.position(), airborne, false).land(to.y()).position();
    assertThat(fromGround.subtract(to.position()).length()).isLessThan(1.0E-6D);
    assertThat(fromAir.subtract(to.position()).length()).isLessThan(1.0E-6D);
  }

  @ParameterizedTest
  @CsvSource({"0, 1.5", "2, 1.5", "0, 6", "12, 3"})
  void theLeapPeaksItsApexAboveTheHigherEnd(double rise, double apex) {
    Loc from = new Loc(world, 0D, 64D, 0D);
    VanillaFlight flight = new VanillaFlight(from.position(), GolemLeap.launch(from, from.add(5D, rise, 0D), apex, 0.6D), true);

    double peak = 0D;
    while (flight.velocity().y() > 0D) {
      flight = flight.tick(Double.NEGATIVE_INFINITY);
      peak = flight.position().y() - 64D;
    }

    assertThat(peak).isBetween(rise + apex, rise + apex + 0.6D);
  }

  @Test
  void aLandedGolemStopsWhereItLanded() {
    AtomicInteger landed = new AtomicInteger();
    GolemLeap.leap(golem, new Loc(world, 6D, 64D, 0D), 2D, (GolemHandle g) -> landed.incrementAndGet());
    when(body.velocity()).thenReturn(new Vec3(0.4D, -0.08D, 0D));
    when(body.isOnGround()).thenReturn(true);

    while (!ticks.isEmpty()) {
      ticks.poll().run();
    }

    assertThat(landed).hasValue(1);
    verify(body).setVelocity(new Vec3(0D, -0.08D, 0D));
  }
}
