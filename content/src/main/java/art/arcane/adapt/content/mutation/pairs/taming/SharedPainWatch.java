package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.content.adaptation.taming.TamePainShare;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a Shared Pain hit took from each of the owner's pets: their health before Blood Bond shares the hit at HIGHEST,
 * read again once it has. One instance per ability; call {@link #before} from a HIGH handler on the owner's hit and
 * {@link #after} from a MONITOR handler.
 */
final class SharedPainWatch {
  private final Map<UUID, Map<LivingRef, Double>> before = new ConcurrentHashMap<>();

  /** Notes the owner's pets' health when {@code e} is a hit Blood Bond will share. */
  void before(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef owner) || e.finalDamage() <= TamePainShare.MINIMUM_TRANSFER
        || PetEvents.bondLevel(owner) <= 0) {
      return;
    }
    List<LivingRef> pets = TamePets.near(owner, PetEvents.guardRadius());
    if (pets.isEmpty()) {
      return;
    }
    Map<LivingRef, Double> health = new HashMap<>();
    for (LivingRef pet : pets) {
      health.put(pet, pet.health() + pet.absorption());
    }
    before.put(owner.uuid(), health);
  }

  /** Each pet's loss to the share of {@code e}, the hit {@link #before} saw; empty when it took nothing. */
  Map<LivingRef, Double> after(EntityDamageEvent e) {
    Map<LivingRef, Double> health = e.entity() instanceof PlayerRef owner ? before.remove(owner.uuid()) : null;
    Map<LivingRef, Double> losses = new HashMap<>();
    if (health == null) {
      return losses;
    }
    for (Map.Entry<LivingRef, Double> pet : health.entrySet()) {
      LivingRef living = pet.getKey();
      double lost = pet.getValue() - (living.health() + living.absorption());
      if (lost > TamePainShare.MINIMUM_TRANSFER && living.isValid() && !living.isDead()) {
        losses.put(living, lost);
      }
    }
    return losses;
  }
}
