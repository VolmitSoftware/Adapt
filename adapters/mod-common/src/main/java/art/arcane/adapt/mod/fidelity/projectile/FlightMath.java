package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Per-tick flight math of thrown things, bolts and hooks. */
public final class FlightMath {
    private static final double EPSILON = 1.0E-9D;

    private FlightMath() {
    }

    /** Velocity after one tick of drag and gravity. */
    public static Vec3 integrate(Vec3 velocity, double gravity, double drag) {
        return velocity.multiply(1.0D - clamp(drag, 0.0D, 1.0D)).add(0.0D, -gravity, 0.0D);
    }

    /** Spin angle after one tick, kept in [0, 360). */
    public static float spin(float angle, double degreesPerTick) {
        double next = (angle + degreesPerTick) % 360.0D;
        return (float) (next < 0.0D ? next + 360.0D : next);
    }

    /**
     * Turns the velocity toward {@code home} by at most {@code maxDegrees} and sets its speed to {@code speed}, never
     * past home. From rest it points straight at home.
     */
    public static Vec3 steerHome(Vec3 position, Vec3 home, Vec3 velocity, double speed, double maxDegrees) {
        Vec3 toHome = home.subtract(position);
        double distance = toHome.length();
        if (distance < EPSILON) {
            return Vec3.ZERO;
        }
        double step = Math.min(speed, distance);
        if (velocity.lengthSquared() < EPSILON) {
            return toHome.multiply(step / distance);
        }
        return turnToward(velocity, toHome, maxDegrees).normalize().multiply(step);
    }

    /** The most a homing bolt turns in a tick: tightens as the gap closes, so the curve always meets the target. */
    public static final double MAX_HOMING_DEGREES = 60.0D;

    /**
     * Turns a homing velocity toward {@code toTarget}: at least {@code degreesPerTick}, more when the target is close
     * enough that the bolt would circle it, so the turn radius stays under half the gap.
     */
    public static Vec3 home(Vec3 velocity, Vec3 toTarget, double degreesPerTick) {
        if (degreesPerTick <= 0.0D) {
            return velocity;
        }
        double distance = toTarget.length();
        double closing = distance < EPSILON ? MAX_HOMING_DEGREES : Math.toDegrees(2.0D * velocity.length() / distance);
        return turnToward(velocity, toTarget, Math.min(MAX_HOMING_DEGREES, Math.max(degreesPerTick, closing)));
    }

    /** Turns {@code velocity} toward {@code toTarget} by at most {@code maxDegrees}, keeping its speed. */
    public static Vec3 turnToward(Vec3 velocity, Vec3 toTarget, double maxDegrees) {
        double speed = velocity.length();
        if (speed < EPSILON || toTarget.lengthSquared() < EPSILON) {
            return velocity;
        }
        Vec3 from = velocity.multiply(1.0D / speed);
        Vec3 to = toTarget.normalize();
        double cos = clamp(from.dot(to), -1.0D, 1.0D);
        double angle = Math.acos(cos);
        double limit = Math.toRadians(Math.max(0.0D, maxDegrees));
        if (angle <= limit) {
            return to.multiply(speed);
        }
        Vec3 axis = from.cross(to);
        if (axis.lengthSquared() < EPSILON) {
            Vec3 helper = Math.abs(from.y()) < 0.9D ? Vec3.UP : new Vec3(1.0D, 0.0D, 0.0D);
            axis = from.cross(helper);
        }
        return rotate(from, axis.normalize(), limit).multiply(speed);
    }

    /** Rodrigues rotation of a unit vector about a unit axis. */
    static Vec3 rotate(Vec3 vector, Vec3 axis, double radians) {
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        return vector.multiply(cos)
                .add(axis.cross(vector).multiply(sin))
                .add(axis.multiply(axis.dot(vector) * (1.0D - cos)));
    }

    /** Mirrors the velocity off a surface with this normal and keeps {@code restitution} of it. */
    public static Vec3 reflect(Vec3 velocity, Vec3 normal, double restitution) {
        if (normal.lengthSquared() < EPSILON) {
            return velocity.multiply(-restitution);
        }
        Vec3 unit = normal.normalize();
        return velocity.subtract(unit.multiply(2.0D * velocity.dot(unit))).multiply(restitution);
    }

    /** Velocity that keeps a hook's swing on a rope of {@code length} from {@code anchor}: a pendulum. */
    public static Vec3 rope(Vec3 position, Vec3 velocity, Vec3 anchor, double length) {
        Vec3 next = position.add(velocity);
        Vec3 fromAnchor = next.subtract(anchor);
        double distance = fromAnchor.length();
        if (distance <= length || distance < EPSILON) {
            return velocity;
        }
        Vec3 constrained = anchor.add(fromAnchor.multiply(length / distance));
        return constrained.subtract(position);
    }

    /** Points of a rope from {@code from} to {@code to} that sags with its slack, ends included. */
    public static List<Vec3> sag(Vec3 from, Vec3 to, double length, int segments) {
        int count = Math.max(1, segments);
        double slack = Math.max(0.0D, length - from.distance(to));
        List<Vec3> points = new ArrayList<>(count + 1);
        for (int i = 0; i <= count; i++) {
            double t = (double) i / count;
            Vec3 straight = from.add(to.subtract(from).multiply(t));
            points.add(straight.add(0.0D, -2.0D * slack * t * (1.0D - t), 0.0D));
        }
        return points;
    }

    /** Spin angle between two ticks, taking the short way across 360. */
    public static float lerpAngle(float previous, float current, float partial) {
        float delta = current - previous;
        while (delta < -180.0F) {
            delta += 360.0F;
        }
        while (delta >= 180.0F) {
            delta -= 360.0F;
        }
        return previous + delta * partial;
    }

    static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
