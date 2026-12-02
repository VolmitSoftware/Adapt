package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EntityRef;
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
