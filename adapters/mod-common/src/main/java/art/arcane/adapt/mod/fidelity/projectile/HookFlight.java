package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/** A hook on a rope: it flies until it bites a block, then the rope holds whoever swings from it to its length. */
public final class HookFlight {
    public static final double GRAVITY = 0.04D;
    public static final double DRAG = 0.01D;
    public static final double MIN_LENGTH = 1.0D;

    public enum Phase {
        FLYING, LATCHED, DONE
    }

    private final double maxLength;
    private final Set<Integer> skip;
    private Vec3 position;
    private Vec3 velocity;
    private Phase phase = Phase.FLYING;
    private double length;

    public HookFlight(Vec3 position, Vec3 velocity, double maxLength, int ownerId) {
        this.position = position;
        this.velocity = velocity;
        this.maxLength = maxLength;
        this.skip = ownerId >= 0 ? Set.of(ownerId) : Set.of();
    }

    /** One tick of the hook itself; {@code owner} is where the rope starts. */
    public Phase step(Collider collider, Vec3 owner) {
        if (phase != Phase.FLYING) {
            return phase;
        }
        Vec3 to = position.add(velocity);
        Contact contact = collider.sweep(position, to, false, skip);
        if (contact != null && !contact.isEntity()) {
            position = contact.point();
            velocity = Vec3.ZERO;
            length = Math.max(MIN_LENGTH, Math.min(maxLength, owner.distance(position)));
            phase = Phase.LATCHED;
            return phase;
        }
        position = to;
        velocity = FlightMath.integrate(velocity, GRAVITY, DRAG);
        if (owner.distance(position) > maxLength) {
            phase = Phase.DONE;
        }
        return phase;
    }

    /** The owner's velocity after the rope pulls it back onto its swing; unchanged unless latched. */
    public Vec3 swing(Vec3 ownerPosition, Vec3 ownerVelocity) {
        if (phase != Phase.LATCHED) {
            return ownerVelocity;
        }
        return FlightMath.rope(ownerPosition, ownerVelocity, position, length);
    }

    /** Shortens the rope by {@code amount}, down to its minimum. */
    public void reel(double amount) {
        length = Math.max(MIN_LENGTH, Math.min(maxLength, length - amount));
    }

    public void release() {
        phase = Phase.DONE;
    }

    public Phase phase() {
        return phase;
    }

    public Vec3 position() {
        return position;
    }

    public double length() {
        return length;
    }

    public @Nullable Vec3 anchor() {
        return phase == Phase.LATCHED ? position : null;
    }
}
