package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The flight of a bolt: homing turn, bounces off blocks, pierce through creatures, and pinning to the wall behind. */
public final class BoltFlight {
    public static final double RESTITUTION = 0.8D;
    public static final double SURFACE_LIFT = 0.05D;
    public static final double PIN_REACH = 3.0D;
    public static final double VANILLA_WATER_DRAG = 0.4D;
    public static final double SKIP_SLOPE = 0.35D;
    public static final double SKIP_KEEP = 0.6D;

    public enum Phase {
        FLYING, PINNED, DONE
    }

    /** A hit; {@code bounce} counts the bounces before it, {@code last} ends the flight, {@code pin} is the wall point. */
    public record Hit(Contact contact, int bounce, boolean last, @Nullable Vec3 pin) {
    }

    private final BoltSpec spec;
    private final Set<Integer> struck = new HashSet<>();
    private Vec3 position;
    private Vec3 velocity;
    private Phase phase = Phase.FLYING;
    private int ticks;
    private int bounce;
    private int pierced;
    private int skips;
    private double homingDegrees;
    private boolean expired;

    public BoltFlight(BoltSpec spec, Vec3 position, Vec3 velocity, int shooterId) {
        this.spec = spec;
        this.position = position;
        this.velocity = velocity;
        if (shooterId >= 0) {
            struck.add(shooterId);
        }
    }

    public void home(double degreesPerTick) {
        this.homingDegrees = degreesPerTick;
    }

    public void steer(Vec3 newVelocity) {
        this.velocity = newVelocity;
    }

    /** One tick; {@code target} is the homing target's middle, null when not homing. */
    public List<Hit> step(Collider collider, @Nullable Vec3 target) {
        List<Hit> hits = new ArrayList<>(1);
        if (phase != Phase.FLYING) {
            return hits;
        }
        ticks++;
        if (ticks > spec.lifetimeTicks()) {
            expired = true;
            phase = Phase.DONE;
            return hits;
        }
        if (target != null && homingDegrees > 0.0D) {
            velocity = FlightMath.home(velocity, target.subtract(position), homingDegrees);
        }
        Vec3 to = position.add(velocity);
        boolean wet = collider.inWater(position);
        if (!wet && skips < spec.waterSkips() && collider.inWater(to) && skims()) {
            skips++;
            double surface = Math.floor(to.y()) + 1.0D;
            velocity = new Vec3(velocity.x() * SKIP_KEEP, -velocity.y() * SKIP_KEEP, velocity.z() * SKIP_KEEP);
            position = new Vec3(to.x(), Math.max(surface, position.y()) + SURFACE_LIFT, to.z());
            return hits;
        }
        Contact contact = collider.sweep(position, to, true, struck);
        if (contact == null) {
            position = to;
            velocity = FlightMath.integrate(velocity, spec.gravity(), wet ? waterDrag() : spec.drag());
            return hits;
        }
        if (contact.isEntity()) {
            struck.add(contact.entityId());
            if (spec.pins()) {
                Vec3 pin = pinPoint(collider, contact.point());
                position = pin == null ? contact.point() : pin;
                phase = pin == null ? Phase.DONE : Phase.PINNED;
                hits.add(new Hit(contact, bounce, true, pin));
                return hits;
            }
            boolean last = pierced >= spec.pierce();
            hits.add(new Hit(contact, bounce, last, null));
            if (last) {
                position = contact.point();
                phase = Phase.DONE;
                return hits;
            }
            pierced++;
            position = to;
            velocity = FlightMath.integrate(velocity, spec.gravity(), wet ? waterDrag() : spec.drag());
            return hits;
        }
        if (bounce < spec.bounces() && bouncesOff(collider, contact)) {
            hits.add(new Hit(contact, bounce, false, null));
            bounce++;
            velocity = FlightMath.reflect(velocity, contact.normal(), RESTITUTION);
            position = contact.point().add(contact.normal().multiply(SURFACE_LIFT));
            return hits;
        }
        hits.add(new Hit(contact, bounce, true, null));
        position = contact.point();
        phase = Phase.DONE;
        return hits;
    }

    private boolean skims() {
        double flat = Math.sqrt(velocity.x() * velocity.x() + velocity.z() * velocity.z());
        return velocity.y() < 0.0D && flat > 1.0E-6D && -velocity.y() <= flat * SKIP_SLOPE;
    }

    private double waterDrag() {
        return spec.waterDrag() < 0.0D ? VANILLA_WATER_DRAG : spec.waterDrag();
    }

    private boolean bouncesOff(Collider collider, Contact contact) {
        if (spec.bounceOn() == null) {
            return true;
        }
        BlockRef block = contact.block() == null ? null : collider.block(contact.block());
        return block != null && spec.bounceOn().test(block);
    }

    public int skips() {
        return skips;
    }

    private @Nullable Vec3 pinPoint(Collider collider, Vec3 from) {
        if (velocity.lengthSquared() < 1.0E-9D) {
            return null;
        }
        Vec3 reach = from.add(velocity.normalize().multiply(PIN_REACH));
        Contact wall = collider.sweep(from, reach, false, struck);
        return wall == null || wall.isEntity() ? null : wall.point();
    }

    public void stop() {
        phase = Phase.DONE;
    }

    public Phase phase() {
        return phase;
    }

    public boolean expired() {
        return expired;
    }

    public Vec3 position() {
        return position;
    }

    public Vec3 velocity() {
        return velocity;
    }

    public int bounces() {
        return bounce;
    }

    public int ticks() {
        return ticks;
    }
}
