package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntToDoubleFunction;
import java.util.function.ObjDoubleConsumer;

/**
 * Drains a fixed amount of life from every eligible attacker of a player and restores what it took to that player.
 * Each step runs on the thread that owns the entity it touches.
 */
public final class TragoulDrain {
  private final Adaptation<?> owner;
  private final IntToDoubleFunction drainDamage;
  private final ObjDoubleConsumer<PlayerRef> onHeal;
  private final ObjDoubleConsumer<PlayerRef> onOverflow;
  private final AtomicBoolean acceptingWork = new AtomicBoolean(true);

  /** {@code onHeal} runs on the defender's thread with the health each drain restored. */
  public TragoulDrain(Adaptation<?> owner, IntToDoubleFunction drainDamage, ObjDoubleConsumer<PlayerRef> onHeal) {
    this(owner, drainDamage, onHeal, (PlayerRef ignored, double overflow) -> {
    });
  }

  /** As the main constructor; {@code onOverflow} also runs on the defender's thread with what a drain took past full health. */
  public TragoulDrain(Adaptation<?> owner, IntToDoubleFunction drainDamage, ObjDoubleConsumer<PlayerRef> onHeal,
                      ObjDoubleConsumer<PlayerRef> onOverflow) {
    this.owner = owner;
    this.drainDamage = drainDamage;
    this.onHeal = onHeal;
    this.onOverflow = onOverflow;
  }

  /** A drain that only runs through {@link #drain}; {@code onHeal} as in the main constructor. */
  public TragoulDrain(Adaptation<?> owner, ObjDoubleConsumer<PlayerRef> onHeal) {
    this(owner, (int level) -> 0D, onHeal);
  }

  /** Queues a drain against the attacker of a player hurt by {@code event}; call from a MONITOR handler. */
  public void capture(EntityDamageEvent event) {
    capture(event, 1D);
  }

  /** As {@link #capture(EntityDamageEvent)}, multiplying the drain by {@code cursedMultiplier} against an attacker under Curse of Frailty. */
  public void capture(EntityDamageEvent event, double cursedMultiplier) {
    if (!acceptingWork.get() || TragoulReactiveDamage.isActive() || event.finalDamage() <= 0D
        || !(event.entity() instanceof PlayerRef defender)) {
      return;
    }

    LivingRef attacker = resolveAttacker(event);
    if (attacker == null || defender.uuid().equals(attacker.uuid())) {
      return;
    }

    int level = owner.getActiveLevel(defender);
    if (level <= 0 || drainDamage.applyAsDouble(level) <= 0D) {
      return;
    }
    if (cursedMultiplier == 1D) {
      AdaptApi.scheduler().runEntity(attacker, () -> captureAttackerOwned(defender, attacker, drainDamage, null));
      return;
    }
    AdaptApi.scheduler().runEntity(attacker, () -> captureAttackerOwned(defender, attacker,
        TragoulCurseOfFrailty.cursed(attacker) ? (int at) -> drainDamage.applyAsDouble(at) * cursedMultiplier : drainDamage,
        null));
  }

  /** Drains {@code damage} from {@code target} and restores what it took to {@code player}; false when not queued. */
  public boolean drain(PlayerRef player, LivingRef target, double damage) {
    return drain(player, target, damage, null);
  }

  /** As {@link #drain(PlayerRef, LivingRef, double)}, the blood stopping at {@code stop}, such as a wall between them. */
  public boolean drain(PlayerRef player, LivingRef target, double damage, @Nullable Vec3 stop) {
    if (!acceptingWork.get() || damage <= 0D || player.uuid().equals(target.uuid())) {
      return false;
    }
    return AdaptApi.scheduler().runEntity(target, () -> captureAttackerOwned(player, target, (int level) -> damage, stop));
  }

  public void stop() {
    acceptingWork.set(false);
  }

  private void captureAttackerOwned(PlayerRef defender, LivingRef attacker, IntToDoubleFunction damageAt,
                                    @Nullable Vec3 stop) {
    if (!acceptingWork.get() || !attacker.isValid() || attacker.isDead()) {
      return;
    }

    AttackerSnapshot snapshot = new AttackerSnapshot(attacker, attacker.location(), attacker instanceof PlayerRef,
        isProtectedAttacker(defender, attacker), !Mutations.farmed(defender, attacker));
    AdaptApi.scheduler().runEntity(defender, () -> authorizeDrainOwnerOwned(defender, snapshot, damageAt, stop));
  }

