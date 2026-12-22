package art.arcane.adapt.mod.platform.entity;

import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.mixin.AbstractArrowAccess;
import art.arcane.adapt.mod.platform.mixin.ArrowAccess;
import art.arcane.adapt.mod.platform.mixin.ProjectileAccess;
import art.arcane.adapt.mod.platform.mixin.SpectralArrowAccess;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.arrow.SpectralArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.WitherSkull;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ModProjectileRef extends ModEntityRef implements ProjectileRef {
    private static final Map<UUID, TaskHandle> GRAVITY = new ConcurrentHashMap<>();

    public ModProjectileRef(Projectile projectile) {
        super(projectile);
    }

    public Projectile projectile() {
        return (Projectile) handle();
    }

    @Override
    public EntityRef shooter() {
        Entity owner = projectile().getOwner();
        return owner == null ? null : ModRefs.entity(owner);
    }

    @Override
    public UUID shooterId() {
        EntityReference<Entity> owner = ((ProjectileAccess) projectile()).adapt$owner();
        return owner == null ? null : owner.getUUID();
    }

    @Override
    public void setShooter(EntityRef shooter) {
        Projectile current = projectile();
        if (current instanceof AbstractArrow arrow) {
            AbstractArrow.Pickup pickup = arrow.pickup;
            arrow.setOwner(shooter == null ? null : ModRefs.entity(shooter));
            arrow.pickup = pickup;
            return;
        }
        current.setOwner(shooter == null ? null : ModRefs.entity(shooter));
    }

    @Override
    public ItemRef item() {
        Projectile current = projectile();
        if (current instanceof AbstractArrow arrow) {
            return ModRefs.item(arrow.getPickupItemStackOrigin().copy());
        }
        if (current instanceof ItemSupplier supplier) {
            return ModRefs.item(supplier.getItem().copy());
        }
        return ModRefs.item(ItemStack.EMPTY);
    }

    @Override
    public void setItem(ItemRef item) {
        if (projectile() instanceof ThrowableItemProjectile throwable) {
            throwable.setItem(ModRefs.item(item).copy());
        }
    }

    @Override
    public double damage() {
        return projectile() instanceof AbstractArrow arrow ? ((AbstractArrowAccess) arrow).adapt$baseDamage() : Double.NaN;
    }

    @Override
    public void setDamage(double damage) {
        if (projectile() instanceof AbstractArrow arrow) {
            arrow.setBaseDamage(damage);
        }
    }

    @Override
    public boolean isCritical() {
        return projectile() instanceof AbstractArrow arrow && arrow.isCritArrow();
    }

    @Override
    public void setCritical(boolean critical) {
        if (projectile() instanceof AbstractArrow arrow) {
            arrow.setCritArrow(critical);
        }
    }

    @Override
    public boolean canPickup() {
        return projectile() instanceof AbstractArrow arrow && arrow.pickup == AbstractArrow.Pickup.ALLOWED;
    }

    @Override
    public void setCanPickup(boolean pickup) {
        if (projectile() instanceof AbstractArrow arrow) {
            arrow.pickup = pickup ? AbstractArrow.Pickup.ALLOWED : AbstractArrow.Pickup.DISALLOWED;
        }
    }

    @Override
    public ArrowPickup pickupRule() {
        if (!(projectile() instanceof AbstractArrow arrow)) {
            return ArrowPickup.DISALLOWED;
        }
        return switch (arrow.pickup) {
            case ALLOWED -> ArrowPickup.ALLOWED;
            case CREATIVE_ONLY -> ArrowPickup.CREATIVE_ONLY;
            case DISALLOWED -> ArrowPickup.DISALLOWED;
        };
    }

    @Override
    public void setPickupRule(ArrowPickup rule) {
        if (projectile() instanceof AbstractArrow arrow) {
            arrow.pickup = switch (rule) {
                case ALLOWED -> AbstractArrow.Pickup.ALLOWED;
                case CREATIVE_ONLY -> AbstractArrow.Pickup.CREATIVE_ONLY;
                case DISALLOWED -> AbstractArrow.Pickup.DISALLOWED;
            };
        }
    }

    @Override
    public int pierceLevel() {
        return projectile() instanceof AbstractArrow arrow ? arrow.getPierceLevel() : 0;
    }

    @Override
    public void setPierceLevel(int level) {
        if (projectile() instanceof AbstractArrow arrow) {
            ((AbstractArrowAccess) arrow).adapt$setPierceLevel((byte) Math.max(0, Math.min(127, level)));
        }
    }

    @Override
    public boolean isInBlock() {
        return projectile() instanceof AbstractArrow arrow && ((AbstractArrowAccess) arrow).adapt$isInGround();
    }

    @Override
    public boolean shotFromCrossbow() {
        if (!(projectile() instanceof AbstractArrow arrow)) {
            return false;
        }
        ItemStack weapon = arrow.getWeaponItem();
        return weapon != null && weapon.is(Items.CROSSBOW);
    }

    @Override
    public void setRotation(float yaw, float pitch) {
        Projectile current = projectile();
        current.absSnapRotationTo(yaw, pitch);
        current.needsSync = true;
    }

    @Override
    public PotionContents arrowPotion() {
        if (!(projectile() instanceof Arrow arrow)) {
            return PotionContents.EMPTY;
        }
        return ModRefs.item(arrow.getPickupItemStackOrigin()).potionContents()
            .map((PotionContents contents) -> PotionContents.of(contents.potion()).withCustomEffects(contents.customEffects()))
            .orElse(PotionContents.EMPTY);
    }

    @Override
    public void setArrowPotion(PotionContents contents) {
        if (!(projectile() instanceof Arrow arrow)) {
            return;
        }
        List<MobEffectInstance> effects = new ArrayList<>(contents.customEffects().size());
        for (EffectInstance effect : contents.customEffects()) {
            Holder<MobEffect> type = ModConversions.effect(effect.type());
            if (type != null) {
                int duration = effect.isInfinite() ? MobEffectInstance.INFINITE_DURATION : effect.durationTicks();
                effects.add(new MobEffectInstance(type, duration, effect.amplifier(), effect.ambient(), effect.particles(),
                    effect.icon()));
            }
        }
        Optional<Holder<Potion>> potion = contents.potion() == null ? Optional.empty()
            : BuiltInRegistries.POTION.get(ModConversions.identifier(contents.potion())).map((Holder.Reference<Potion> ref) -> ref);
        ((ArrowAccess) arrow).adapt$setPotionContents(
            new net.minecraft.world.item.alchemy.PotionContents(potion, Optional.empty(), effects, Optional.empty()));
    }

    @Override
    public int glowingTicks() {
        return projectile() instanceof SpectralArrow spectral ? ((SpectralArrowAccess) spectral).adapt$duration() : 0;
    }

    @Override
    public void setGlowingTicks(int ticks) {
        if (projectile() instanceof SpectralArrow spectral) {
            ((SpectralArrowAccess) spectral).adapt$setDuration(ticks);
        }
    }

    @Override
    public ProjectileSnapshot snapshot() {
        return ModProjectileSnapshot.capture(projectile());
    }
    @Override
    public void setGravityScale(double scale) {
        Projectile projectile = projectile();
        UUID id = projectile.getUUID();
        TaskHandle previous = GRAVITY.remove(id);
        if (previous != null) {
            previous.cancel();
        }
        if (!Double.isFinite(scale)) {
            return;
        }
        if (scale <= 0.0D) {
            projectile.setNoGravity(true);
            return;
        }
        projectile.setNoGravity(false);
        AdaptScheduler scheduler = ModPlatform.scheduler();
        if (scale == 1.0D || scheduler == null) {
            return;
        }
        double factor = 1.0D - scale;
        TaskHandle[] handle = new TaskHandle[1];
        handle[0] = scheduler.repeatEntity(this, () -> {
            Projectile live = projectile();
            if (live.isRemoved() || live.onGround() || isInBlock()) {
                handle[0].cancel();
                GRAVITY.remove(id, handle[0]);
                return;
            }
            live.setDeltaMovement(live.getDeltaMovement().add(0.0D, factor * live.getGravity(), 0.0D));
        }, 1L, 1L, () -> GRAVITY.remove(id));
        GRAVITY.put(id, handle[0]);
    }

    @Override
    public Vec3 acceleration() {
        if (!(projectile() instanceof AbstractHurtingProjectile hurting)) {
            return Vec3.ZERO;
        }
        net.minecraft.world.phys.Vec3 heading = hurting.getDeltaMovement().normalize();
        return ModConversions.vec(heading.scale(hurting.accelerationPower));
    }

    @Override
    public void setAcceleration(Vec3 acceleration) {
        if (acceleration == null || !acceleration.isFinite() || !(projectile() instanceof AbstractHurtingProjectile hurting)) {
            return;
        }
        net.minecraft.world.phys.Vec3 wanted = ModConversions.vec(acceleration);
        hurting.accelerationPower = wanted.length();
        if (wanted.lengthSqr() > 0.0D) {
            double speed = hurting.getDeltaMovement().length();
            hurting.setDeltaMovement(wanted.normalize().scale(speed));
            hurting.needsSync = true;
        }
    }

    @Override
    public void deflect(Vec3 direction, EntityRef newOwner) {
        Projectile projectile = projectile();
        net.minecraft.world.phys.Vec3 velocity = projectile.getDeltaMovement();
        net.minecraft.world.phys.Vec3 heading = direction == null || !direction.isFinite() || direction.lengthSquared() == 0.0D
            ? velocity.scale(-1.0D) : ModConversions.vec(direction);
        if (heading.lengthSqr() == 0.0D) {
            return;
        }
        projectile.setDeltaMovement(heading.normalize().scale(velocity.length()));
        projectile.needsSync = true;
        if (newOwner != null) {
            setShooter(newOwner);
        }
    }

    @Override
    public void setCharged(boolean charged) {
        if (projectile() instanceof WitherSkull skull) {
            skull.setDangerous(charged);
        }
    }
}
