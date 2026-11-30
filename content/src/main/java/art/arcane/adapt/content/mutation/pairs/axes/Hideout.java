package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Concealment as a Smoke Pellet cloud gives it: the player turns invisible, mobs near them drop them as a target, and
 * no mob takes them as a new target until it ends. One per ability that hides its player.
 */
public final class Hideout {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final double DROP_RADIUS = 16D;
  private final Map<UUID, Long> hiddenUntil = new ConcurrentHashMap<>();

  /** Hides the player for {@code ticks}. */
  public void hide(PlayerRef player, int ticks) {
    hiddenUntil.put(player.uuid(), System.currentTimeMillis() + ticks * 50L);
    player.addEffect(EffectInstance.of(INVISIBILITY, ticks, 0).withParticles(false));
    for (EntityRef nearby : player.world().nearbyEntities(player.location().position(), DROP_RADIUS, DROP_RADIUS, DROP_RADIUS)) {
      if (nearby instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
        StealthSmoke.clearAggroOwned(mob, player);
      }
    }
  }

  /** Whether the player is hidden right now. */
  public boolean hidden(PlayerRef player) {
    Long until = hiddenUntil.get(player.uuid());
    if (until == null) {
      return false;
    }
    if (until < System.currentTimeMillis()) {
      hiddenUntil.remove(player.uuid());
      return false;
    }
    return true;
  }

  /** Cancels a mob taking a hidden player as its target. */
  public void target(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player && hidden(player)) {
      e.setCancelled(true);
      if (e.entity() instanceof MobRef mob) {
        StealthSmoke.clearAggroOwned(mob, player);
      }
    }
  }

  /** Forgets a player who left. */
  public void forget(UUID player) {
    hiddenUntil.remove(player);
  }
}
