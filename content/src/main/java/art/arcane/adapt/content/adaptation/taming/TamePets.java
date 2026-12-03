package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** A player's living tamed pets around them, and the leap a pet makes toward a point. */
public final class TamePets {
  private TamePets() {
  }

  /** A living, tamed pet whose owner is {@code ownerId}. */
  public static boolean isOwnedPet(EntityRef entity, UUID ownerId) {
    return entity instanceof LivingRef living && entity.has(EntityTrait.TAMEABLE) && living.isValid() && !living.isDead()
        && ownerId.equals(entity.tameOwner()) && AdaptApi.platform().host().animals().isTamed(entity);
  }

  /**
   * Whether the death {@code e} credits to {@code killer} was dealt by one of their pets and not by them. The server
   * names the owner as the killer of their pet's kill, so the owner's own kill rewards skip it; the Taming pair
   * abilities pay their share of it instead.
   */
  public static boolean isPetKill(EntityDeathEvent e, PlayerRef killer) {
    LastDamage last = e.entity().lastDamage();
    for (EntityRef dealer : new EntityRef[] {e.directDamager(), e.causingEntity(), last == null ? null : last.damager()}) {
      if (dealer != null) {
        return !dealer.uuid().equals(killer.uuid()) && isOwnedPet(dealer, killer.uuid());
      }
    }
    return false;
  }

  /** Every pet of {@code owner} within {@code radius}. */
  public static List<LivingRef> near(PlayerRef owner, double radius) {
    List<LivingRef> pets = new ArrayList<>();
    for (EntityRef entity : owner.nearbyEntities(radius, radius, radius)) {
      if (isOwnedPet(entity, owner.uuid())) {
        pets.add((LivingRef) entity);
      }
    }
    return pets;
  }

  /** The pet of {@code owner} within {@code radius} nearest to them that {@code eligible} accepts, or null. */
  public static @Nullable LivingRef nearest(PlayerRef owner, double radius, Predicate<LivingRef> eligible) {
    LivingRef nearest = null;
    double nearestSquared = Double.MAX_VALUE;
    Loc origin = owner.location();
    for (EntityRef entity : owner.nearbyEntities(radius, radius, radius)) {
      if (!isOwnedPet(entity, owner.uuid()) || !eligible.test((LivingRef) entity)) {
        continue;
      }
      double distanceSquared = entity.location().distanceSquared(origin);
      if (distanceSquared < nearestSquared) {
        nearestSquared = distanceSquared;
        nearest = (LivingRef) entity;
      }
    }
    return nearest;
  }

  /** Throws {@code pet} toward {@code toward} at {@code strength}, always with some lift; call on the pet's thread. */
  public static void leap(LivingRef pet, Loc toward, double strength) {
    if (!pet.location().sameWorld(toward) || strength <= 0) {
      return;
    }
    Vec3 leap = toward.position().subtract(pet.location().position());
    if (leap.lengthSquared() > 1.0E-4) {
      Vec3 scaled = leap.normalize().multiply(strength);
      pet.setVelocity(scaled.withY(Math.max(0.25, scaled.y())));
    }
  }
}
