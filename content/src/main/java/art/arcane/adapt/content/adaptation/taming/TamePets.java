package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** A player's living tamed pets around them, and the leap a pet makes toward a point. */
public final class TamePets {
  private static final List<BiPredicate<EntityRef, UUID>> REGISTERED = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<LivingRef, PlayerRef>> LEAP_LISTENERS = new CopyOnWriteArrayList<>();

  private TamePets() {
  }

  /** A living pet whose owner is {@code ownerId}: tamed by them, or claimed for them through {@link #registerPet}. */
  public static boolean isOwnedPet(EntityRef entity, UUID ownerId) {
    if (!(entity instanceof LivingRef living) || !living.isValid() || living.isDead()) {
      return false;
    }
    if (entity.has(EntityTrait.TAMEABLE) && ownerId.equals(entity.tameOwner()) && AdaptApi.platform().host().animals().isTamed(entity)) {
      return true;
    }
    for (BiPredicate<EntityRef, UUID> owned : REGISTERED) {
      if (owned.test(entity, ownerId)) {
        return true;
      }
    }
    return false;
  }

  /** Whether the owner's pet preference on {@code adaptation} lets a {@code species} pet take part in it. */
  public static boolean accepts(Adaptation<?> adaptation, PlayerRef owner, Id species) {
    return adaptation.preference(owner, TamingPreferences.PETS).accepts(species);
  }

  /** Lets entities that cannot be tamed count as a player's pets wherever {@link #isOwnedPet} is asked. */
  public static Subscription registerPet(BiPredicate<EntityRef, UUID> owned) {
    REGISTERED.add(owned);
    return () -> REGISTERED.remove(owned);
  }

  /** Hears every pet leap made through {@link #leap} or a pack send, with the pet and its online owner. */
  public static Subscription onLeap(BiConsumer<LivingRef, PlayerRef> listener) {
    LEAP_LISTENERS.add(listener);
    return () -> LEAP_LISTENERS.remove(listener);
  }

  /**
   * The owner's pets within {@code radius} that fight: mobs that are not sitting, not mounts and not ridden; a tamed
   * pet must be a kind that attacks.
   */
  public static List<LivingRef> combatPets(PlayerRef owner, double radius) {
    List<LivingRef> pets = new ArrayList<>();
    for (LivingRef pet : near(owner, radius)) {
      if (!(pet instanceof MobRef) || pet.has(EntityTrait.HORSE) || !pet.passengers().isEmpty()
          || AdaptApi.platform().host().animals().isSitting(pet)) {
        continue;
      }
      if (!pet.has(EntityTrait.TAMEABLE) || TamePackCommand.isCombatCapableTameable(pet)) {
        pets.add(pet);
      }
    }
    return pets;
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
      UUID ownerId = pet.tameOwner();
      PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
      if (owner != null) {
        leapt(pet, owner);
      }
    }
  }

  static void leapt(LivingRef pet, PlayerRef owner) {
    for (BiConsumer<LivingRef, PlayerRef> listener : LEAP_LISTENERS) {
      listener.accept(pet, owner);
    }
  }
}
