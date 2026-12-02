package art.arcane.adapt.content.adaptation.agility.motion;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who holds a movement kernel and at which tuning. Several adaptations can grant the same kernel; the player runs it
 * at the tuning of the highest level among them, and it is revoked only when none grants it. Everything here does
 * nothing where {@link MotionPort#available()} is false.
 */
public final class MotionGrant {
  private static final Map<Id, MotionGrant> GRANTS = new ConcurrentHashMap<>();

  static {
    MotionLedger.onReset(GRANTS, (Map<Id, MotionGrant> grants, PlayerRef player) -> {
      for (MotionGrant grant : grants.values()) {
        grant.forget(player.uuid());
      }
    });
  }

  private final Id kernel;
  private final Map<UUID, Map<Id, MotionTuning>> owners = new ConcurrentHashMap<>();
  private final Map<UUID, MotionTuning> sent = new ConcurrentHashMap<>();
  private final Map<Id, MotionListener> listeners = new ConcurrentHashMap<>();
  private volatile Subscription subscription;
  /** The port the subscription and the sent grants belong to; a new port (Adapt restarted) starts both over. */
  private volatile MotionPort port;

  private MotionGrant(Id kernel) {
    this.kernel = kernel;
  }

  /** The shared grant of {@code kernel}. */
  public static MotionGrant of(Id kernel) {
    return GRANTS.computeIfAbsent(Objects.requireNonNull(kernel, "kernel"), MotionGrant::new);
  }

  /** Whether the platform runs kernels, so the modded path is the one to take. */
  public static boolean live() {
    return MotionLedger.port().available();
  }

  public Id kernel() {
    return kernel;
  }

  /** Whether the player runs this kernel. */
  public boolean granted(UUID player) {
    return sent.containsKey(player);
  }

  public boolean hasGrants() {
    return !sent.isEmpty();
  }

  /** The level the player runs the kernel at, 0 when it is not granted. */
  public int level(UUID player) {
    MotionTuning tuning = sent.get(player);
    return tuning == null ? 0 : tuning.level();
  }

  /** {@code owner} hears every accepted tick of the kernel, replacing what it registered before. */
  public void onAct(Id owner, MotionListener listener) {
    listeners.put(Objects.requireNonNull(owner, "owner"), Objects.requireNonNull(listener, "listener"));
  }

  /** {@code owner} grants the kernel at {@code tuning}, or withdraws its grant at level 0. */
  public void sync(PlayerRef player, Id owner, MotionTuning tuning) {
    if (!live()) {
      return;
    }
    subscribe();
    UUID id = player.uuid();
    if (tuning.level() <= 0) {
      Map<Id, MotionTuning> held = owners.get(id);
      if (held != null) {
        held.remove(owner);
      }
    } else {
      owners.computeIfAbsent(id, key -> new ConcurrentHashMap<>()).put(owner, tuning);
    }
    resolve(player);
  }

  public MotionState state(PlayerRef player) {
    return live() ? MotionLedger.port().state(player, kernel) : MotionState.IDLE;
  }

  /** Sets the player's charges and cooldown on the kernel; the kernel's phase is left alone. */
  public void charge(PlayerRef player, int charges, int cooldownTicks) {
    if (live() && sent.containsKey(player.uuid())) {
      MotionLedger.port().charge(player, kernel, charges, cooldownTicks);
    }
  }

  /** Keeps one charge on the kernel while {@code armed}, none otherwise, for kernels the server gates. */
  public void arm(PlayerRef player, boolean armed) {
    int wanted = armed ? 1 : 0;
    if (live() && sent.containsKey(player.uuid()) && state(player).charges() != wanted) {
      MotionLedger.port().charge(player, kernel, wanted, 0);
    }
  }

  /** Forgets a player who left; the platform drops its own state with the player. */
  public void forget(UUID player) {
    owners.remove(player);
    sent.remove(player);
  }

  /** Withdraws everything {@code owner} granted and its listener, as an adaptation does when it unregisters. */
  public void clear(Id owner) {
    listeners.remove(owner);
    for (Map.Entry<UUID, Map<Id, MotionTuning>> held : owners.entrySet()) {
      if (held.getValue().remove(owner) != null) {
        PlayerRef player = AdaptApi.platform().host().player(held.getKey());
        if (player != null) {
          AdaptApi.scheduler().runEntity(player, () -> resolve(player));
        }
      }
    }
    if (listeners.isEmpty()) {
      Subscription current = subscription;
      subscription = null;
      if (current != null) {
        current.cancel();
      }
    }
  }

  private void resolve(PlayerRef player) {
    UUID id = player.uuid();
    Map<Id, MotionTuning> held = owners.get(id);
    MotionTuning best = null;
    if (held != null) {
      for (MotionTuning tuning : held.values()) {
        if (best == null || tuning.level() > best.level()) {
          best = tuning;
        }
      }
    }
    if (best == null) {
      owners.remove(id);
      if (sent.remove(id) != null) {
        MotionLedger.port().revoke(player, kernel);
      }
      return;
    }
    MotionTuning before = sent.put(id, best);
    if (!best.equals(before)) {
      MotionLedger.port().grant(player, kernel, best);
    }
  }

  private void subscribe() {
    MotionPort current = MotionPort.current();
    if (port != current) {
      synchronized (this) {
        if (port != current) {
          Subscription stale = subscription;
          subscription = null;
          if (stale != null) {
            stale.cancel();
          }
          sent.clear();
          port = current;
        }
      }
    }
    if (subscription != null || listeners.isEmpty()) {
      return;
    }
    synchronized (this) {
      if (subscription == null) {
        subscription = MotionLedger.port().onAct(kernel, (PlayerRef player, MotionResult result) -> {
          for (MotionListener listener : listeners.values()) {
            listener.acted(player, result);
          }
        });
      }
    }
  }
}
