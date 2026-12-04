package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** Sends the owner's nearest eligible pet to take a shot aimed at the owner. */
public final class TameInterceptor {
  private static final int INTERCEPT_TICKS = 40;
  private static final double HOMING_DEGREES = 60.0D;
  private final Adaptation<?> owner;

  public TameInterceptor(Adaptation<?> owner) {
    this.owner = owner;
  }

  /**
   * Leaps the nearest pet within {@code radius} at the owner and deals it {@code damage} reduced by
   * {@code petReduction}. Returns the pet sent, or null when no pet can take the shot; the caller cancels the hit
   * otherwise. Where
   * bolts exist {@code shot} keeps flying as a bolt that turns into the leaping pet and deals that damage when it
   * strikes the pet's hitbox.
   */
  public @Nullable LivingRef intercept(PlayerRef player, @Nullable EntityRef shot, double damage, double radius, double petReduction,
                           double leapStrength) {
    double petDamage = Math.max(0.0, damage * (1.0 - petReduction));
    LivingRef pet = findNearestPet(player, radius, petDamage);
    if (pet == null) {
      return null;
    }

    Loc ownerChest = player.location().add(0, 1, 0);
    ProjectileRef projectile = shot instanceof ProjectileRef flying && flying.isValid() ? flying : null;
    AdaptApi.scheduler().runEntity(pet, () -> applyIntercept(player, pet, projectile, ownerChest, petDamage, leapStrength));
    TamingGuardianInstinct.interceptFx(owner, player, ownerChest);
    return pet;
  }

  private LivingRef findNearestPet(PlayerRef player, double radius, double petDamage) {
    return TamePets.nearest(player, radius, (LivingRef living) ->
        owner.preference(player, TamingPreferences.PETS).accepts(living.type())
            && (owner.preference(player, TamingPreferences.HEALTH) == TamingPreferences.Health.DEFAULT
            || living.health() - petDamage >= owner.preference(player, TamingPreferences.HEALTH).floor(living.maxHealth(), 0D)));
  }

  private void applyIntercept(PlayerRef player, LivingRef pet, @Nullable ProjectileRef shot, Loc ownerChest,
                              double petDamage, double leapStrength) {
    if (!pet.isValid() || pet.isDead()) {
      return;
    }

    TamePets.leap(pet, ownerChest, leapStrength);
    TamingGuardianInstinct.leapFx(owner, player, pet, ownerChest);
    if (shot != null && intoPet(shot, pet, petDamage)) {
      return;
    }
    if (petDamage > 0.01) {
      pet.damage(petDamage, (EntityRef) null);
    }
  }

  private static boolean intoPet(ProjectileRef shot, LivingRef pet, double petDamage) {
    BoltPort bolts = BoltPort.current();
    // A bolt ends without dropping anything, so a shot someone could collect stays the real projectile.
    if (!bolts.available() || shot.pickupRule() == ArrowPickup.ALLOWED) {
      return false;
    }
    BoltSpec spec = BoltSpec.builder(AdaptIds.EntityStyles.BOLT).damage(petDamage).lifetimeTicks(INTERCEPT_TICKS).build();
    Optional<Bolt> bolt = bolts.adopt(shot, spec);
    bolt.ifPresent((Bolt flying) -> flying.home(pet, HOMING_DEGREES));
    return bolt.isPresent();
  }
}
