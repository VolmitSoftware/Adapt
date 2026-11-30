package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.world.LightningStrikeEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tells which hits Storm Strike struck. Storm Strike's bolt is a lightning look at the target's feet in the same tick
 * as the hit; the watch remembers each recent melee or thrown trident hit by a wet player who has Storm Strike, and a
 * lightning strike on one of those targets is that player's Storm Strike.
 */
final class StormWatch {
  private static final long WINDOW_MILLIS = 250L;
  private static final double REACH = 1.5D;
  private static final int MAX_TRACKED = 64;

  private final Map<UUID, Hit> hits = new LinkedHashMap<>();

  /**
   * Remembers {@code e} when it is a hit Storm Strike could strike. Call it from a LOWEST handler: Storm Strike raises
   * its lightning inside its own HIGHEST handler, so a later record would miss its bolt.
   */
  synchronized void hit(EntityDamageByEntityEvent e) {
    PlayerRef attacker = attacker(e);
    if (attacker == null || !(e.entity() instanceof LivingRef target) || !SeaborneKit.wet(attacker)
        || SeaborneKit.stormLevel(attacker) <= 0) {
      return;
    }
    hits.remove(target.uuid());
    hits.put(target.uuid(), new Hit(attacker, target, System.currentTimeMillis()));
    while (hits.size() > MAX_TRACKED) {
      Iterator<UUID> oldest = hits.keySet().iterator();
      oldest.next();
      oldest.remove();
    }
  }

  /** The hit the lightning of {@code e} struck as Storm Strike, or null. */
  synchronized @Nullable Hit struck(LightningStrikeEvent e) {
    Loc strike = e.location();
    long now = System.currentTimeMillis();
    Hit found = null;
    Iterator<Hit> all = hits.values().iterator();
    while (all.hasNext()) {
      Hit hit = all.next();
      if (now - hit.at() > WINDOW_MILLIS) {
        all.remove();
        continue;
      }
      Vec3 feet = hit.target().location().position();
      if (found == null && hit.target().location().sameWorld(strike)
          && feet.distanceSquared(strike.position()) <= REACH * REACH) {
        found = hit;
      }
    }
    if (found != null) {
      hits.remove(found.target().uuid());
    }
    return found;
  }

  private static @Nullable PlayerRef attacker(EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager();
    if (e.cause() == DamageCause.ENTITY_ATTACK && damager instanceof PlayerRef melee) {
      return melee;
    }
    return damager instanceof ProjectileRef ? SeaborneKit.thrower(damager) : null;
  }

  record Hit(PlayerRef attacker, LivingRef target, long at) {
  }
}
