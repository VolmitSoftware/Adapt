package art.arcane.adapt.content.mutation.pairs.tragoul;



import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The span a passive ability runs in after one landed fire. Effects inside it apply straight away, so the pair's cue
 * plays once per span rather than on every hit.
 */
final class OverflowHealWindow {
  private final Map<UUID, Long> until = new ConcurrentHashMap<>();

  boolean open(UUID player) {
    Long end = until.get(player);
    return end != null && end > System.currentTimeMillis();
  }

  void start(UUID player, int ticks) {
    until.put(player, System.currentTimeMillis() + (Math.max(1L, ticks) * 50L));
  }

  void clear() {
    until.clear();
  }
}
