package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.UUID;

/** Projectile kinds shared by the ranged skill and the per-projectile state its adaptations keep. */
public final class RangedProjectiles {
  public static final Id ARROW = Id.minecraft("arrow");
  public static final Id SPECTRAL_ARROW = Id.minecraft("spectral_arrow");
  public static final Id TRIDENT = Id.minecraft("trident");
  public static final Id SNOWBALL = Id.minecraft("snowball");
  public static final Id EGG = Id.minecraft("egg");
  private static final Id ARROWS_TAG = Id.minecraft("arrows");
  private static final ProjectileMemo<Boolean> COPIES = ProjectileMemo.create();

  private RangedProjectiles() {
  }

  /** Arrows, spectral arrows, tridents, and modded arrows in the {@code #minecraft:arrows} entity tag. */
  public static boolean isArrowLike(ProjectileRef projectile) {
    Id type = projectile.type();
    if (type.equals(ARROW) || type.equals(SPECTRAL_ARROW) || type.equals(TRIDENT)) {
      return true;
    }
    if (type.isMinecraft()) {
      return false;
    }
    RegistryLookup registries = AdaptApi.platform().host().registries();
    return registries != null && registries.isTagged(RegistryKind.ENTITY_TYPE, ARROWS_TAG, type);
  }

  /** A player can collect a paid arrow. A defender may also catch a mob's ordinary shot. */
  public static boolean catchable(ProjectileRef arrow) {
    return arrow.isValid() && !TRIDENT.equals(arrow.type()) && !isCopy(arrow)
        && (arrow.pickupRule() == ArrowPickup.ALLOWED
        || (arrow.pickupRule() == ArrowPickup.DISALLOWED && arrow.shooter() instanceof MobRef));
  }

  /** Only one item can be taken from a shot, even if the arrow keeps flying after a hit. */
  public static boolean available(ProjectileRef arrow) {
    return arrow.isValid() && arrow.pickupRule() == ArrowPickup.ALLOWED && !TRIDENT.equals(arrow.type());
  }

  /** Marks {@code copy} as standing in for a shot already in flight (a bounce or a relaunch), before it is launched. */
  public static void markCopy(ProjectileRef copy) {
    COPIES.set(copy, Boolean.TRUE);
  }

  /** Whether {@code projectile} carries on an earlier shot rather than being a fresh one. */
  public static boolean isCopy(ProjectileRef projectile) {
    return COPIES.has(projectile);
  }

  /**
   * Hands a shot that was sent back or turned aside to {@code owner}. A trident keeps its thrower, so its Loyalty
   * return and pickup stay with them.
   */
  public static void redirect(ProjectileRef projectile, EntityRef owner) {
    if (!TRIDENT.equals(projectile.type())) {
      projectile.setShooter(owner);
    }
  }

  /**
   * Drops the state kept for a projectile once it leaves the world for good, one tick later so listeners of the
   * event that removed it still read it; unloads keep it, as plugin metadata did.
   */
  public static void forgetRemoved(EntityRef entity, EntityRemoveEvent.Cause cause) {
    if (entity instanceof ProjectileRef
        && cause != EntityRemoveEvent.Cause.UNLOAD
        && cause != EntityRemoveEvent.Cause.CHANGED_DIMENSION) {
      UUID entityId = entity.uuid();
      AdaptApi.scheduler().runGlobal(() -> ProjectileMemo.forgetAll(entityId), 1);
    }
  }
}
