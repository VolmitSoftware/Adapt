package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.taming.TameInterceptor;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Guardian Instinct's leap from farther away, for the abilities that stretch its reach: a shot Blood Bond let through
 * rolls Blood Bond's own intercept chance again for a pet within the longer reach, and claims Blood Bond's one
 * intercept gate, so near and far intercepts together take at most one shot per gate period.
 */
final class ReachIntercepts {
  private final TameInterceptor interceptor;

  ReachIntercepts(Adaptation<?> owner) {
    interceptor = new TameInterceptor(owner);
  }

  /**
   * Cancels the shot {@code e} and sends a pet within {@code reach} to take it; call from a HIGHEST handler that
   * skips cancelled hits. The shot is cancelled where it would have struck, not caught in flight. Returns whether a
   * pet took it.
   */
  boolean leap(EntityDamageByEntityEvent e, double reach, double leapStrength) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef) || e.finalDamage() <= 0D) {
      return false;
    }
    BloodBond bond = PetEvents.bloodBond();
    int level = bond == null ? 0 : bond.getActiveLevel(player);
    if (level <= 0 || ThreadLocalRandom.current().nextDouble() > bond.getInterceptChance(level)
        || TamePets.nearest(player, reach, (LivingRef pet) -> true) == null || !bond.tryIntercept(player)) {
      return false;
    }
    LivingRef pet = interceptor.intercept(player, null, e.finalDamage(), reach, bond.getConfig().petReduction, leapStrength);
    if (pet == null) {
      return false;
    }
    e.setCancelled(true);
    bond.intercepted(player, pet);
    return true;
  }
}
