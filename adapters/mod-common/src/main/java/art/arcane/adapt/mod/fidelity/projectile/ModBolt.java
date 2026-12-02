package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** A bolt in flight on a mod server. */
final class ModBolt implements Bolt, ProjectileRuntime.Ticking {
    static final int PIN_TICKS = 60;

    private final FlightBody body;
    private final BoltFlight flight;
    private final BoltSpec spec;
    private final @Nullable EntityRef shooter;
    private @Nullable EntityRef homing;
    private @Nullable EntityRef pinned;
    private @Nullable Vec3 pinAt;
    private int pinTicks;

    ModBolt(FlightBody body, BoltFlight flight, BoltSpec spec, @Nullable EntityRef shooter) {
        this.body = body;
        this.flight = flight;
        this.spec = spec;
        this.shooter = shooter;
    }

    @Override
    public EntityRef entity() {
        return body.entity();
    }

    @Override
    public boolean active() {
        return flight.phase() != BoltFlight.Phase.DONE && body.entity().isValid();
    }

    @Override
    public void steer(Vec3 velocity) {
        flight.steer(Objects.requireNonNull(velocity, "velocity"));
    }

    @Override
    public void home(EntityRef target, double degreesPerTick) {
        this.homing = target;
        flight.home(degreesPerTick);
        link(target == null ? -1 : target.entityId(), degreesPerTick);
    }

    /** Tells clients what the bolt homes on so they can fly the same curve between server updates. */
    private void link(int targetId, double degreesPerTick) {
        if (ModRefs.entity(body.entity()) instanceof AdaptEntity entity) {
            entity.link(targetId, (float) degreesPerTick);
        }
    }

    @Override
    public void remove() {
        discard();
    }

    @Override
    public boolean tick() {
        if (!body.entity().isValid()) {
            flight.stop();
            return false;
        }
        if (flight.phase() == BoltFlight.Phase.PINNED) {
            return holdPin();
        }
        List<BoltFlight.Hit> hits = flight.step(body.collider(), homingPoint());
        body.place(flight.position(), flight.velocity(), 0.0F);
        for (BoltFlight.Hit hit : hits) {
            handle(hit);
        }
        if (flight.phase() == BoltFlight.Phase.DONE) {
            if (flight.expired()) {
                body.discard();
            } else {
                body.land(flight.position(), false);
            }
            return false;
        }
        return true;
    }

    private boolean holdPin() {
        pinTicks++;
        EntityRef target = pinned;
        if (target == null || pinAt == null || !target.isValid() || target.isDead() || pinTicks > PIN_TICKS) {
            flight.stop();
            body.discard();
            return false;
        }
        body.pin(target, pinAt);
        return true;
    }

    private void handle(BoltFlight.Hit hit) {
        Contact contact = hit.contact();
        WorldRef world = body.entity().world();
        Loc at = Loc.of(world, contact.point());
        EntityRef struck = null;
        BlockRef block = null;
        if (contact.isEntity()) {
            struck = body.entity(contact.entityId());
            if (struck == null || !ProjectileRuntime.mayHurt(shooter, struck)) {
                return;
            }
            if (spec.damage() > 0.0D && struck instanceof LivingRef living) {
                if (shooter != null) {
                    living.damage(spec.damage(), shooter);
                } else {
                    living.damage(spec.damage(), body.entity());
                }
            }
            if (hit.pin() != null) {
                pinned = struck;
                pinAt = hit.pin();
                body.pin(struck, hit.pin());
            }
        } else if (contact.block() != null) {
            block = world.blockAt(contact.block());
        }
        Consumer<BoltHit> onHit = spec.onHit();
        if (onHit != null) {
            onHit.accept(new BoltHit(this, struck, block, at, flight.velocity(), hit.bounce(), hit.last()));
        }
    }

    private @Nullable Vec3 homingPoint() {
        EntityRef target = homing;
        if (target == null) {
            return null;
        }
        if (!target.isValid() || target.isDead() || !target.world().equals(body.entity().world())) {
            homing = null;
            flight.home(0.0D);
            link(target.entityId(), 0.0D);
            return null;
        }
        return ProjectileRuntime.middle(target);
    }

    @Override
    public void discard() {
        flight.stop();
        body.discard();
    }
}
