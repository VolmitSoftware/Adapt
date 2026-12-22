package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Chronos leading Golemancy, first ability: the clock gesture near your golems runs them at triple speed. */
class OverclockTest {
  private static final Id CLOCK = Id.minecraft("clock");

  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<GolemHandle> golems = new ArrayList<>();
  private final List<EntityRef> scaled = new CopyOnWriteArrayList<>();
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillGolemancy.class));
    bench.player.holding(new FakeItem(CLOCK, 1));
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  @AfterEach
  void stop() {
    runtime.close();
    AdaptPorts.uninstall(TimePort.class);
    bench.close();
  }

  @Test
  void nearbyGolemsWorkThreeTimesFasterAndTheBottlePays() {
    overclock(3);
    GolemHandle near = golem(6.5D);
    GolemHandle far = golem(40.5D);
    bottle(100D);

    assertThat(swap().isCancelled()).isTrue();

    assertThat(GolemWorkSpeed.intervalMultiplier(near)).isCloseTo(1D / 3D, within(0.001D));
    assertThat(GolemWorkSpeed.intervalMultiplier(far)).isEqualTo(1D);
    assertThat(stored()).isCloseTo(70D, within(0.001D));
  }

  @Test
  void theReachIsTwentyFourBlocks() {
    overclock(1);
    GolemHandle edge = golem(0.5D + 23D);
    GolemHandle beyond = golem(0.5D + 25D);
    bottle(100D);

    swap();

    assertThat(GolemWorkSpeed.intervalMultiplier(edge)).isCloseTo(1D / 3D, within(0.001D));
    assertThat(GolemWorkSpeed.intervalMultiplier(beyond)).isEqualTo(1D);
  }

  @Test
  void costsStoredTimeByLevel() {
    overclock(1);
    golem(4.5D);
    bottle(100D);
    swap();
    assertThat(stored()).isCloseTo(55D, within(0.001D));
  }

  @Test
  void aLevelChangeScalesTheWindowAndTheCooldownAfterIt() {
    Overclock ability = overclock(1);

    assertThat(ability.durationMillis(1)).isEqualTo(15_000L);
    assertThat(ability.durationMillis(2)).isEqualTo(20_000L);
    assertThat(ability.durationMillis(3)).isEqualTo(30_000L);
    assertThat(ability.cooldownMillis(1) - ability.durationMillis(1)).isEqualTo(60_000L);
    assertThat(ability.cooldownMillis(2) - ability.durationMillis(2)).isEqualTo(45_000L);
    assertThat(ability.cooldownMillis(3) - ability.durationMillis(3)).isEqualTo(30_000L);
  }

  @Test
  void cooldownStartsWhenTheOverclockEnds() {
    Overclock ability = overclock(3);
    golem(4.5D);
    bottle(200D);

    swap();

    assertThat(ability.cooldownMillis(3)).isEqualTo(ability.durationMillis(3) + 30_000L);
    assertThat(bench.ready(ability)).isFalse();
    assertThat(swap().isCancelled()).isFalse();
    assertThat(stored()).isCloseTo(170D, within(0.001D));
  }

  @Test
  void tickScalingWhereAvailable() {
    clockScaling();
    overclock(2);
    FakeMob body = body(5.5D);
    body.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.2D);
    golem(body);
    bottle(100D);

    swap();
    bench.advance(1);

    assertThat(scaled).containsExactly(body);
    assertThat(body.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.2D, within(1.0E-9D));
  }

  @Test
  void attributeFallbackElsewhere() {
    overclock(2);
    FakeMob body = body(5.5D);
    body.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.2D);
    body.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    golem(body);
    bottle(100D);

    swap();
    bench.advance(1);

    assertThat(scaled).isEmpty();
    assertThat(body.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.4D, within(1.0E-9D));
    assertThat(body.attributeValue(Attributes.ATTACK_DAMAGE)).isCloseTo(15D, within(1.0E-9D));

    bench.advance(20 * 20 + 2);

    assertThat(body.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.2D, within(1.0E-9D));
    assertThat(body.attributeValue(Attributes.ATTACK_DAMAGE)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void workIntervalIsThreeTimesFaster() {
    overclock(1);
    GolemHandle near = golem(4.5D);
    bottle(100D);

    swap();

    assertThat(GolemWorkSpeed.intervalMultiplier(near)).isCloseTo(1D / 3D, within(1.0E-9D));
  }

  @Test
  void withoutBottleTimeOrGolemsNothingIsSpentOrSped() {
    overclock(3);
    bottle(100D);
    assertThat(swap().isCancelled()).isTrue();
    assertThat(stored()).isCloseTo(100D, within(0.001D));
    assertThat(bench.player.actionBars()).last().asString().contains("No golems");

    GolemHandle near = golem(4.5D);
    bottle(29D);
    assertThat(swap().isCancelled()).isTrue();

    assertThat(GolemWorkSpeed.intervalMultiplier(near)).isEqualTo(1D);
    assertThat(stored()).isCloseTo(29D, within(0.001D));
    assertThat(bench.player.actionBars()).last().asString().contains("30");
  }

  @Test
  void withoutTimeLordAMutatedChronosCannotOverclock() {
    bench.kit.mutate("chronos", "golemancy");
    bench.kit.learn("chronos", "golemancy", AbilitySlot.FIRST, 3);
    GolemHandle near = golem(4.5D);
    bottle(100D);

    swap();

    assertThat(GolemWorkSpeed.intervalMultiplier(near)).isEqualTo(1D);
    assertThat(stored()).isCloseTo(100D, within(0.001D));
  }

  @Test
  void nothingHappensWithoutTheMutation() {
    GolemHandle near = golem(4.5D);
    bottle(100D);

    assertThat(swap().isCancelled()).isFalse();

    assertThat(GolemWorkSpeed.intervalMultiplier(near)).isEqualTo(1D);
    assertThat(stored()).isCloseTo(100D, within(0.001D));
  }

  @Test
  void theCooldownStopsASecondOverclockAndItsBottleCharge() {
    overclock(3);
    golem(4.5D);
    bottle(200D);

    swap();
    assertThat(swap().isCancelled()).isFalse();

    assertThat(stored()).isCloseTo(170D, within(0.001D));
  }

  private Overclock overclock(int level) {
    bench.ability("chronos", "golemancy", AbilitySlot.FIRST, level);
    bench.upgrade("chronos", TimeLord.class, 1);
    return bench.handler("chronos", "golemancy", Overclock.class);
  }

  private FakeMob body(double x) {
    return FakeMob.at(bench.world, Id.minecraft("iron_golem"), x, SignatureBench.Y, 0.5D);
  }

  private GolemHandle golem(double x) {
    return golem(body(x));
  }

  private GolemHandle golem(FakeMob body) {
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.entity()).thenReturn(body);
    golems.add(handle);
    return handle;
  }

  private void bottle(double seconds) {
    bench.player.inventory().setItem(9, ChronoTimeBottle.withStoredSeconds(seconds));
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(9));
  }

  private PlayerSwapHandItemsEvent swap() {
    bench.player.setSneaking(true);
    PlayerSwapHandItemsEvent swap = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    bench.player.setSneaking(false);
    return swap;
  }

  private void clockScaling() {
    AdaptPorts.install(TimePort.class, new TimePort() {
      @Override
      public boolean entitiesAvailable() {
        return true;
      }

      @Override
      public boolean scale(EntityRef entity, double factor, int ticks) {
        scaled.add(entity);
        return true;
      }
    });
  }
}
