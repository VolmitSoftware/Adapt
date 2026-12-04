package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.taming.TameInterceptor;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Guardian Instinct's leap from farther away, for the abilities that stretch its reach: a shot Blood Bond let through
 * rolls Blood Bond's own intercept chance again for a pet within the longer reach.
 */
final class ReachIntercepts {
  private final TameInterceptor interceptor;
  private final Map<UUID, Long> leaptAt = new ConcurrentHashMap<>();

  ReachIntercepts(Adaptation<?> owner) {
    interceptor = new TameInterceptor(owner);
  }

  /**
   * Sends a pet within {@code reach} to take the shot {@code e} and cancels it; call from a HIGHEST handler that
   * skips cancelled hits. Returns whether a pet took it.
   */
  boolean leap(EntityDamageByEntityEvent e, double reach, double leapStrength, long gapMillis) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef) || e.finalDamage() <= 0D) {
      return false;
    }
    BloodBond bond = PetEvents.bloodBond();
    int level = bond == null ? 0 : bond.getActiveLevel(player);
    long now = System.currentTimeMillis();
    Long last = leaptAt.get(player.uuid());
    if (level <= 0 || (last != null && now - last < gapMillis)
        || ThreadLocalRandom.current().nextDouble() > bond.getInterceptChance(level)) {
      return false;
    }
    if (interceptor.intercept(player, e.damager(), e.finalDamage(), reach, bond.getConfig().petReduction, leapStrength) == null) {
      return false;
    }
    leaptAt.put(player.uuid(), now);
    e.setCancelled(true);
    return true;
  }

  void forget(UUID playerId) {
    leaptAt.remove(playerId);
  }
}
