package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

import org.jetbrains.annotations.Nullable;

/** Sends the owner's nearest eligible pet to take a shot aimed at the owner. */
public final class TameInterceptor {
  private static final int INTERCEPT_TICKS = 40;
  /** The pet is hurt where its leap ends, not where it started. */
  private static final int LEAP_TICKS = 6;
  private static final double HOMING_DEGREES = 60.0D;
  private static final List<BiConsumer<PlayerRef, Interception>> DEFENSES = new CopyOnWriteArrayList<>();

  /** Called on the selected pet before its share is applied directly or given to a homing bolt. */
  public static Subscription onIntercept(BiConsumer<PlayerRef, Interception> defense) {
    DEFENSES.add(defense);
    return () -> DEFENSES.remove(defense);
  }

  /** One accepted intercept. A reflected shot can no longer be adopted as a bolt headed back into the pet. */
  public static final class Interception {
    private final LivingRef pet;
    private final @Nullable ProjectileRef shot;
    private double damage;
    private boolean reflected;

    private Interception(LivingRef pet, @Nullable ProjectileRef shot, double damage) {
      this.pet = pet;
      this.shot = shot;
      this.damage = damage;
    }

    public LivingRef pet() {
      return pet;
    }

    public @Nullable ProjectileRef shot() {
      return shot;
    }

    public double damage() {
      return damage;
    }

    public void reduce(double fraction) {
      damage *= 1D - Math.clamp(fraction, 0D, 1D);
    }

    public void reflect() {
      reflected = true;
      damage = 0D;
    }
  }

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
    Interception hit = new Interception(pet, shot, petDamage);
    for (BiConsumer<PlayerRef, Interception> defense : DEFENSES) {
      defense.accept(player, hit);
      if (hit.reflected) {
        return;
      }
    }
    if (shot != null && intoPet(player, shot, pet, hit.damage())) {
      return;
    }
    if (hit.damage() > 0.01D) {
      Vec3 heading = shot == null ? ownerChest.position().subtract(pet.location().position()) : shot.velocity();
      AdaptApi.scheduler().runEntity(pet, () -> {
        if (pet.isValid() && !pet.isDead()) {
          pet.damage(hit.damage(), (EntityRef) null);
          TamingGuardianInstinct.hitFx(owner, player, pet, heading);
        }
      }, LEAP_TICKS);
    }
  }

  private boolean intoPet(PlayerRef player, ProjectileRef shot, LivingRef pet, double petDamage) {
    BoltPort bolts = BoltPort.current();
    // A bolt ends without dropping anything, so a shot someone could collect stays the real projectile.
    if (!bolts.available() || shot.pickupRule() == ArrowPickup.ALLOWED) {
      return false;
    }
    ItemRef item = shot.item();
    Id caught = item.isEmpty() ? shot.type() : item.type();
    BoltSpec spec = BoltSpec.builder(AdaptIds.EntityStyles.BOLT).damage(petDamage).lifetimeTicks(INTERCEPT_TICKS)
        .onHit((BoltHit hit) -> {
          if (hit.entity() != null && hit.entity().uuid().equals(pet.uuid())) {
            TamingGuardianInstinct.catchFx(owner, player, pet, item, caught, hit.velocity());
          }
        }).build();
    Optional<Bolt> bolt = bolts.adopt(shot, spec);
    bolt.ifPresent((Bolt flying) -> flying.home(pet, HOMING_DEGREES));
    return bolt.isPresent();
  }
}