  private void authorizeDrainOwnerOwned(PlayerRef defender, AttackerSnapshot attacker, IntToDoubleFunction damageAt,
                                        @Nullable Vec3 stop) {
    if (!acceptingWork.get() || !defender.isOnline() || attacker.protectedFriendly()
        || !defender.world().equals(attacker.location().world())) {
      return;
    }

    int level = owner.getActiveLevel(defender);
    if (level <= 0 || !canAffect(defender, attacker)) {
      return;
    }

    double damage = damageAt.applyAsDouble(level);
    if (damage > 0D) {
      AdaptApi.scheduler().runEntity(attacker.entity(), () -> applyDrainAttackerOwned(defender, attacker, damage, stop));
    }
  }

  private boolean canAffect(PlayerRef defender, AttackerSnapshot attacker) {
    return attacker.player() ? owner.canPVP(defender, attacker.location()) : owner.canPVE(defender, attacker.location());
  }

  private boolean isProtectedAttacker(PlayerRef defender, LivingRef attacker) {
    if (Minions.isMinion(attacker)) {
      Optional<UUID> ownerId = Minions.ownerOf(attacker);
      return ownerId.isEmpty() || defender.uuid().equals(ownerId.get());
    }
    return owner.isProtectedFriendly(defender, attacker);
  }

  private void applyDrainAttackerOwned(PlayerRef defender, AttackerSnapshot attacker, double damage, @Nullable Vec3 stop) {
    LivingRef target = attacker.entity();
    if (!acceptingWork.get() || !target.isValid() || target.isDead()) {
      return;
    }

    double healthBefore = target.health();
    Loc drainOrigin = target.location();
    TragoulReactiveDamage.apply(() -> AbilityDamage.deal(target, damage, defender));

    double drained = Math.max(0D, healthBefore - target.health());
    if (drained > 0D) {
      AdaptApi.scheduler().runEntity(defender,
          () -> completeDrainOwnerOwned(defender, drainOrigin, drained, attacker.natural(), stop), 1);
    }
  }

  /** Only a natural attacker's drain past full health reaches {@code onOverflow}; a farmed one only heals. */
  private void completeDrainOwnerOwned(PlayerRef defender, Loc drainOrigin, double drained, boolean natural,
                                       @Nullable Vec3 stop) {
    if (!acceptingWork.get() || !defender.isOnline() || defender.isDead()) {
      return;
    }

    double attributeMaximum = defender.attributeValue(Attributes.MAX_HEALTH);
    double maximumHealth = Double.isNaN(attributeMaximum) ? 20D : attributeMaximum;
    double currentHealth = defender.health();
    double healed = Math.max(0D, restoredHealth(currentHealth, maximumHealth, drained) - currentHealth);
    if (healed > 0D) {
      defender.setHealth(currentHealth + healed);
      onHeal.accept(defender, healed);
      TragoulHealing.drainFx(owner, drainOrigin, defender, healed, stop);
    }
    if (natural && drained > healed) {
      onOverflow.accept(defender, drained - healed);
    }
  }

  public static LivingRef resolveAttacker(EntityDamageEvent event) {
    if (!(event instanceof EntityDamageByEntityEvent damage)) {
      return null;
    }
    LivingRef source = resolveAttacker(damage.causingEntity(), damage.damager());
    if (source != null) {
      return source;
    }
    return resolveAttacker(damage.damager());
  }

  static LivingRef resolveAttacker(EntityRef causingEntity, EntityRef directEntity) {
    if (causingEntity instanceof LivingRef living) {
      return living;
    }
    return directEntity instanceof LivingRef living ? living : null;
  }

  static LivingRef resolveAttacker(EntityRef source) {
    if (source instanceof LivingRef living) {
      return living;
    }
    return source instanceof ProjectileRef projectile && projectile.shooter() instanceof LivingRef shooter
        ? shooter
        : null;
  }

  /** Drain at {@code level}, interpolated linearly from {@code start} at level 1 to {@code end} at the top level. */
  public static double drainDamage(double start, double end, int level, int maxLevel) {
    if (!Double.isFinite(start) || !Double.isFinite(end)) {
      return 0D;
    }
    if (maxLevel <= 1) {
      return Math.max(0D, end);
    }
    double progress = Math.max(0D, Math.min(1D, (level - 1D) / (maxLevel - 1D)));
    return Math.max(0D, start + ((end - start) * progress));
  }

  public static double restoredHealth(double currentHealth, double maximumHealth, double drained) {
    if (!Double.isFinite(currentHealth) || !Double.isFinite(maximumHealth) || !Double.isFinite(drained)) {
      return currentHealth;
    }
    return Math.max(0D, Math.min(maximumHealth, currentHealth + Math.max(0D, drained)));
  }

  private record AttackerSnapshot(LivingRef entity, Loc location, boolean player, boolean protectedFriendly,
                                  boolean natural) {
  }
}
