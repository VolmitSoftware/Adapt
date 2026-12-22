package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.registry.ModRegistries;
import art.arcane.adapt.mod.registry.entity.AdaptBolt;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import art.arcane.adapt.mod.registry.entity.AdaptHook;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** Styled projectiles as the bolt entity. */
public final class ModBoltPort implements BoltPort {
    private static final Id TRIDENT = Id.minecraft("trident");

    private final ProjectileRuntime runtime = ProjectileRuntime.INSTANCE;

    public ModBoltPort() {
        AdaptBolt.install();
        AdaptHook.install();
        runtime.start();
    }

    @Override
    public boolean available() {
        return FlightBodies.boltsReady() && ModRegistries.registered();
    }

    @Override
    public Optional<Bolt> fire(EntityRef shooter, Loc from, Vec3 velocity, BoltSpec spec) {
        if (!available() || from == null || velocity == null || spec == null) {
            return Optional.empty();
        }
        Vec3 launch = velocity.add(carried(shooter).multiply(spec.inheritMotion()));
        return FlightBodies.bolt(from, spec.style(), spec.trail()).map(body -> {
            BoltFlight flight = new BoltFlight(spec, from.position(), launch, ProjectileRuntime.id(shooter));
            ModBolt bolt = new ModBolt(body, flight, spec, shooter);
            body.place(from.position(), launch, 0.0F);
            if (spec.shows() != null && ModRefs.entity(bolt.entity()) instanceof AdaptEntity entity) {
                entity.shownItem(ModRefs.item(AdaptApi.platform().host().items().create(spec.shows())));
            }
            runtime.add(bolt);
            return bolt;
        });
    }

    @Override
    public Optional<Bolt> adopt(ProjectileRef projectile, BoltSpec spec) {
        if (!available() || projectile == null || !projectile.isValid() || refuses(projectile)) {
            return Optional.empty();
        }
        ItemRef look = spec.keepLook() ? projectile.item() : null;
        BoltSpec adopted = spec.inheritMotion() == 0.0D ? spec : withoutInheritance(spec);
        Optional<Bolt> bolt = fire(projectile.shooter(), projectile.location(), projectile.velocity(), adopted);
        if (bolt.isPresent()) {
            if (look != null && !look.isEmpty() && ModRefs.entity(bolt.get().entity()) instanceof AdaptEntity entity) {
                entity.shownItem(ModRefs.item(look));
            }
            projectile.remove();
        }
        return bolt;
    }

    /**
     * A thrown trident is the thrower's own weapon and a bolt ends without dropping it, so it is never adopted; every
     * caller then keeps the vanilla trident.
     */
    static boolean refuses(ProjectileRef projectile) {
        return TRIDENT.equals(projectile.type());
    }

    @Override
    public boolean reverse(ProjectileRef projectile, @Nullable EntityRef newOwner, double speed) {
        if (projectile == null || !projectile.isValid() || !Double.isFinite(speed)) {
            return false;
        }
        Vec3 velocity = projectile.velocity();
        if (velocity.lengthSquared() < 1.0E-9D) {
            return false;
        }
        Vec3 back = velocity.multiply(-speed);
        projectile.setVelocity(back);
        double flat = Math.sqrt(back.x() * back.x() + back.z() * back.z());
        projectile.setRotation((float) Math.toDegrees(Math.atan2(back.x(), back.z())),
                (float) Math.toDegrees(Math.atan2(back.y(), flat)));
        // A trident keeps its thrower, so its Loyalty return stays with them.
        if (newOwner != null && !refuses(projectile)) {
            projectile.setShooter(newOwner);
        }
        return true;
    }

    private static Vec3 carried(@Nullable EntityRef shooter) {
        if (shooter == null || !shooter.isValid()) {
            return Vec3.ZERO;
        }
        EntityRef vehicle = shooter.vehicle();
        return vehicle != null && vehicle.isValid() ? vehicle.velocity() : shooter.velocity();
    }

    private static BoltSpec withoutInheritance(BoltSpec spec) {
        return new BoltSpec(spec.style(), spec.gravity(), spec.drag(), spec.bounces(), spec.pierce(), spec.damage(),
                spec.pins(), spec.lifetimeTicks(), spec.trail(), spec.onHit(), spec.waterSkips(), spec.waterDrag(),
                spec.bounceOn(), spec.keepLook(), 0.0D, spec.shows());
    }
}
