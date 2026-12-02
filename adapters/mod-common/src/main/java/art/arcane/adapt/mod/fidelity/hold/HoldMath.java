package art.arcane.adapt.mod.fidelity.hold;

import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.platform.value.Vec3;

/** Mass, time limit, slow, throw and impact numbers of a hold, shared by the server and the client. */
public final class HoldMath {
    public static final double VOLUME_MASS = 50.0D;
    public static final double HEALTH_MASS = 2.0D;
    public static final double BLOCK_BASE_MASS = 40.0D;
    public static final double HARDNESS_MASS = 10.0D;
    public static final int UNTIMED_LIMIT = 200;
    public static final int MIN_LIMIT = 20;
    public static final double PLAYER_LIMIT_SHARE = 0.5D;
    public static final int PLAYER_MAX_LIMIT = 70;
    public static final double MASS_LIMIT_SHARE = 0.75D;
    public static final int BREAK_FREE_TAPS = 5;
    public static final double MAX_SLOW = 0.9D;
    public static final double BASE_THROW_SPEED = 1.6D;
    public static final double MASS_THROW_SHARE = 0.6D;
    public static final double THROW_LIFT = 0.15D;
    public static final double IMPACT_THRESHOLD = 0.35D;
    public static final double IMPACT_SCALE = 1.5D;
    public static final double CONTACT_SHARE = 0.75D;
    public static final double MAX_IMPACT_DAMAGE = 24.0D;
    public static final double HAND_DROP = 0.35D;
    public static final double HAND_SIDE = 0.36D;
    public static final double HAND_REACH = 0.8D;

    private HoldMath() {
    }

    /** Mass of a creature from its bounding box and maximum health. */
    public static double mass(double width, double height, double maxHealth) {
        double volume = Math.max(0.0D, width) * Math.max(0.0D, width) * Math.max(0.0D, height);
        return volume * VOLUME_MASS + Math.max(0.0D, maxHealth) * HEALTH_MASS;
    }

    /** Mass of a full block; an unbreakable block (negative hardness) is infinitely heavy. */
    public static double blockMass(float hardness) {
        if (hardness < 0.0F || !Float.isFinite(hardness)) {
            return Double.POSITIVE_INFINITY;
        }
        return BLOCK_BASE_MASS + hardness * HARDNESS_MASS;
    }

    public static boolean holdable(double mass, double maxMass) {
        return Double.isFinite(mass) && mass > 0.0D && mass <= maxMass;
    }

    /** Share of the mass cap, 0 to 1. */
    public static double ratio(double mass, double maxMass) {
        if (maxMass <= 0.0D || !Double.isFinite(mass)) {
            return 1.0D;
        }
        return clamp(mass / maxMass, 0.0D, 1.0D);
    }

    /**
     * Ticks the hold lasts; 0 means until released. A held player always gets a limit, half the usual one and under
     * the server's floating kick.
     */
    public static int limitTicks(int maxTicks, HoldSpec.BreakFree mode, double mass, double maxMass, boolean player) {
        double base = maxTicks > 0 ? maxTicks : 0.0D;
        if (base == 0.0D && (mode == HoldSpec.BreakFree.BY_MASS || player)) {
            base = UNTIMED_LIMIT;
        }
        if (base == 0.0D) {
            return 0;
        }
        if (player) {
            base *= PLAYER_LIMIT_SHARE;
        }
        if (mode == HoldSpec.BreakFree.BY_MASS) {
            base *= 1.0D - MASS_LIMIT_SHARE * ratio(mass, maxMass);
        }
        int limit = Math.max(MIN_LIMIT, (int) Math.round(base));
        return player ? Math.min(PLAYER_MAX_LIMIT, limit) : limit;
    }

    /** Share of the holder's movement speed lost; a heavier hold slows more. */
    public static double holderSlow(double specSlow, double mass, double maxMass) {
        return clamp(specSlow * (0.5D + 0.5D * ratio(mass, maxMass)), 0.0D, MAX_SLOW);
    }

