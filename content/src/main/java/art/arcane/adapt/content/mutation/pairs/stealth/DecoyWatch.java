package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Notices a player's new Shadow Decoy. Decoys appear on a sneak toggle (Phantom Decoy's double sneak), so an ability
 * asks from a MONITOR sneak handler, after the decoy spawned at HIGHEST, or on the Shadow Decoy binding pressed on a
 * key of its own, a tick after the press through {@link #onKey}.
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

  /**
   * Runs {@code check} a tick after each Shadow Decoy binding press on its own key by a player {@code owner} may act
   * for, once the decoy stands.
   */
  static Subscription onKey(Adaptation<?> owner, Consumer<PlayerRef> check) {
    return BindingRoute.on(owner, StealthDeclarations.SHADOW_DECOY,
        (PlayerRef player) -> AdaptApi.scheduler().runEntity(player, () -> check.accept(player), 1L));
  }

  void forget(UUID player) {
    seen.remove(player);
  }

  void clear() {
    seen.clear();
  }
}
