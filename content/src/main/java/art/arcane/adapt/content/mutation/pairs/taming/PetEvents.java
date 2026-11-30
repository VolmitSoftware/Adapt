package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * What the abilities Taming leads read from a fight: whose pet bit or killed, the level a parent works at, and the
 * moments Blood Bond's Last Breath or Guardian Instinct just acted. Blood Bond fuses Shared Pain, Guardian Instinct and
 * Last Breath, so for a mutated player those three only work through it.
 */
final class PetEvents {
  private PetEvents() {
  }

  /** The online owner of a living, tamed pet, or null. */
  static @Nullable PlayerRef owner(@Nullable EntityRef entity) {
    if (!(entity instanceof LivingRef living) || !entity.has(EntityTrait.TAMEABLE) || !living.isValid() || living.isDead()) {
      return null;
    }
    UUID ownerId = entity.tameOwner();
    if (ownerId == null || !AdaptApi.platform().host().animals().isTamed(entity)) {
      return null;
    }
    PlayerRef owner = AdaptApi.platform().host().player(ownerId);
    return owner != null && owner.isOnline() ? owner : null;
  }

  /** Whether {@code entity} is a living, tamed pet of {@code owner}. */
  static boolean ownedBy(@Nullable EntityRef entity, PlayerRef owner) {
    return entity != null && TamePets.isOwnedPet(entity, owner.uuid());
  }

  /** The pet whose melee bite {@code e} is, on a living creature that is neither its owner nor a pet of its owner. */
  static @Nullable LivingRef biter(EntityDamageByEntityEvent e) {
    if ((e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK)
        || !(e.entity() instanceof LivingRef victim) || victim.isDead()) {
      return null;
    }
    EntityRef damager = e.damager();
    PlayerRef owner = owner(damager);
    if (owner == null || victim.uuid().equals(owner.uuid()) || ownedBy(victim, owner)) {
      return null;
    }
    return (LivingRef) damager;
  }

  /** The pet that killed {@code e}'s creature: its direct damager, the shooter of the shot, or its last damager. */
  static @Nullable LivingRef killer(EntityDeathEvent e) {
    if (e.entity() instanceof PlayerRef) {
      return null;
    }
    LivingRef pet = petOf(e.directDamager());
    if (pet == null) {
      pet = petOf(e.causingEntity());
    }
    if (pet == null) {
      LastDamage last = e.entity().lastDamage();
      pet = last == null ? null : petOf(last.damager());
    }
    return pet;
  }

  /**
   * Whether the pet kill {@code e} counts as the pet's and not a player's: the server credits the owner as the killer
   * of their pet's kill, so a kill credited to the owner or to no one is the pet's.
   */
  static boolean petKill(EntityDeathEvent e, PlayerRef owner) {
    return e.killer() == null || e.killer().uuid().equals(owner.uuid());
  }

  private static @Nullable LivingRef petOf(@Nullable EntityRef entity) {
    return owner(entity) != null ? (LivingRef) entity : null;
  }

  /**
   * The level {@code original} works at for {@code player}: its own learned level, or the level an upgrade that fuses
   * it lends. 0 when the adaptation is missing or switched off.
   */
  static int level(Id original, PlayerRef player) {
    Adaptation<?> adaptation = AdaptApi.content().adaptation(original).orElse(null);
    if (adaptation == null || !adaptation.isEnabled()) {
      return 0;
    }
    return Mutations.level(adaptation, (Adaptation<?> held) -> held.getActiveLevel(player));
  }

  /** Blood Bond when it is registered and switched on, else null. */
  static @Nullable BloodBond bloodBond() {
    BloodBond bond = PairAbility.owned(BloodBond.ID, BloodBond.class);
    return bond != null && bond.isEnabled() ? bond : null;
  }

  /** The player's Blood Bond level: the level their Shared Pain, Guardian Instinct and Last Breath work at. */
  static int bondLevel(PlayerRef player) {
    BloodBond bond = bloodBond();
    return bond == null ? 0 : bond.getActiveLevel(player);
  }

  /** How far Guardian Instinct and Shared Pain reach for pets, in blocks. */
  static double guardRadius() {
    BloodBond bond = bloodBond();
    return bond == null ? 0D : bond.getShareRadius();
  }

  /**
   * Whether Last Breath just saved the pet {@code e} would have killed: the hit was cancelled with its damage taken
   * away and the pet left at 1 health. Read from a MONITOR handler that receives cancelled events.
   */
  static boolean saved(EntityDamageEvent e) {
    if (!e.isCancelled() || e.damage() > 0D || !(e.entity() instanceof LivingRef pet) || pet.health() > 1.0D) {
      return false;
    }
    PlayerRef owner = owner(pet);
    return owner != null && bondLevel(owner) > 0;
  }

  /**
   * Whether Guardian Instinct just took the shot {@code e} aimed at a player: a projectile hit on them, cancelled,
   * while their Blood Bond is held. Read from a MONITOR handler that receives cancelled events, then find the pet
   * with {@link #interceptor}.
   */
  static boolean intercepted(EntityDamageByEntityEvent e) {
    return e.isCancelled() && e.entity() instanceof PlayerRef owner && e.damager() instanceof ProjectileRef
        && bondLevel(owner) > 0;
  }

  /** The pet that leapt in for an intercepted shot: the owner's nearest pet within Guardian Instinct's reach. */
  static @Nullable LivingRef interceptor(PlayerRef owner) {
    double radius = guardRadius();
    return radius <= 0D ? null : TamePets.nearest(owner, radius, (LivingRef pet) -> true);
  }

  /** The damage the intercepting pet took for a shot of {@code shot} final damage. */
  static double interceptDamage(double shot) {
    BloodBond bond = bloodBond();
    return bond == null ? 0D : Math.max(0D, shot * (1D - bond.getConfig().petReduction));
  }
}
