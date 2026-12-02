package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The flight of a thrown item or block: arc under gravity and drag, spin, pierce through creatures, stick or land on
 * blocks, and a return flight to the thrower that passes through blocks.
 */
public final class ThrownFlight {
    public static final double RETURN_SPEED = 1.4D;
    public static final double RETURN_TURN = 25.0D;
    public static final double CLOSE_TURN = 90.0D;
    public static final double CLOSE_RANGE = 4.0D;
    public static final double REBOUND = -0.2D;
    public static final double CATCH_DISTANCE = 1.2D;
    public static final int RETURN_LIFETIME = 100;
    public static final double DEFLECT = -0.1D;

    public enum Phase {
        FLYING, STUCK, RETURNING, DONE
    }

    public enum EventType {
        HIT_ENTITY, HIT_BLOCK, LANDED, RETURNED, EXPIRED
    }

    public record Event(EventType type, @Nullable Contact contact) {
    }

    private final ThrownSpec spec;
    private final Set<Integer> struck = new HashSet<>();
    private final Set<Integer> returnStruck = new HashSet<>();
    private Vec3 position;
    private Vec3 velocity;
    private Phase phase = Phase.FLYING;
    private float angle;
    private float previousAngle;
    private int ticks;
    private int returningTicks;
    private int pierced;
    private boolean spent;

    /** Never strikes the entity with this id, such as the body it carries. */
    public void ignore(int entityId) {
        if (entityId >= 0) {
            struck.add(entityId);
            returnStruck.add(entityId);
        }
    }

    public ThrownFlight(ThrownSpec spec, Vec3 position, Vec3 velocity, int throwerId) {
        this.spec = spec;
        this.position = position;
        this.velocity = velocity;
        if (throwerId >= 0) {
            struck.add(throwerId);
            returnStruck.add(throwerId);
        }
    }

    /** One tick. {@code home} is where the thrower catches it, null when the thrower is gone. */
    public List<Event> step(Collider collider, @Nullable Vec3 home) {
        List<Event> events = new ArrayList<>(2);
        if (phase == Phase.DONE) {
            return events;
        }
        ticks++;
        previousAngle = angle;
        if (phase != Phase.RETURNING && ticks > spec.lifetimeTicks()) {
            if (!startReturn(home)) {
                finish(events, EventType.EXPIRED, null);
                return events;
            }
        }
        if (phase != Phase.RETURNING && spec.returns() == ThrownSpec.Return.AFTER_TICKS && ticks >= spec.returnTicks()) {
            startReturn(home);
        }
        switch (phase) {
            case FLYING -> fly(collider, home, events);
            case STUCK -> velocity = Vec3.ZERO;
            case RETURNING -> flyHome(collider, home, events);
            default -> {
            }
        }
        return events;
    }

    private void fly(Collider collider, @Nullable Vec3 home, List<Event> events) {
        angle = FlightMath.spin(angle, spec.spin());
        Vec3 to = position.add(velocity);
        Contact contact = collider.sweep(position, to, !spent, struck);
        if (contact == null) {
            position = to;
            velocity = FlightMath.integrate(velocity, spec.gravity(), spec.drag());
            return;
        }
        if (contact.isEntity()) {
            struck.add(contact.entityId());
            events.add(new Event(EventType.HIT_ENTITY, contact));
            if (pierced < spec.pierce()) {
                pierced++;
                position = to;
                velocity = FlightMath.integrate(velocity, spec.gravity(), spec.drag());
                return;
            }
            position = contact.point();
            if (spec.returns() == ThrownSpec.Return.ON_HIT && startReturn(home)) {
                return;
            }
            spent = true;
            velocity = velocity.multiply(DEFLECT);
            return;
        }
        position = contact.point();
        events.add(new Event(EventType.HIT_BLOCK, contact));
        ThrownSpec.Return returns = spec.returns();
        if ((returns == ThrownSpec.Return.ON_HIT || returns == ThrownSpec.Return.ON_LAND) && startReturn(home)) {
            return;
        }
        events.add(new Event(EventType.LANDED, contact));
        velocity = Vec3.ZERO;
        if (spec.placeOnLand()) {
            phase = Phase.DONE;
        } else {
            phase = Phase.STUCK;
        }
    }

    private void flyHome(Collider collider, @Nullable Vec3 home, List<Event> events) {
        returningTicks++;
        if (home == null || returningTicks > RETURN_LIFETIME) {
            finish(events, EventType.EXPIRED, null);
            return;
        }
        angle = FlightMath.spin(angle, spec.spin());
        double turn = position.distance(home) < CLOSE_RANGE ? CLOSE_TURN : RETURN_TURN;
        velocity = FlightMath.steerHome(position, home, velocity, RETURN_SPEED, turn);
        Vec3 to = position.add(velocity);
        Contact contact = collider.sweep(position, to, true, returnStruck);
        if (contact != null && contact.isEntity()) {
            returnStruck.add(contact.entityId());
            events.add(new Event(EventType.HIT_ENTITY, contact));
        }
        position = to;
        if (position.distance(home) <= CATCH_DISTANCE) {
            finish(events, EventType.RETURNED, null);
        }
    }

    /** Starts the return flight now; false when there is nothing to return to or it is not meant to return. */
    public boolean recall(@Nullable Vec3 home) {
        return recall(home, REBOUND);
    }

    /** Starts the return flight now with the velocity scaled by {@code carry}, such as 1 for a flight already headed home. */
    public boolean recall(@Nullable Vec3 home, double carry) {
        if (phase == Phase.DONE || home == null) {
            return false;
        }
        phase = Phase.RETURNING;
        returningTicks = 0;
        velocity = velocity.multiply(carry);
        return true;
    }

    private boolean startReturn(@Nullable Vec3 home) {
        if (spec.returns() == ThrownSpec.Return.NEVER) {
            return false;
        }
        return recall(home);
    }

    private void finish(List<Event> events, EventType type, @Nullable Contact contact) {
        events.add(new Event(type, contact));
        phase = Phase.DONE;
        velocity = Vec3.ZERO;
    }

    /** Replaces the velocity of a flight still in the air, so it may strike again; false otherwise. */
    public boolean redirect(Vec3 newVelocity) {
        if (phase != Phase.FLYING || newVelocity == null || !newVelocity.isFinite()) {
            return false;
        }
        velocity = newVelocity;
        spent = false;
        return true;
    }

    public void stop() {
        phase = Phase.DONE;
    }

    public Phase phase() {
        return phase;
    }

    public Vec3 position() {
        return position;
    }

    public Vec3 velocity() {
        return velocity;
    }

    public float angle() {
        return angle;
    }

    public float previousAngle() {
        return previousAngle;
    }

    public int ticks() {
        return ticks;
    }

    public int pierced() {
        return pierced;
    }
}
