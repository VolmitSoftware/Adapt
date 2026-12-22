package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.jetbrains.annotations.Nullable;

/** The player's own tamed pets near a spot, read from a bounded box. */
final class Pets {
  private Pets() {
  }

  /** A bite must come from a living pet whose owner can still fight this target here. */
  static @Nullable PlayerRef biteOwner(EntityDamageByEntityEvent hit) {
    if (hit.isCancelled() || hit.damage() <= 0D || hit.cause() != DamageCause.ENTITY_ATTACK
        || AbilityDamage.dealing() || !(hit.damager() instanceof MobRef pet) || pet.tameOwner() == null) {
      return null;
    }
    PlayerRef owner = AdaptApi.platform().host().player(pet.tameOwner());
    return owner != null && owner.isOnline() && !owner.isDead() && AdaptApi.scheduler().owns(owner)
        && owner.location().sameWorld(pet.location()) && TamePets.isOwnedPet(pet, owner.uuid()) ? owner : null;
  }

  /** The player's living pets within {@code radius} of {@code center}, nearest first, at most 16. */
  static List<LivingRef> near(PlayerRef player, Loc center, double radius) {
    List<LivingRef> pets = new ArrayList<>();
    double reach = radius * radius;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef pet && !pet.isDead() && player.uuid().equals(pet.tameOwner())
          && pet.location().distanceSquared(center) <= reach) {
        pets.add(pet);
      }
    }
    pets.sort(Comparator.comparingDouble((LivingRef pet) -> pet.location().distanceSquared(center)));
    return pets.size() > 16 ? List.copyOf(pets.subList(0, 16)) : pets;
  }
}
