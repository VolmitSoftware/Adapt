package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.mutation.pairs.ProjectileReturn;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/**
 * Sends a projectile back the way it came: it is moved in front of the defender, handed to the defender as shooter
 * (a trident keeps its thrower), marked so no mirror reflects it again, and carries a damage factor that this mirror
 * applies when it hits. Each defender has at most one reflection in flight.
 */
public final class BlockingMirror {
  private static final DataKey<Byte> REFLECTED_KEY = DataKey.adapt("mirror-reflected", DataCodecs.BYTE);
  private static final Map<Id, BiConsumer<PlayerRef, ProjectileRef>> REFLECT_LISTENERS = new ConcurrentHashMap<>();
  private static final double EXIT_REACH = 0.55D;
  private final Adaptation<?> owner;
  private final DataKey<Double> damageFactorKey;
  private final BiConsumer<PlayerRef, Reflection> onReflected;
  private final Set<UUID> pendingDefenders = ConcurrentHashMap.newKeySet();
  private final AtomicBoolean acceptingReflections = new AtomicBoolean(true);

  /**
   * {@code damageFactorKey} names the projectile data this mirror's damage factor travels in; {@code onReflected} runs
   * on the defender's thread once a reflection is committed.
   */
  public BlockingMirror(Adaptation<?> owner, String damageFactorKey, BiConsumer<PlayerRef, Reflection> onReflected) {
    this.owner = owner;
    this.damageFactorKey = DataKey.adapt(damageFactorKey, DataCodecs.DOUBLE);
    this.onReflected = onReflected;
  }

  public void activate() {
    acceptingReflections.set(true);
  }

  public void close() {
    acceptingReflections.set(false);
    pendingDefenders.clear();
  }

  public boolean accepting() {
    return acceptingReflections.get();
  }

  public static boolean reflected(ProjectileRef projectile) {
    return projectile.data().hasAny(REFLECTED_KEY.id());
  }

  static void markReflected(ProjectileRef projectile) {
    projectile.data().set(REFLECTED_KEY, (byte) 1);
  }

  /**
   * Has {@code reflected} hear every reflection any mirror sends on its way, on the projectile's thread, with the
   * defender and the reflected shot; a null {@code reflected} ends it.
   */
  public static void onReflect(Id owner, @Nullable BiConsumer<PlayerRef, ProjectileRef> reflected) {
    if (reflected == null) {
      REFLECT_LISTENERS.remove(owner);
    } else {
      REFLECT_LISTENERS.put(owner, reflected);
    }
  }

  static boolean teleportCompleted(Boolean success, Throwable failure) {
    return failure == null && Boolean.TRUE.equals(success);
  }

  /** Scales a hit from a projectile this mirror reflected by the factor it carries. */
  public void applyReflectedDamage(EntityDamageByEntityEvent e, ProjectileRef projectile) {
    if (!(projectile.shooter() instanceof PlayerRef shooter) || !projectile.data().hasAny(damageFactorKey.id())) {
      return;
    }

    if (!owner.canDamageTarget(shooter, e.entity())) {
      return;
    }

    double factor = projectile.data().getOrDefault(damageFactorKey, 1D);
    e.setDamage(e.damage() * factor);
  }

  /**
   * Starts sending the projectile back. False when the defender already has a reflection in flight or the move could
   * not start; the caller cancels the hit only on true.
   */
  public boolean reflect(PlayerRef defender, ProjectileRef projectile, Shot shot) {
    UUID defenderId = defender.uuid();
    if (!pendingDefenders.add(defenderId)) {
      return false;
    }

    Vec3 incoming = projectile.velocity();
    if (BoltPort.current().available()) {
      Vec3 bounced = offShield(incoming, defender.eyeLocation().direction(), shot.velocityFactor());
      if (bounced.lengthSquared() < shot.minVelocitySquared()) {
        bounced = defender.eyeLocation().direction().normalize().multiply(shot.fallbackSpeed());
      }
      Reflection inPlace = new Reflection(defenderId, bounced, shot.damageFactor(), shot.cooldownMillis());
      if (ProjectileReturn.spentByHit(projectile)) {
        relaunch(defender, projectile, projectile.location(), inPlace);
        return true;
      }
      if (!schedule(defender, projectile, inPlace)) {
        pendingDefenders.remove(defenderId);
        return false;
      }
      return true;
    }
    Vec3 reflected = incoming.multiply(-Math.max(0.01, shot.velocityFactor()));
    if (reflected.lengthSquared() < shot.minVelocitySquared()) {
      reflected = defender.eyeLocation().direction().normalize().multiply(shot.fallbackSpeed());
    }

    Loc destination = exit(defender.eyeLocation(), reflected);
    Reflection reflection = new Reflection(defenderId, reflected, shot.damageFactor(), shot.cooldownMillis());
    if (ProjectileReturn.spentByHit(projectile)) {
      relaunch(defender, projectile, destination, reflection);
      return true;
    }
    CompletableFuture<Boolean> teleport;
    try {
      teleport = projectile.teleport(destination, TeleportCause.PLUGIN);
    } catch (RuntimeException error) {
      AdaptApi.log().error("Mirror Block could not start a projectile teleport for "
          + defenderId + ".", null);
      AdaptApi.log().error("BlockingMirror failed", error);
      pendingDefenders.remove(defenderId);
      return false;
    }
    if (teleport == null) {
      pendingDefenders.remove(defenderId);
      return false;
    }

    teleport.whenComplete((success, failure) ->
        finishProjectileTeleport(defender, projectile, reflection, success, failure));
    return true;
  }

