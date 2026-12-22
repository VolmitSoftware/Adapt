package art.arcane.adapt.bukkit.platform.entity;

import art.arcane.adapt.bukkit.packet.EntitySync;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.bukkit.platform.BukkitResolve;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.bukkit.platform.BukkitPlatform;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.util.common.compat.PaperApi;
import art.arcane.adapt.util.common.compat.PaperCompat;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.WitherSkull;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.SpectralArrow;
import org.bukkit.entity.ThrowableProjectile;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BukkitProjectileRef extends BukkitEntityRef implements ProjectileRef {
  private static final Map<UUID, TaskHandle> GRAVITY = new ConcurrentHashMap<>();
  private static final Map<Id, Double> GRAVITY_PULL = Map.ofEntries(
      Map.entry(Id.minecraft("arrow"), 0.05D), Map.entry(Id.minecraft("spectral_arrow"), 0.05D),
      Map.entry(Id.minecraft("trident"), 0.05D), Map.entry(Id.minecraft("snowball"), 0.03D),
      Map.entry(Id.minecraft("egg"), 0.03D), Map.entry(Id.minecraft("ender_pearl"), 0.03D),
      Map.entry(Id.minecraft("splash_potion"), 0.05D), Map.entry(Id.minecraft("lingering_potion"), 0.05D),
      Map.entry(Id.minecraft("potion"), 0.05D), Map.entry(Id.minecraft("experience_bottle"), 0.07D),
      Map.entry(Id.minecraft("llama_spit"), 0.06D), Map.entry(Id.minecraft("fishing_bobber"), 0.03D));

  public BukkitProjectileRef(Projectile projectile) {
    super(projectile);
  }

  public Projectile projectile() {
    return (Projectile) handle();
  }

  @Override
  public EntityRef shooter() {
    ProjectileSource source = projectile().getShooter();
    return source instanceof Entity entity ? BukkitRefs.entity(entity) : null;
  }

  @Override
  public UUID shooterId() {
    return PaperApi.shooterId(projectile());
  }

  @Override
  public void setShooter(EntityRef shooter) {
    Entity entity = shooter == null ? null : BukkitRefs.entity(shooter);
    ProjectileSource source = entity instanceof ProjectileSource owner ? owner : null;
    if (projectile() instanceof AbstractArrow arrow) {
      PaperCompat.setArrowShooter(arrow, source);
    } else {
      projectile().setShooter(source);
    }
  }

  @Override
  public ItemRef item() {
    Projectile projectile = projectile();
    if (projectile instanceof AbstractArrow arrow) {
      return BukkitRefs.item(PaperCompat.arrowItem(arrow));
    }
    if (projectile instanceof ThrowableProjectile throwable) {
      return BukkitRefs.item(throwable.getItem());
    }
    return BukkitRefs.emptyItem();
  }

  @Override
  public void setItem(ItemRef item) {
    if (projectile() instanceof ThrowableProjectile throwable) {
      throwable.setItem(BukkitRefs.item(item));
    }
  }

  @Override
  public double damage() {
    return projectile() instanceof AbstractArrow arrow ? arrow.getDamage() : Double.NaN;
  }

  @Override
  public void setDamage(double damage) {
    if (projectile() instanceof AbstractArrow arrow) {
      arrow.setDamage(damage);
    }
  }

  @Override
  public boolean isCritical() {
    return projectile() instanceof AbstractArrow arrow && arrow.isCritical();
  }

  @Override
  public void setCritical(boolean critical) {
    if (projectile() instanceof AbstractArrow arrow) {
      arrow.setCritical(critical);
    }
  }

  @Override
  public boolean canPickup() {
    return projectile() instanceof AbstractArrow arrow && arrow.getPickupStatus() == AbstractArrow.PickupStatus.ALLOWED;
  }

  @Override
  public void setCanPickup(boolean pickup) {
    if (projectile() instanceof AbstractArrow arrow) {
      arrow.setPickupStatus(pickup ? AbstractArrow.PickupStatus.ALLOWED : AbstractArrow.PickupStatus.DISALLOWED);
    }
  }

  @Override
  public ArrowPickup pickupRule() {
    if (!(projectile() instanceof AbstractArrow arrow)) {
      return ArrowPickup.DISALLOWED;
    }
    return switch (arrow.getPickupStatus()) {
      case ALLOWED -> ArrowPickup.ALLOWED;
      case CREATIVE_ONLY -> ArrowPickup.CREATIVE_ONLY;
      case DISALLOWED -> ArrowPickup.DISALLOWED;
    };
  }

  @Override
  public void setPickupRule(ArrowPickup rule) {
    if (projectile() instanceof AbstractArrow arrow) {
      arrow.setPickupStatus(switch (rule) {
        case ALLOWED -> AbstractArrow.PickupStatus.ALLOWED;
        case CREATIVE_ONLY -> AbstractArrow.PickupStatus.CREATIVE_ONLY;
        case DISALLOWED -> AbstractArrow.PickupStatus.DISALLOWED;
      });
    }
  }

  @Override
  public int pierceLevel() {
    return projectile() instanceof AbstractArrow arrow ? arrow.getPierceLevel() : 0;
  }

  @Override
  public void setPierceLevel(int level) {
    if (projectile() instanceof AbstractArrow arrow) {
      arrow.setPierceLevel(Math.max(0, Math.min(127, level)));
    }
  }

  @Override
  public boolean isInBlock() {
    return projectile() instanceof AbstractArrow arrow && arrow.isInBlock();
  }

  @Override
  public boolean shotFromCrossbow() {
    return projectile() instanceof AbstractArrow arrow && arrow.isShotFromCrossbow();
  }

  @Override
  public void setRotation(float yaw, float pitch) {
    projectile().setRotation(yaw, pitch);
    EntitySync.mark(projectile());
  }

  @Override
  public PotionContents arrowPotion() {
    if (!(projectile() instanceof Arrow arrow)) {
      return PotionContents.EMPTY;
    }
    List<EffectInstance> effects = new ArrayList<>();
    for (PotionEffect effect : arrow.getCustomEffects()) {
      effects.add(EffectInstance.of(BukkitResolve.id(effect.getType()), effect.isInfinite() ? EffectInstance.INFINITE : effect.getDuration(), effect.getAmplifier()).withAmbient(effect.isAmbient()).withParticles(effect.hasParticles()).withIcon(effect.hasIcon()));
    }
    return PotionContents.of(BukkitProjectileVersion.basePotion(arrow)).withCustomEffects(effects);
  }

  @Override
  public void setArrowPotion(PotionContents contents) {
    if (!(projectile() instanceof Arrow arrow)) {
      return;
    }
    BukkitProjectileVersion.setBasePotion(arrow, contents.potion());
    for (EffectInstance effect : contents.customEffects()) {
      PotionEffectType type = BukkitResolve.effect(effect.type());
      if (type != null) {
        int duration = effect.isInfinite() ? PotionEffect.INFINITE_DURATION : effect.durationTicks();
        arrow.addCustomEffect(new PotionEffect(type, duration, effect.amplifier(), effect.ambient(), effect.particles(),
            effect.icon()), true);
      }
    }
  }

  @Override
  public int glowingTicks() {
    return projectile() instanceof SpectralArrow spectral ? spectral.getGlowingTicks() : 0;
  }

  @Override
  public void setGlowingTicks(int ticks) {
    if (projectile() instanceof SpectralArrow spectral) {
      spectral.setGlowingTicks(ticks);
    }
  }

  @Override
  public ProjectileSnapshot snapshot() {
    return BukkitProjectileSnapshot.capture(projectile());
  }

  /**
   * Bukkit cannot scale gravity, so a task adds back {@code (1 - scale)} of the type's vanilla pull each tick. Scale 0
   * turns gravity off instead, which is exact.
   */
  @Override
  public void setGravityScale(double scale) {
    Projectile projectile = projectile();
    UUID id = projectile.getUniqueId();
    TaskHandle previous = GRAVITY.remove(id);
    if (previous != null) {
      previous.cancel();
    }
    double pull = GRAVITY_PULL.getOrDefault(type(), 0.0D);
    if (pull == 0.0D || !Double.isFinite(scale)) {
      return;
    }
    if (scale <= 0.0D) {
      projectile.setGravity(false);
      return;
    }
    projectile.setGravity(true);
    AdaptScheduler scheduler = BukkitPlatform.scheduler();
    if (scale == 1.0D || scheduler == null) {
      return;
    }
    double lift = (1.0D - scale) * pull;
    TaskHandle[] handle = new TaskHandle[1];
    handle[0] = scheduler.repeatEntity(this, () -> {
      Projectile live = projectile();
      if (!live.isValid() || live.isOnGround() || (live instanceof AbstractArrow arrow && arrow.isInBlock())) {
        handle[0].cancel();
        GRAVITY.remove(id, handle[0]);
        return;
      }
      live.setVelocity(live.getVelocity().add(new Vector(0.0D, lift, 0.0D)));
    }, 1L, 1L, () -> GRAVITY.remove(id));
    GRAVITY.put(id, handle[0]);
  }

  @Override
  public Vec3 acceleration() {
    if (!(projectile() instanceof Fireball fireball)) {
      return Vec3.ZERO;
    }
    Vector acceleration = acceleration(fireball);
    return new Vec3(acceleration.getX(), acceleration.getY(), acceleration.getZ());
  }

  @Override
  public void setAcceleration(Vec3 acceleration) {
    if (acceleration != null && acceleration.isFinite() && projectile() instanceof Fireball fireball) {
      setAcceleration(fireball, new Vector(acceleration.x(), acceleration.y(), acceleration.z()));
    }
  }

  /** Spigot before 1.20.5 only has the direction, which it scales into the acceleration. */
  private static Vector acceleration(Fireball fireball) {
    try {
      return fireball.getAcceleration();
    } catch (NoSuchMethodError absent) {
      return fireball.getDirection();
    }
  }

  private static void setAcceleration(Fireball fireball, Vector acceleration) {
    try {
      fireball.setAcceleration(acceleration);
    } catch (NoSuchMethodError absent) {
      fireball.setDirection(acceleration);
    }
  }

  @Override
  public void deflect(Vec3 direction, EntityRef newOwner) {
    Projectile projectile = projectile();
    Vector velocity = projectile.getVelocity();
    Vector heading = direction == null || direction.lengthSquared() == 0.0D || !direction.isFinite()
        ? velocity.clone().multiply(-1.0D) : new Vector(direction.x(), direction.y(), direction.z());
    if (heading.lengthSquared() == 0.0D) {
      return;
    }
    heading.normalize();
    if (projectile instanceof Fireball fireball) {
      double power = acceleration(fireball).length();
      setAcceleration(fireball, heading.clone().multiply(power));
    }
    projectile.setVelocity(heading.clone().multiply(velocity.length()));
    if (newOwner != null) {
      setShooter(newOwner);
    }
  }

  @Override
  public void setPickupItem(ItemRef item) {
    if (item != null && !item.isEmpty() && projectile() instanceof AbstractArrow arrow) {
      ItemStack stack = BukkitRefs.item(item).clone();
      try {
        arrow.setItemStack(stack);
      } catch (NoSuchMethodError absent) {
        arrow.setItem(stack);
      }
    }
  }

  @Override
  public void setCharged(boolean charged) {
    if (projectile() instanceof WitherSkull skull) {
      skull.setCharged(charged);
    }
  }
}
