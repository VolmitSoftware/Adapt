package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The short window a passive servant ability opens when it fires. While it is open the ability applies its effect
 * without firing again, so the pair's sound cue plays once per stretch of fighting instead of on every hit or shot.
 */
final class ServantWindows {
  private final Map<UUID, Long> openUntil = new ConcurrentHashMap<>();

  boolean isOpen(PlayerRef player) {
    Long until = openUntil.get(player.uuid());
    return until != null && until > System.currentTimeMillis();
  }

  void open(PlayerRef player, int ticks) {
    openUntil.put(player.uuid(), System.currentTimeMillis() + (ticks * 50L));
  }
}
