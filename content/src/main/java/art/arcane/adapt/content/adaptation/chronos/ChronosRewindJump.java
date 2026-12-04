package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * A rewind to a {@link ChronosRecallHistory} moment: the teleport there and, once landed, that moment's hunger, fire
 * and motion back. One rewind per player at a time; Second Chance and a masterworked Hourglass Guard share it.
 */
public final class ChronosRewindJump {
  private final Map<UUID, Object> pending;

  /** What a rewind does once landed and restored, on the player's thread. */
  @FunctionalInterface
  public interface Landed {
    void landed(PlayerRef p, Loc departure, Loc destination);
  }

  /** {@code pending} comes from the owner's player state. */
  public ChronosRewindJump(Map<UUID, Object> pending) {
    this.pending = pending;
  }

  /** Whether {@code id} has a rewind in flight. */
  public boolean pending(UUID id) {
    return pending.containsKey(id);
  }

  public void forget(UUID id) {
    pending.remove(id);
  }

  /**
   * Sends {@code p} back to {@code snapshot}; once landed the snapshot's state is put back, health is set to
   * {@code savedHealth} when that is above 0, and {@code landed} runs. Nothing happens while another rewind is in
   * flight.
   */
  public void start(PlayerRef p, ChronosRecallHistory.Snapshot snapshot, double savedHealth, Landed landed) {
    UUID id = p.uuid();
    Object token = new Object();
    if (pending.putIfAbsent(id, token) != null) {
      return;
    }

    Loc departure = p.location();
    Loc destination = ChronosRecallHistory.toLocation(snapshot, p.world());
    CompletableFuture<Boolean> teleport;
    try {
      teleport = p.teleport(destination, TeleportCause.PLUGIN);
    } catch (RuntimeException error) {
      AdaptApi.log().error("Chronos rewind failed", error);
      teleport = null;
    }
    if (teleport == null) {
      pending.remove(id, token);
      return;
    }

    teleport.whenComplete((Boolean success, Throwable failure) -> {
      if (!AdaptApi.scheduler().runEntity(p, () -> finish(p, token, snapshot, savedHealth, departure, destination,
          failure == null && Boolean.TRUE.equals(success), landed))) {
        pending.remove(id, token);
      }
    });
  }

  private void finish(PlayerRef p, Object token, ChronosRecallHistory.Snapshot snapshot, double savedHealth,
                      Loc departure, Loc destination, boolean arrived, Landed landed) {
    if (!pending.remove(p.uuid(), token) || !arrived || !p.isOnline() || p.isDead()) {
      return;
    }

    ChronosRecallHistory.applySnapshotState(p, snapshot);
    if (savedHealth > 0D) {
      p.setHealth(Math.min(p.maxHealth(), savedHealth));
    }
    landed.landed(p, departure, destination);
  }
}
