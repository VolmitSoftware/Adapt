package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Notices a player's new Shadow Decoy. Decoys only appear on a sneak toggle (Phantom Decoy's double sneak), so an
 * ability asks from a MONITOR sneak handler, after the decoy spawned at HIGHEST.
 */
final class DecoyWatch {
  private final Map<UUID, UUID> seen = new ConcurrentHashMap<>();

  /** The player's decoy when it is one this watch has not reported yet, else null. */
  @Nullable EntityRef spawned(PlayerRef player) {
    EntityRef decoy = StealthKit.decoy(player);
    if (decoy == null) {
      seen.remove(player.uuid());
      return null;
    }
    UUID previous = seen.put(player.uuid(), decoy.uuid());
    return decoy.uuid().equals(previous) ? null : decoy;
  }

  void forget(UUID player) {
    seen.remove(player);
  }

  void clear() {
    seen.clear();
  }
}
