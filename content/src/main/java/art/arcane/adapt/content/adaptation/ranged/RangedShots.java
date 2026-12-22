package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Quiver;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** Launch and impact changes shared by Force Shot, Heavy Draw, Arrow Piercing and the shots built on them. */
public final class RangedShots {
  private static final Id FLAME = Id.minecraft("flame");
  private static final Id INFINITY = Id.minecraft("infinity");
  private static final int FLAME_TICKS = 100;

  private RangedShots() {
  }

  /**
   * Looses a fully drawn, critical arrow from {@code shooter} at {@code velocity} as if shot from {@code bow}: Power
   * raises its damage and Flame sets it alight. It goes through the launch listeners, so Stormshot and the other launch
   * adaptations apply. It costs one plain arrow, from a Quiver first, unless the bow has Infinity or the shooter is in
   * creative, in which case it cannot be picked up. Null when no arrow could be paid or nothing launched.
   */
  public static @Nullable ProjectileRef fromBow(PlayerRef shooter, ItemRef bow, Vec3 velocity) {
    boolean free = shooter.gameMode() == GameMode.CREATIVE || bow.enchantmentLevel(INFINITY) > 0;
    ItemRef paid = free ? null : payArrow(shooter);
    if (!free && paid == null) {
      return null;
    }
    double damage = RangedBows.arrowDamage(bow);
    boolean flame = bow.enchantmentLevel(FLAME) > 0;
    ProjectileRef arrow = shooter.launchProjectile(RangedProjectiles.ARROW, (ProjectileRef launched) -> {
      launched.setVelocity(velocity);
      launched.setCritical(true);
      launched.setDamage(damage);
      launched.setPickupRule(free ? ArrowPickup.CREATIVE_ONLY : ArrowPickup.ALLOWED);
      if (flame) {
        launched.setFireTicks(FLAME_TICKS);
      }
    });
    if (arrow == null && paid != null) {
      RangedArrowRecovery.deliverRecoveredArrow(shooter, paid);
    }
    return arrow;
  }

  private static @Nullable ItemRef payArrow(PlayerRef shooter) {
    Quiver quiver = Mutations.tool(Quiver.ID).filter(Quiver.class::isInstance).map(Quiver.class::cast).orElse(null);
    ItemRef fromQuiver = quiver == null ? null : quiver.take(shooter, 1);
    if (fromQuiver != null) {
      return fromQuiver;
    }
    ItemRef unit = AdaptApi.platform().host().items().create(RangedProjectiles.ARROW, 1);
    return shooter.inventory().containsAtLeast(unit, 1) && shooter.inventory().removeSimilar(unit, 1) >= 1 ? unit : null;
  }

  /** Whether {@code projectile} left a fully drawn bow (vanilla marks those critical) or a crossbow. */
  public static boolean fullDraw(ProjectileRef projectile) {
    return projectile.isCritical() || projectile.shotFromCrossbow();
  }

  /**
   * Makes {@code owner} the shooter of an arrow or snowball a golem or other helper launches, so Force Shot, Piercing,
   * Pinning Shot and Floaters treat it as the owner's shot. Call it before the projectile enters the world, in the
   * launch callback, since those adaptations read the shooter when it is launched.
   */
  public static void stampOwner(ProjectileRef arrow, PlayerRef owner) {
    arrow.setShooter(owner);
  }

  public static Vec3 quicken(ProjectileRef projectile, double speedBonus) {
    Vec3 velocity = projectile.velocity().multiply(1 + speedBonus);
    projectile.setVelocity(velocity);
    return velocity;
  }

  public static boolean isHeavyCapable(ProjectileRef projectile) {
    return RangedProjectiles.isArrowLike(projectile)
        || projectile.type().equals(RangedProjectiles.SNOWBALL)
        || projectile.type().equals(RangedProjectiles.EGG);
  }

  public static void strikeHeavy(EntityDamageByEntityEvent e, double multiplier) {
    e.setDamage(e.damage() * multiplier);
  }

  public static void pierce(ProjectileRef arrow, int passes) {
    arrow.setPierceLevel(arrow.pierceLevel() + passes);
  }
}
