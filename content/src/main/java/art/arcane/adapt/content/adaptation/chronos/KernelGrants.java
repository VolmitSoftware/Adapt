package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who may use one movement kernel, kept in step with the server's own view: a grant goes out only when the tuning
 * changed, a null tuning revokes, and the listener is attached the first time the port is there.
 */
public final class KernelGrants {
  private final Id kernel;
  private final @Nullable MotionListener listener;
  private final Map<UUID, MotionTuning> granted = new ConcurrentHashMap<>();
  private volatile Subscription subscription;

  public KernelGrants(Id kernel, @Nullable MotionListener listener) {
    this.kernel = kernel;
    MotionLedger.onReset(this, (KernelGrants grants, PlayerRef player) -> grants.forget(player.uuid()));
    this.listener = listener;
  }

  public static boolean available() {
    return MotionLedger.port().available();
  }

  public Id kernel() {
    return kernel;
  }

  /** Grants the kernel with {@code tuning} when it differs from the last grant; a null tuning revokes it. */
  public void sync(PlayerRef player, @Nullable MotionTuning tuning) {
    MotionPort port = MotionLedger.port();
    if (!port.available()) {
      return;
    }
    listen(port);
    UUID id = player.uuid();
    if (tuning == null) {
      if (granted.remove(id) != null) {
        port.revoke(player, kernel);
      }
      return;
    }
    MotionTuning previous = granted.put(id, tuning);
    if (!tuning.equals(previous)) {
      port.grant(player, kernel, tuning);
    }
  }

  public boolean granted(PlayerRef player) {
    return granted.containsKey(player.uuid());
  }

  /** Drops what is kept for a player who left; the port forgets its own side with the player. */
  public void forget(UUID player) {
    granted.remove(player);
  }

  private void listen(MotionPort port) {
    if (listener == null || subscription != null) {
      return;
    }
    synchronized (this) {
      if (subscription == null) {
        subscription = port.onAct(kernel, listener);
      }
    }
  }
}