    /** Velocity of a throw along {@code look}; heavier things fly slower and every throw lifts a little. */
    public static Vec3 throwVelocity(Vec3 look, double mass, double maxMass) {
        Vec3 direction = look.lengthSquared() < 1.0E-8D ? Vec3.ZERO : look.normalize();
        double speed = BASE_THROW_SPEED * (1.0D - MASS_THROW_SHARE * ratio(mass, maxMass));
        return direction.multiply(speed).add(0.0D, THROW_LIFT, 0.0D);
    }

    /** Damage a thrown creature takes when it hits something at {@code speed} blocks per tick. */
    public static double impactDamage(double speed, double mass) {
        if (speed <= IMPACT_THRESHOLD || mass <= 0.0D) {
            return 0.0D;
        }
        return Math.min(MAX_IMPACT_DAMAGE, (speed - IMPACT_THRESHOLD) * Math.sqrt(mass) * IMPACT_SCALE);
    }

    /** Damage the thing a thrown creature lands on takes. */
    public static double contactDamage(double speed, double mass) {
        return impactDamage(speed, mass) * CONTACT_SHARE;
    }

    /** How hard the held thing struggles, 0 to 1; it rises toward the end of a timed hold. */
    public static float struggle(int heldTicks, int limitTicks, double mass, double maxMass) {
        double weight = 0.5D + 0.5D * ratio(mass, maxMass);
        if (limitTicks <= 0) {
            return (float) (0.25D * weight);
        }
        return (float) (clamp((double) heldTicks / limitTicks, 0.0D, 1.0D) * weight);
    }

    /**
     * The holding hand: below the eye, to the right of the body and out along the look. {@code offset} is in the
     * holder's frame: x right, y up, z forward.
     */
    public static Vec3 handPoint(Vec3 eye, float yaw, float pitch, float bodyYaw, Vec3 offset) {
        double bodyRadians = Math.toRadians(bodyYaw);
        Vec3 right = new Vec3(-Math.cos(bodyRadians), 0.0D, -Math.sin(bodyRadians));
        Vec3 forward = new Vec3(-Math.sin(bodyRadians), 0.0D, Math.cos(bodyRadians));
        Vec3 look = Vec3.fromRotation(yaw, pitch);
        return eye.add(0.0D, -HAND_DROP, 0.0D)
                .add(right.multiply(HAND_SIDE + offset.x()))
                .add(0.0D, offset.y(), 0.0D)
                .add(forward.multiply(offset.z()))
                .add(look.multiply(HAND_REACH));
    }

    /** Where a held thing of {@code height} stands so its middle sits in the hand. */
    public static Vec3 seatPoint(Vec3 hand, double height) {
        return hand.add(0.0D, -height * 0.5D, 0.0D);
    }

    /** A small sideways shake for a struggling held thing; {@code phase} advances with time. */
    public static Vec3 shake(float struggle, double phase) {
        double amplitude = 0.06D * clamp(struggle, 0.0D, 1.0D);
        return new Vec3(Math.sin(phase * 2.3D) * amplitude, Math.sin(phase * 3.1D) * amplitude * 0.5D,
                Math.cos(phase * 1.7D) * amplitude);
    }

    static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /** The outward face a body moving along {@code velocity} struck: up when it came to rest on the ground. */
    static Vec3 faceNormal(Vec3 velocity, boolean ground) {
        if (ground) {
            return Vec3.UP;
        }
        double ax = Math.abs(velocity.x());
        double ay = Math.abs(velocity.y());
        double az = Math.abs(velocity.z());
        if (ax < 1.0E-9D && ay < 1.0E-9D && az < 1.0E-9D) {
            return Vec3.ZERO;
        }
        if (ax >= ay && ax >= az) {
            return new Vec3(-Math.signum(velocity.x()), 0.0D, 0.0D);
        }
        if (az >= ay) {
            return new Vec3(0.0D, 0.0D, -Math.signum(velocity.z()));
        }
        return new Vec3(0.0D, -Math.signum(velocity.y()), 0.0D);
    }
}
