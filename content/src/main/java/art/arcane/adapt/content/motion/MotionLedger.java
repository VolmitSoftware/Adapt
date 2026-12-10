package art.arcane.adapt.content.motion;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.event.AdaptationUnlearnEvent;
import art.arcane.adapt.api.event.CatalogChangedEvent;
import art.arcane.adapt.api.event.SkillMutateEvent;
import art.arcane.adapt.api.event.SkillUnmutateEvent;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerRespawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Every movement kernel content grants goes through {@link #port()}, which remembers what each player holds. A player's
 * kernels and charges are all revoked when they die, respawn, change world or quit, when they unlearn, mutate or unmutate,
 * and for everyone when the catalog changes (an adaptation or skill was disabled) or Adapt stops. After a revoke the
 * registered resets run, so caches forget the player and abilities the player still has grant again on their next pass.
 * A kernel revoked while cooling down keeps the rest of its cooldown when it is granted again, until Adapt stops.
 */
public final class MotionLedger {
  private static final long TICK_MILLIS = 50L;
  private static final Map<UUID, Set<Id>> HELD = new ConcurrentHashMap<>();
  private static final Map<UUID, Map<Id, Long>> COOLING = new ConcurrentHashMap<>();
  private static final Map<Object, BiConsumer<Object, PlayerRef>> RESETS = new WeakHashMap<>();
  private static final MotionPort PORT = new Recording();
  private static final Object LISTENER = new Listener();
  private static volatile boolean subscribed;

  private MotionLedger() {
  }

  /** The motion port that records grants; use it wherever content grants, charges or revokes a kernel. */
  public static MotionPort port() {
    subscribe();
    return PORT;
  }

  /**
   * Runs {@code reset} with {@code owner} and the player each time that player's kernels are revoked, until
   * {@code owner} is collected. {@code reset} must not hold {@code owner} itself; it gets it as its first argument.
   */
  @SuppressWarnings("unchecked")
  public static <T> void onReset(T owner, BiConsumer<T, PlayerRef> reset) {
    synchronized (RESETS) {
      RESETS.put(owner, (BiConsumer<Object, PlayerRef>) (BiConsumer<?, PlayerRef>) reset);
    }
    subscribe();
  }

  /** The kernels the player holds through content. */
  public static Set<Id> held(UUID player) {
    Set<Id> held = HELD.get(player);
    return held == null ? Set.of() : Set.copyOf(held);
  }

  /** Revokes every kernel the player holds and runs the resets. */
  public static void reset(PlayerRef player) {
    Set<Id> held = HELD.remove(player.uuid());
    MotionPort current = MotionPort.current();
    if (held != null && current.available()) {
      for (Id kernel : held) {
        remember(current, player, kernel);
        current.revoke(player, kernel);
      }
    }
    List<Map.Entry<Object, BiConsumer<Object, PlayerRef>>> resets;
    synchronized (RESETS) {
      resets = new ArrayList<>(RESETS.entrySet());
    }
    for (Map.Entry<Object, BiConsumer<Object, PlayerRef>> entry : resets) {
      entry.getValue().accept(entry.getKey(), player);
    }
  }

  /** Resets every online player on their own thread. */
  public static void resetAll() {
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      AdaptApi.scheduler().runEntity(player, () -> reset(player));
    }
  }

  private static void subscribe() {
    if (subscribed) {
      return;
    }
    synchronized (MotionLedger.class) {
      if (!subscribed) {
        AdaptApi.events().subscribe(LISTENER);
        subscribed = true;
      }
    }
  }

  private static void record(PlayerRef player, Id kernel) {
    HELD.computeIfAbsent(player.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet()).add(kernel);
  }

  /** Notes when the kernel's cooldown ends so a later grant resumes it. */
  private static void remember(MotionPort current, PlayerRef player, Id kernel) {
    long now = AdaptApi.clock().millis();
    COOLING.values().forEach((Map<Id, Long> ends) -> ends.values().removeIf((Long end) -> end <= now));
    COOLING.values().removeIf(Map::isEmpty);
    int cooldown = current.state(player, kernel).cooldownTicks();
    if (cooldown > 0) {
      COOLING.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>())
          .put(kernel, now + (cooldown * TICK_MILLIS));
    }
  }

  /** Puts back the cooldown a freshly granted kernel had left when it was revoked. */
  private static void resume(MotionPort current, PlayerRef player, Id kernel) {
    Map<Id, Long> ends = COOLING.get(player.uuid());
    Long end = ends == null ? null : ends.remove(kernel);
    if (end == null) {
      return;
    }
    long left = end - AdaptApi.clock().millis();
    int ticks = (int) Math.min(Integer.MAX_VALUE, (left + TICK_MILLIS - 1L) / TICK_MILLIS);
    if (ticks > 0) {
      current.charge(player, kernel, current.state(player, kernel).charges(), ticks);
    }
  }

  private static void forget(PlayerRef player, Id kernel) {
    Set<Id> held = HELD.get(player.uuid());
    if (held != null) {
      held.remove(kernel);
      if (held.isEmpty()) {
        HELD.remove(player.uuid(), held);
      }
    }
  }

  /** The lifecycle events that end a player's kernels. */
  public static final class Listener {
    Listener() {
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PlayerQuitEvent e) {
      reset(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PlayerDeathEvent e) {
      reset(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PlayerRespawnEvent e) {
      reset(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PlayerChangedWorldEvent e) {
      reset(e.player());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(AdaptationUnlearnEvent e) {
      if (e.level() <= 0) {
        reset(e.player());
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(SkillMutateEvent e) {
      reset(e.player());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(SkillUnmutateEvent e) {
      reset(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(CatalogChangedEvent e) {
      resetAll();
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(AdaptStoppingEvent e) {
      for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
        reset(player);
      }
      COOLING.clear();
    }
  }

  /** Passes every call to the current platform port and keeps {@link #HELD} in step with grants and revokes. */
  private static final class Recording implements MotionPort {
    @Override
    public boolean available() {
      return MotionPort.current().available();
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      MotionPort current = MotionPort.current();
      if (current.available()) {
        Set<Id> held = HELD.get(player.uuid());
        boolean fresh = held == null || !held.contains(kernel);
        record(player, kernel);
        current.grant(player, kernel, tuning);
        if (fresh) {
          resume(current, player, kernel);
        }
      }
    }

    @Override
    public void revoke(PlayerRef player, Id kernel) {
      forget(player, kernel);
      MotionPort current = MotionPort.current();
      remember(current, player, kernel);
      current.revoke(player, kernel);
    }

    @Override
    public MotionState state(PlayerRef player, Id kernel) {
      return MotionPort.current().state(player, kernel);
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
      MotionPort.current().charge(player, kernel, charges, cooldownTicks);
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks, Vec3 memory) {
      MotionPort.current().charge(player, kernel, charges, cooldownTicks, memory);
    }

    @Override
    public boolean enter(PlayerRef player, Id kernel, int phase, Vec3 memory) {
      return MotionPort.current().enter(player, kernel, phase, memory);
    }

    @Override
    public boolean impulse(PlayerRef player, Vec3 velocity) {
      return MotionPort.current().impulse(player, velocity);
    }

    @Override
    public Subscription onAct(Id kernel, MotionListener listener) {
      return MotionPort.current().onAct(kernel, listener);
    }

    @Override
    public boolean mount(PlayerRef player, EntityRef mount) {
      return MotionPort.current().mount(player, mount);
    }
  }
}
