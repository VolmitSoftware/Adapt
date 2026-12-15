package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Building blocks the Agility and Kinetics cues share: silhouettes, ground rings, kick-offs and wakes. */
final class CueMotifs {
    static final double BODY = 1.8D;

    private CueMotifs() {
    }

    /** A standing figure of {@code brush} at {@code feet}, drifting at {@code drift}: the shape a body leaves behind. */
    static void silhouette(CueKit k, CueKit.Brush brush, Vec3 feet, int points, Vec3 drift) {
        int total = k.count(points);
        for (int i = 0; i < total; i++) {
            double t = total == 1 ? 0.5D : (double) i / (total - 1);
            double width = t > 0.7D ? 0.18D : 0.28D;
            Vec3 spot = feet.add(k.gauss(width * 0.5D), 0.1D + t * (BODY - 0.2D), k.gauss(width * 0.5D));
            k.point(brush, spot, drift);
        }
    }

    /**
     * A point {@code distance} blocks along the level heading from the cue's anchor, {@code height} above it: far enough
     * ahead of a first-person actor to sit in view without reaching the camera, and on the body's path for onlookers.
     */
    static Vec3 ahead(CueKit k, double distance, double height) {
        Vec3 heading = k.heading();
        return k.anchor().add(heading.x() * distance, height, heading.z() * distance);
    }

    /** Small fans of displaced material, with uneven spacing and a little lift at the leading edge. */
    static void scatter(CueKit k, CueKit.Brush brush, Vec3 center, double radius, int points, double speed, boolean upward) {
        int count = Math.min(6, k.count((points + 1) / 2));
        Vec3 forward = k.heading();
        Vec3 side = CueKit.side(forward);
        for (int i = 0; i < count; i++) {
            Vec3 dir = forward.multiply(0.45 + k.gauss(0.25)).add(side.multiply(k.gauss(0.7)))
                    .add(0, (upward ? 0.55 : 0.22) + k.gauss(0.36), 0);
            k.point(brush, center.add(dir.multiply(radius * 0.7)), dir.multiply(speed));
        }
    }

    /** Two broken trails curl in the wake of a movement, or fold back in as it ends. */
    static void wake(CueKit k, CueKit.Brush brush, Vec3 center, double radius, int points, double speed, double up) {
        int count = Math.min(7, k.count((points + 1) / 2));
        Vec3 forward = k.heading();
        Vec3 side = CueKit.side(forward);
        for (int i = 0; i < count; i++) {
            double t = (i + 0.5) / count;
            double curl = Math.sin(t * 3.9 + k.age() * 0.17);
            Vec3 offset = side.multiply((i % 2 == 0 ? 0.77 : -0.52) * curl)
                    .add(forward.multiply(0.45 - t * 1.26));
            k.point(brush, center.add(offset.multiply(radius)).add(0, t * 0.09, 0), offset.multiply(speed).add(0, up, 0));
        }
    }

    /** Low dust following a landing or stamp. */
    static void groundRing(CueKit k, CueKit.Brush brush, Vec3 center, double radius, int points, double speed) {
        CueMotifs.wake(k, brush, center.add(0.0D, 0.05D, 0.0D), radius, points, speed, 0.01D);
    }

    /** Dust thrown up and out from the ground around {@code center}. */
    static void kickUp(CueKit k, CueKit.Brush brush, Vec3 center, int count, double speed) {
        k.cone(brush, center.add(0.0D, 0.05D, 0.0D), Vec3.UP, 70.0D, count, speed * 0.5D, speed);
    }

    /** Block particles of the block under the anchor's feet, or of {@code fallback} when no block id was sent. */
    static CueKit.Brush ground(CueKit k, String arg, String fallback) {
        Id block = k.id(arg, null);
        return block == null ? k.brush(fallback) : k.block(block);
    }

    /** Streaks that stream back past a body moving along {@code heading}. */
    static void speedLines(CueKit k, CueKit.Brush brush, Vec3 feet, Vec3 heading, int lines, double speed) {
        Vec3 side = CueKit.side(heading);
        int total = k.count(lines);
        for (int i = 0; i < total; i++) {
            Vec3 spot = feet.add(side.multiply(k.gauss(0.45D))).add(0.0D, 0.2D + k.random().nextDouble() * 1.5D, 0.0D)
                    .add(heading.multiply(0.6D + k.random().nextDouble() * 0.6D));
            k.point(brush, spot, heading.multiply(-speed));
        }
    }

    /** A spoked star on the plane facing {@code normal}: cracks running out from a struck point. */
    static void star(CueKit k, CueKit.Brush brush, Vec3 center, Vec3 normal, int spokes, double length, int perSpoke) {
        Vec3 axis = normal.lengthSquared() < 1.0E-9D ? Vec3.UP : normal.normalize();
        Vec3 first = CueKit.side(axis);
        Vec3 second = axis.cross(first).normalize();
        double phase = k.random().nextDouble() * Math.PI;
        for (int s = 0; s < spokes; s++) {
            double angle = phase + Math.PI * 2.0D * s / spokes;
            Vec3 spoke = first.multiply(Math.cos(angle)).add(second.multiply(Math.sin(angle)));
            double reach = length * (0.6D + k.random().nextDouble() * 0.4D);
            k.line(brush, center.add(spoke.multiply(0.1D)), center.add(spoke.multiply(reach)), perSpoke, Vec3.ZERO);
        }
    }

    /** {@code value} eased out over a 0 to 1 progress: fast at first, settling at the end. */
    static double easeOut(double progress) {
        return Ease.OUT_QUAD.apply(progress);
    }
}