  private void finishProjectileTeleport(
      PlayerRef defender,
      ProjectileRef projectile,
      Reflection reflection,
      Boolean success,
      Throwable failure
  ) {
    if (failure != null) {
      AdaptApi.log().error("Mirror Block projectile teleport failed for "
          + reflection.defenderId() + ".", null);
      AdaptApi.log().error("BlockingMirror failed", failure);
    }

    if (!teleportCompleted(success, failure)) {
      pendingDefenders.remove(reflection.defenderId());
      return;
    }
    if (!schedule(defender, projectile, reflection)) {
      pendingDefenders.remove(reflection.defenderId());
    }
  }

  /** The game uses the shot up when it strikes, so a copy of it flies back. */
  private void relaunch(PlayerRef defender, ProjectileRef projectile, Loc exit, Reflection reflection) {
    ProjectileReturn.relaunch(projectile, exit, reflection.velocity(),
        (ProjectileRef copy) -> hand(defender, copy, reflection), (ProjectileRef copy) -> {
          if (copy == null || !acceptingReflections.get()) {
            pendingDefenders.remove(reflection.defenderId());
            return;
          }
          sent(defender, copy, reflection);
        });
  }

  private void hand(PlayerRef defender, ProjectileRef projectile, Reflection reflection) {
    RangedProjectiles.redirect(projectile, defender);
    markReflected(projectile);
    projectile.data().set(damageFactorKey, reflection.damageFactor());
  }

  private void sent(PlayerRef defender, ProjectileRef projectile, Reflection reflection) {
    BlockingMirrorBlock.reflectTrail(owner, projectile, defender);
    for (BiConsumer<PlayerRef, ProjectileRef> listener : REFLECT_LISTENERS.values()) {
      listener.accept(defender, projectile);
    }
    if (!AdaptApi.scheduler().runEntity(defender, () -> commitReflection(defender, reflection))) {
      pendingDefenders.remove(reflection.defenderId());
    }
  }

  /**
   * Hands the projectile to the defender and sends it on with the reflection's velocity on the projectile's thread;
   * false when that thread could not be reached.
   */
  private boolean schedule(PlayerRef defender, ProjectileRef projectile, Reflection reflection) {
    Runnable completion = () -> {
      if (!acceptingReflections.get() || !projectile.isValid()) {
        pendingDefenders.remove(reflection.defenderId());
        return;
      }

      hand(defender, projectile, reflection);
      projectile.setVelocity(reflection.velocity());
      RangedProjectiles.resend(projectile, defender);
      sent(defender, projectile, reflection);
    };
    boolean scheduled = AdaptApi.scheduler().runEntity(projectile, completion,
        () -> pendingDefenders.remove(reflection.defenderId()));
    if (!scheduled) {
      if (!AdaptApi.scheduler().owns(projectile)) {
        return false;
      }
      completion.run();
    }
    return true;
  }

  /** Where the shot leaves: on the side it flies off to, so it never crosses the defender. */
  static Loc exit(Loc eye, Vec3 velocity) {
    return eye.add(velocity.normalize().multiply(EXIT_REACH));
  }

  /**
   * The velocity after bouncing off a shield that faces {@code facing}: the part along the shield's level normal is
   * turned back and the rest kept, then scaled by {@code factor}. A shot from behind the shield face comes straight
   * back.
   */
  static Vec3 offShield(Vec3 incoming, Vec3 facing, double factor) {
    Vec3 normal = GuardKernels.flat(facing);
    double into = incoming.dot(normal);
    Vec3 bounced = into < 0.0D ? incoming.subtract(normal.multiply(2.0D * into)) : incoming.multiply(-1.0D);
    return bounced.multiply(Math.max(0.01D, factor));
  }

  private void commitReflection(PlayerRef defender, Reflection reflection) {
    if (!pendingDefenders.remove(reflection.defenderId())
        || !acceptingReflections.get() || !defender.isOnline()) {
      return;
    }
    onReflected.accept(defender, reflection);
  }

  /** How a reflected projectile flies back and what it carries. */
  public record Shot(double velocityFactor, double damageFactor, long cooldownMillis, double minVelocitySquared,
      double fallbackSpeed) {
  }

  public record Reflection(UUID defenderId, Vec3 velocity, double damageFactor, long cooldownMillis) {
  }
}
