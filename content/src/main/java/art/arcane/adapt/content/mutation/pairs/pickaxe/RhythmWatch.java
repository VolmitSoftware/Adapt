package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ObjIntConsumer;

/**
 * Notices Repair Rhythm and Eternal Pick repairs from their durability counters: after each pickaxe break it looks a
 * couple of ticks later and reports how much durability they restored since it last looked.
 */
final class RhythmWatch {
  private static final long DELAY_TICKS = 2L;
  private final Map<UUID, Double> seen = new ConcurrentHashMap<>();
  private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
  private final ObjIntConsumer<PlayerRef> repaired;

  RhythmWatch(ObjIntConsumer<PlayerRef> repaired) {
    this.repaired = repaired;
  }

  /** Call on each pickaxe break of a player who holds Repair Rhythm or Eternal Pick. */
  void broke(PlayerRef player) {
    UUID id = player.uuid();
    seen.putIfAbsent(id, PickaxeSignals.repaired(player));
    if (pending.add(id)) {
      AdaptApi.scheduler().runEntity(player, () -> look(player), DELAY_TICKS);
    }
  }

  void forget(UUID player) {
    seen.remove(player);
    pending.remove(player);
  }

  private void look(PlayerRef player) {
    UUID id = player.uuid();
    pending.remove(id);
    double now = PickaxeSignals.repaired(player);
    Double before = seen.put(id, now);
    int restored = before == null ? 0 : (int) Math.round(now - before);
    if (restored > 0 && player.isOnline()) {
      repaired.accept(player, restored);
    }
  }
}
