package art.arcane.adapt.engine.damage;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.engine.ComponentRegistrar;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Pins the order Agility's fall handlers rely on: a component's HIGH damage handler runs on the bus before the
 * dispatcher's HIGHEST pass whatever order the components were registered in, a HIGH cancel keeps HIGHEST
 * handlers away, and two HIGH handlers run in registration order.
 */
class DamagePriorityOrderTest {
  static final List<String> CALLS = new ArrayList<>();

  public abstract static class HighestRoll implements Adaptation<AdaptationConfig> {
    @Handle(priority = EventPriority.HIGHEST)
    public void on(EntityDamageEvent event) {
      CALLS.add("highest");
    }

    @Override
    public Id getId() {
      return Id.adapt("test/highest-roll");
    }
  }

  public abstract static class HighCatch implements Adaptation<AdaptationConfig> {
    @Handle(priority = EventPriority.HIGH)
    public void on(EntityDamageEvent event) {
      CALLS.add("high-catch");
      event.setCancelled(true);
    }

    @Override
    public Id getId() {
      return Id.adapt("test/high-catch");
    }
  }

  public abstract static class HighWatch implements Adaptation<AdaptationConfig> {
    @Handle(priority = EventPriority.HIGH)
    public void on(EntityDamageEvent event) {
      CALLS.add("high-watch");
    }

    @Override
    public Id getId() {
      return Id.adapt("test/high-watch");
    }
  }

  private AdaptEventBus bus;
  private ComponentRegistrar registrar;

  @BeforeEach
  void setUp() {
    TestCores.install();
    bus = new AdaptEventBus((owner, event, error) -> {
      throw new AssertionError(error);
    });
    registrar = new ComponentRegistrar(bus);
    CALLS.clear();
  }

  @AfterEach
  void tearDown() {
    registrar.unregisterAll();
    TestCores.clear();
    CALLS.clear();
  }

  @Test
  void aHighCancelRegisteredAfterAHighestHandlerStillKeepsItAway() {
    registrar.register(mock(HighestRoll.class, CALLS_REAL_METHODS));
    registrar.register(mock(HighCatch.class, CALLS_REAL_METHODS));

    EntityDamageEvent fall = bus.post(fall());

    assertThat(CALLS).containsExactly("high-catch");
    assertThat(fall.isCancelled()).isTrue();
  }

  @Test
  void highRunsBeforeHighestInEitherRegistrationOrder() {
    registrar.register(mock(HighestRoll.class, CALLS_REAL_METHODS));
    registrar.register(mock(HighWatch.class, CALLS_REAL_METHODS));
    bus.post(fall());
    List<String> highestFirst = List.copyOf(CALLS);
    registrar.unregisterAll();
    CALLS.clear();

    registrar.register(mock(HighWatch.class, CALLS_REAL_METHODS));
    registrar.register(mock(HighestRoll.class, CALLS_REAL_METHODS));
    bus.post(fall());

    assertThat(highestFirst).containsExactly("high-watch", "highest");
    assertThat(CALLS).containsExactly("high-watch", "highest");
  }

  @Test
  void twoHighHandlersRunInRegistrationOrder() {
    registrar.register(mock(HighWatch.class, CALLS_REAL_METHODS));
    registrar.register(mock(HighCatch.class, CALLS_REAL_METHODS));
    bus.post(fall());
    List<String> watchFirst = List.copyOf(CALLS);
    registrar.unregisterAll();
    CALLS.clear();

    registrar.register(mock(HighCatch.class, CALLS_REAL_METHODS));
    registrar.register(mock(HighWatch.class, CALLS_REAL_METHODS));
    bus.post(fall());

    assertThat(watchFirst).containsExactly("high-watch", "high-catch");
    assertThat(CALLS).containsExactly("high-catch");
  }

  private static EntityDamageEvent fall() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.health()).thenReturn(20D);
    return new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), 6D, null);
  }
}
