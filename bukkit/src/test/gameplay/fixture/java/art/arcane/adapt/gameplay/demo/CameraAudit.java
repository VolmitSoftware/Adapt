package art.arcane.adapt.gameplay.demo;

import java.util.ArrayList;
import java.util.List;

/**
 * The geometry and limits of {@code demo site-audit}, without a world: view directions in Minecraft's yaw and pitch
 * convention, the frame of a 70 degree camera, the band eye siteview photographs from, and the verdicts. Tested by
 * {@code CameraAuditTest}.
 */
public final class CameraAudit {
    /** Vertical field of view of the recording client (the vanilla default). */
    public static final double FOV_Y = 70.0;
    public static final double ASPECT = 16.0 / 9.0;
    public static final double EYE = 1.62;
    /** siteview's band eye: this far from the actor start toward the band centre. */
    public static final double BAND_DISTANCE = 6.0;
    /** A first-person start may not face a solid surface nearer than this unless the site lists the set in {@code walls}. */
    public static final double WALL_DISTANCE = 2.5;
    /** Rays that hit a block within this distance of a camera count as an obstruction. */
    public static final double NEAR_DISTANCE = 3.0;
    /** Largest share of a camera frame that may be obstruction within NEAR_DISTANCE. */
    public static final double NEAR_LIMIT = 0.15;
    /**
     * Largest share of sky in the upper half of a camera band's frame. Calibrated on forest, the site both reviewers
     * passed: all eight of its band shots measure 0.50 on the first-pass template, so the limit is that plus 0.04. Open
     * meadow bands measure 0.61 to 0.72; the sky shots the reviewers flagged measure 0.80 and more.
     */
    public static final double SKY_LIMIT = 0.54;
    /** No opaque block may sit within this distance of a camera eye along any axis (the view would clip into it). */
    public static final double EYE_CLEARANCE = 0.15;
    /** How far a sky ray looks before it counts as sky. */
    public static final double SKY_REACH = 256.0;
    /** Lowest mean block light on the pad around a viewpoint start at night (lantern light reaching about 9 blocks). */
    public static final double NIGHT_LIGHT_FLOOR = 6.0;
    /** The subject point sits this far ahead of the actor eye, or before the first block on the way. */
    public static final double SUBJECT_REACH = 2.5;
    public static final int SKY_COLUMNS = 32;
    public static final int SKY_ROWS = 9;
    public static final int NEAR_COLUMNS = 24;
    public static final int NEAR_ROWS = 14;

    private CameraAudit() {
    }

    public record Vec(double x, double y, double z) {
        public Vec plus(Vec other) {
            return new Vec(x + other.x, y + other.y, z + other.z);
        }

        public Vec times(double scale) {
            return new Vec(x * scale, y * scale, z * scale);
        }

        public double length() {
            return Math.sqrt(x * x + y * y + z * z);
        }

        public Vec unit() {
            double length = length();
            return length == 0 ? this : times(1.0 / length);
        }
    }

    /** Look direction: yaw 0 faces +z, 90 faces -x, 180 faces -z; positive pitch looks down. */
    public static Vec direction(double yaw, double pitch) {
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        return new Vec(-Math.sin(yawRad) * Math.cos(pitchRad), -Math.sin(pitchRad), Math.cos(yawRad) * Math.cos(pitchRad));
    }

    /** Yaw and pitch that look from eye at target, Minecraft convention. */
    public static double[] facing(Vec eye, Vec target) {
        double dx = target.x() - eye.x();
        double dy = target.y() - eye.y();
        double dz = target.z() - eye.z();
        return new double[] {Math.toDegrees(Math.atan2(-dx, dz)), -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))};
    }

    /**
     * Ray directions through the centres of a columns x rows grid over the frame of a camera at yaw and pitch; with
     * {@code upperHalf} the grid covers only the top half of the frame.
     */
    public static List<Vec> frame(double yaw, double pitch, int columns, int rows, boolean upperHalf) {
        Vec forward = direction(yaw, pitch);
        Vec right = direction(yaw + 90.0, 0.0);
        Vec up = cross(right, forward).unit();
        double tanY = Math.tan(Math.toRadians(FOV_Y / 2.0));
        double tanX = tanY * ASPECT;
        List<Vec> rays = new ArrayList<>();
        for (int row = 0; row < rows; row++) {
            double v = upperHalf ? 1.0 - (row + 0.5) / rows : 1.0 - 2.0 * (row + 0.5) / rows;
            for (int column = 0; column < columns; column++) {
                double u = -1.0 + 2.0 * (column + 0.5) / columns;
                rays.add(forward.plus(right.times(u * tanX)).plus(up.times(v * tanY)).unit());
            }
        }
        return rays;
    }

    static Vec cross(Vec a, Vec b) {
        return new Vec(a.y() * b.z() - a.z() * b.y(), a.z() * b.x() - a.x() * b.z(), a.x() * b.y() - a.y() * b.x());
    }

    /** siteview's band eye: BAND_DISTANCE from the start toward the band centre, at the actor's eye height. */
    public static Vec bandEye(Vec start, DemoSite.Rect band) {
        double cx = (band.x1() + band.x2() + 1) / 2.0;
        double cz = (band.z1() + band.z2() + 1) / 2.0;
        double dx = cx - start.x();
        double dz = cz - start.z();
        double length = Math.hypot(dx, dz);
        if (length == 0) {
            length = 1.0;
        }
        return new Vec(start.x() + dx / length * BAND_DISTANCE, start.y() + EYE, start.z() + dz / length * BAND_DISTANCE);
    }

    public static double share(int hits, int total) {
        return total == 0 ? 0.0 : hits / (double) total;
    }

    /** A first-person start fails when a block is hit within WALL_DISTANCE straight ahead and the set has no wall subject. */
    public static boolean wallFails(double hitDistance, boolean wallSubject) {
        return !wallSubject && hitDistance >= 0 && hitDistance < WALL_DISTANCE;
    }

    public static boolean skyFails(double share) {
        return share > SKY_LIMIT;
    }

    public static boolean nearFails(double share) {
        return share > NEAR_LIMIT;
    }

    public static boolean lightFails(double meanBlockLight) {
        return meanBlockLight < NIGHT_LIGHT_FLOOR;
    }
}
