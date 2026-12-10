package art.arcane.adapt.command;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Pending reset confirmations, keyed by sender: a player's id, or the name of a console, RCON or command block. */
final class ResetConfirmationTracker {
  private final ConcurrentMap<String, PendingReset> confirmations = new ConcurrentHashMap<>();
  private final long timeoutMillis;

  ResetConfirmationTracker(long timeoutMillis) {
    if (timeoutMillis <= 0L) {
      throw new IllegalArgumentException("timeoutMillis must be positive");
    }
    this.timeoutMillis = timeoutMillis;
  }

  boolean confirmOrRecord(String senderKey, UUID targetId, long nowMillis) {
    pruneExpired(nowMillis);
    PendingReset pending = confirmations.get(senderKey);
    if (pending != null
        && pending.targetId().equals(targetId)
        && nowMillis - pending.timestampMillis() < timeoutMillis
        && confirmations.remove(senderKey, pending)) {
      return true;
    }

    confirmations.put(senderKey, new PendingReset(targetId, nowMillis));
    return false;
  }

  void record(String senderKey, UUID targetId, long nowMillis) {
    pruneExpired(nowMillis);
    confirmations.put(senderKey, new PendingReset(targetId, nowMillis));
  }

  int size() {
    return confirmations.size();
  }

  private void pruneExpired(long nowMillis) {
    confirmations.entrySet().removeIf(
        entry -> nowMillis - entry.getValue().timestampMillis() >= timeoutMillis
    );
  }

  private record PendingReset(UUID targetId, long timestampMillis) {
  }
}
