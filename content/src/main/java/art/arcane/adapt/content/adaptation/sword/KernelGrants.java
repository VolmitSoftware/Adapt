package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Keeps one movement kernel granted to each online player its tuning function accepts, and hears the ticks the
 * server accepted. Does nothing where {@link MotionPort#available()} is false.
 */
public final class KernelGrants {
  private static final double ARRIVAL_SLACK_SQUARED = 2.25D;
  private final Id kernel;
  private final Function<PlayerRef, MotionTuning> tuning;
  private final Map<UUID, MotionTuning> granted = new ConcurrentHashMap<>();
  private final Map<UUID, PlayerRef> players = new ConcurrentHashMap<>();
  private @Nullable MotionListener listener;
  private @Nullable Predicate<PlayerRef> armedWhile;
  private Subscription subscription = Subscription.NONE;
  private boolean subscribed;

  /** A kernel the server only pushes through {@link #push}. */
  public KernelGrants(Id kernel) {
    this(kernel, (PlayerRef player) -> null);
  }

  /** {@code tuning} returns null for a player who may not use the kernel now. */
  public KernelGrants(Id kernel, Function<PlayerRef, MotionTuning> tuning) {
    this.kernel = Objects.requireNonNull(kernel, "kernel");
    this.tuning = Objects.requireNonNull(tuning, "tuning");
    MotionLedger.onReset(this, (KernelGrants grants, PlayerRef player) -> grants.forget(player.uuid()));
  }

  public static boolean available() {
    return MotionLedger.port().available();
  }

  public Id kernel() {
    return kernel;
  }

  public KernelGrants onAct(MotionListener heard) {
    this.listener = Objects.requireNonNull(heard, "heard");
    return this;
  }

  /**
   * Keeps one charge on the kernel while {@code armed} accepts the player and none otherwise, for kernels that act
   * only with a charge; refreshed on every sync and by {@link #arm(PlayerRef)}.
   */
  public KernelGrants armedWhile(Predicate<PlayerRef> armed) {
    this.armedWhile = Objects.requireNonNull(armed, "armed");
    return this;
  }

  /** Re-arms or disarms the player's kernel now, keeping its cooldown. */
  public void arm(PlayerRef player) {
    MotionPort port = MotionLedger.port();
    Predicate<PlayerRef> armed = armedWhile;
    if (armed == null || !port.available() || !granted.containsKey(player.uuid())) {
      return;
    }
    int wanted = armed.test(player) ? 1 : 0;
    MotionState state = port.state(player, kernel);
    if (state.charges() != wanted) {
      port.charge(player, kernel, wanted, state.cooldownTicks());
    }
  }

  /** Whether the player holds the kernel now. */
  public boolean granted(PlayerRef player) {
    return granted.containsKey(player.uuid());
  }

  /** Whether the player holds the kernel with a charge on it, so their client may act on it alone. */
  public boolean armed(PlayerRef player) {
    return granted(player) && MotionLedger.port().state(player, kernel).charges() > 0;
  }

  /** Grants, retunes or revokes the kernel for every online player. */
  public synchronized void sync() {
    MotionPort port = MotionLedger.port();
    if (!port.available()) {
      return;
    }
    if (!subscribed && listener != null) {
      subscription = port.onAct(kernel, listener);
      subscribed = true;
    }
    Set<UUID> online = new HashSet<>();
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      online.add(player.uuid());
      sync(port, player);
    }
    granted.keySet().removeIf((UUID id) -> !online.contains(id));
    players.keySet().removeIf((UUID id) -> !online.contains(id));
  }

  /** Grants, retunes or revokes the kernel for one player. */
  public void sync(PlayerRef player) {
    MotionPort port = MotionLedger.port();
    if (port.available()) {
      sync(port, player);
    }
  }

  /** Queues {@code charges} for the player; for kernels that spend server-granted charges. */
  public boolean charge(PlayerRef player, int charges) {
    MotionPort port = MotionLedger.port();
    if (!port.available() || !granted.containsKey(player.uuid())) {
      return false;
    }
    port.charge(player, kernel, charges, 0);
    return true;
  }

  /**
   * Plays a server-decided push on the player's client at once: tunes the queued kernel to {@code velocity} and
   * grants one charge. False where the kernel cannot run, and the caller pushes the player as before.
   */
  public boolean push(PlayerRef player, Vec3 velocity) {
    return push(player, velocity, 1);
  }

  /** As {@link #push(PlayerRef, Vec3)}, holding the velocity without gravity for {@code ticks} ticks. */
  public boolean push(PlayerRef player, Vec3 velocity, int ticks) {
    return push(player, velocity, ticks, false);
  }

  private boolean push(PlayerRef player, Vec3 velocity, int ticks, boolean stop) {
    MotionPort port = MotionLedger.port();
    if (!port.available()) {
      return false;
    }
    MotionTuning pushed = new MotionTuning(1, Map.of(SwordsKernels.VX, velocity.x(), SwordsKernels.VY, velocity.y(),
        SwordsKernels.VZ, velocity.z(), SwordsKernels.TICKS, (double) Math.max(1, ticks),
        SwordsKernels.STOP, stop ? 1D : 0D));
    port.grant(player, kernel, pushed);
    granted.put(player.uuid(), pushed);
    players.put(player.uuid(), player);
    port.charge(player, kernel, 1, 0);
    return true;
  }

  /**
   * Moves the player to {@code destination} as a short predicted dash of at least two ticks that ends at a standstill;
   * if they have not arrived a few ticks later the server puts them there. False where the kernel cannot run, and the
   * caller teleports as before.
   */
  public boolean moveTo(PlayerRef player, Loc destination, int ticks) {
    int length = Math.max(2, ticks);
    Vec3 gap = destination.position().subtract(player.location().position());
    if (!push(player, gap.multiply(1D / length), length, true)) {
      return false;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && !player.isDead()
          && player.location().position().distanceSquared(destination.position()) > ARRIVAL_SLACK_SQUARED) {
        player.teleport(destination, TeleportCause.PLUGIN);
      }
    }, length + 3);
    return true;
  }

  /** Forgets the player's grant; the next sync grants again when the tuning allows it. */
  public void forget(UUID player) {
    granted.remove(player);
    players.remove(player);
  }

  /** Revokes every grant and stops listening. */
  public synchronized void close() {
    subscription.cancel();
    subscription = Subscription.NONE;
    subscribed = false;
    MotionPort port = MotionLedger.port();
    for (PlayerRef player : players.values()) {
      port.revoke(player, kernel);
    }
    granted.clear();
    players.clear();
  }

  private void sync(MotionPort port, PlayerRef player) {
    MotionTuning wanted = tuning.apply(player);
    UUID id = player.uuid();
    if (wanted == null) {
      if (granted.remove(id) != null) {
        port.revoke(player, kernel);
      }
      players.remove(id);
      return;
    }
    if (!wanted.equals(granted.get(id))) {
      port.grant(player, kernel, wanted);
      granted.put(id, wanted);
      players.put(id, player);
    }
    arm(player);
  }
}
