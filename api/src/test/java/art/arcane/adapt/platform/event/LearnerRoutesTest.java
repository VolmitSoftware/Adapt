package art.arcane.adapt.platform.event;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.LearnerRoutes.OptIn.Actor;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class LearnerRoutesTest {
  private static final int ABILITIES = 12;
  private static final int HANDLERS = 80;

  private enum Effect { NONE, CANCEL, RESTORE, TEACH_VICTIM, REMOVE_LATER, NEST }

  private record Spec(int id, EventPriority priority, Actor actor, String ability, boolean ignoreCancelled,
                      Effect effect) {
  }

  /** One bus with its own learners. Without routes every handler checks its participant itself. */
  private static final class Arena {
    private final List<String> calls = new ArrayList<>();
    private final Map<UUID, Set<String>> learned = new HashMap<>();
    private final Map<UUID, LearnerRoutes> routes = new HashMap<>();
    private final List<Subscription> subscriptions = new ArrayList<>();
    private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> calls.add("failed " + error));
    private final boolean routed;
    private int depth;
    private int checks;

    private Arena(boolean routed) {
      this.routed = routed;
    }

    private void learn(UUID player, String ability) {
      LearnerRoutes previous = routes.remove(player);
      if (previous != null) {
        previous.invalidate();
      }
      learned.computeIfAbsent(player, ignored -> new HashSet<>()).add(ability);
      routes.put(player, new LearnerRoutes(Set.copyOf(learned.get(player))::contains));
    }

    private void add(Spec spec) {
      EventListener<AdaptEvent> listener = spec.actor() == null ? event -> run(spec, event) : new Gated(this, spec);
      Class<? extends AdaptEvent> type = spec.actor() == Actor.DAMAGER || spec.id() % 2 == 0
          ? EntityDamageByEntityEvent.class : EntityDamageEvent.class;
      subscriptions.add(register(type, spec, listener));
    }

    private <E extends AdaptEvent> Subscription register(Class<E> type, Spec spec, EventListener<AdaptEvent> listener) {
      return bus.register(this, type, spec.priority(), spec.ignoreCancelled(), listener);
    }

    private void run(Spec spec, AdaptEvent event) {
      EntityDamageByEntityEvent hit = (EntityDamageByEntityEvent) event;
      calls.add(depth + ":" + spec.id());
      switch (spec.effect()) {
        case NONE -> {
        }
        case CANCEL -> hit.setCancelled(true);
        case RESTORE -> hit.setCancelled(false);
        case TEACH_VICTIM -> {
          if (hit.entity() instanceof PlayerRef victim) {
            learn(victim.uuid(), "ability-" + spec.id() % ABILITIES);
          }
        }
        case REMOVE_LATER -> subscriptions.get((spec.id() + 7) % HANDLERS).unregister();
        case NEST -> {
          if (depth == 0) {
            depth++;
            bus.post(hit(hit.damager(), hit.entity()));
            depth--;
          }
        }
      }
    }
  }

  private record Gated(Arena arena, Spec spec) implements GameplayListener, LearnerRoutes.Listener {
    @Override
    public String ability() {
      return "unknown-" + spec.id();
    }

    @Override
    public String slot() {
      return spec.ability();
    }

    @Override
    public Actor actor() {
      return spec.actor();
    }

    @Override
    public LearnerRoutes routes(UUID player) {
      return arena.routed ? arena.routes.get(player) : null;
    }

    @Override
    public void handle(AdaptEvent event) {
      arena.checks++;
      PlayerRef player = spec.actor().player(event);
      if (player == null) {
        return;
      }
      LearnerRoutes routes = arena.routes.get(player.uuid());
      if (routes == null || routes.mayHave(ability()) || routes.mayHave(slot())) {
        arena.run(spec, event);
      }
    }
  }

  private static final class Step extends PlayerEvent {
    private Step(PlayerRef player) {
      super(player);
    }
  }

  private record Recorder(String name, List<String> calls) implements GameplayListener, LearnerRoutes.Listener {
    @Override
    public String ability() {
      return name;
    }

    @Override
    public boolean recordsSkipped() {
      return true;
    }

    @Override
    public LearnerRoutes routes(UUID player) {
      return new LearnerRoutes("learned"::equals);
    }

    @Override
    public void handle(AdaptEvent event) {
      calls.add(name);
    }
  }

  private static final class Retired implements GameplayListener, LearnerRoutes.Listener {
    private final LearnerRoutes routes;

    private Retired(LearnerRoutes routes) {
      this.routes = routes;
    }

    @Override
    public String ability() {
      return "retired";
    }

    @Override
    public LearnerRoutes routes(UUID player) {
      return routes;
    }

    @Override
    public void handle(AdaptEvent event) {
    }
  }

  @Test
  void routedHitsRunTheSameHandlersInTheSameOrderAsUnroutedOnes() {
    long routedChecks = 0L;
    long plainChecks = 0L;
    for (int seed = 0; seed < 400; seed++) {
      Random random = new Random(seed);
      EntityRef attacker = random.nextInt(4) == 0 ? entity(EntityRef.class) : entity(PlayerRef.class);
      EntityRef victim = random.nextInt(4) == 0 ? entity(EntityRef.class) : entity(PlayerRef.class);
      Arena routed = new Arena(true);
      Arena plain = new Arena(false);
      for (int ability = 0; ability < 3; ability++) {
        String name = "ability-" + random.nextInt(ABILITIES);
        UUID learner = random.nextBoolean() ? attacker.uuid() : victim.uuid();
        routed.learn(learner, name);
        plain.learn(learner, name);
      }
      for (int id = 0; id < HANDLERS; id++) {
        int role = random.nextInt(5);
        Spec spec = new Spec(id, EventPriority.at(random.nextInt(EventPriority.values().length)),
            role == 0 ? null : role < 3 ? Actor.DAMAGER : Actor.VICTIM, "ability-" + random.nextInt(ABILITIES),
            random.nextInt(3) > 0, random.nextInt(4) > 0 ? Effect.NONE : Effect.values()[random.nextInt(6)]);
        routed.add(spec);
        plain.add(spec);
      }
      for (int post = 0; post < 3; post++) {
        EntityDamageByEntityEvent first = hit(attacker, victim);
        EntityDamageByEntityEvent second = hit(attacker, victim);
        if (seed % 2 == 0) {
          routed.bus.post(first);
          plain.bus.post(second);
        } else {
          for (EventPriority priority : EventPriority.values()) {
            routed.bus.post(first, priority);
            plain.bus.post(second, priority);
          }
        }
        assertThat(routed.calls).as("seed " + seed).isEqualTo(plain.calls);
        assertThat(first.isCancelled()).as("seed " + seed).isEqualTo(second.isCancelled());
      }
      routedChecks += routed.checks;
      plainChecks += plain.checks;
    }
    assertThat(routedChecks).isLessThan(plainChecks);
  }

  @Test
  void theFirstRecorderThatSeesTheEventStaysAtEachPriority() {
    AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> {
      throw new AssertionError(error);
    });
    List<String> calls = new ArrayList<>();
    bus.register(this, Step.class, EventPriority.LOW, true, new Recorder("low-not-cancelled", calls));
    bus.register(this, Step.class, EventPriority.LOW, false, event -> event.setCancelled(false));
    bus.register(this, Step.class, EventPriority.LOW, false, new Recorder("low", calls));
    bus.register(this, Step.class, EventPriority.LOW, false, new Recorder("low-again", calls));
    bus.register(this, Step.class, EventPriority.HIGH, false, new Recorder("high", calls));
    bus.register(this, Step.class, EventPriority.HIGH, false, new Recorder("high-again", calls));
    bus.register(this, Step.class, EventPriority.HIGH, false, new Recorder("learned", calls));
    Step cancelled = new Step(Stubs.player());
    cancelled.setCancelled(true);

    bus.post(cancelled);

    assertThat(calls).containsExactly("low", "high", "learned");
  }

  @Test
  void aPlayersRoutesDoNotKeepARetiredListener() throws InterruptedException {
    LearnerRoutes routes = new LearnerRoutes(name -> true);
    WeakReference<Object> listener = postAndRetire(routes);
    for (int i = 0; i < 100 && listener.get() != null; i++) {
      System.gc();
      Thread.sleep(10L);
    }
    assertThat(listener.get()).isNull();
    assertThat(routes.mayHave("retired")).isTrue();
  }

  private static WeakReference<Object> postAndRetire(LearnerRoutes routes) {
    AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> {
      throw new AssertionError(error);
    });
    Object owner = new Object();
    Retired listener = new Retired(routes);
    bus.register(owner, Step.class, EventPriority.NORMAL, false, listener);
    bus.post(new Step(Stubs.player()));
    bus.unregisterAll(owner);
    return new WeakReference<>(listener);
  }

  private static EntityDamageByEntityEvent hit(EntityRef attacker, EntityRef victim) {
    return new EntityDamageByEntityEvent(victim, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, null);
  }

  private static EntityRef entity(Class<? extends EntityRef> type) {
    UUID id = UUID.randomUUID();
    return (EntityRef) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
        (proxy, method, arguments) -> switch (method.getName()) {
          case "uuid" -> id;
          case "hashCode" -> id.hashCode();
          case "equals" -> proxy == arguments[0];
          case "toString" -> type.getSimpleName();
          default -> throw new UnsupportedOperationException(method.getName());
        });
  }
}
