package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** The shapes every Chronos cue is drawn from, so the skill keeps one look: clock faces, sand and afterimages. */
final class ChronosArt {
    static final String RING = "adapt:chrono_ring";
    static final String TICK = "adapt:clock_tick";
    static final String SAND = "adapt:sand_grain";
    static final String GHOST = "adapt:afterimage";
    static final String RUNE = "adapt:rune_line";
    static final String STREAK = "adapt:speedline";
    /** How fast loose sand falls, in blocks per tick. */
    private static final double SAND_FALL = 0.07D;

    private ChronosArt() {
    }

    /**
     * A brush for one of Chronos's sprites; skill-tinted ones take the skill colour from the palette. The chrono ring
     * sprite is a large ground decal, so rings and shells built point by point draw with the small clock tick instead.
     */
    static CueKit.Brush sprite(CueKit k, String particle) {
        return k.brush(RING.equals(particle) ? TICK : particle);
    }

    /**
     * {@code hands} clock hands around {@code center} on a level face, swept to {@code degrees}; each tip is a tick
     * particle that slides along its sweep at {@code speed} blocks per tick.
     */
    static void hands(CueKit k, Vec3 center, double radius, int hands, double degrees, double speed) {
        CueKit.Brush tick = sprite(k, TICK);
        for (int hand = 0; hand < hands; hand++) {
            double angle = Math.toRadians(degrees + 360.0D * hand / Math.max(1, hands));
            Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 along = new Vec3(-spoke.z(), 0.0D, spoke.x());
            k.point(tick, center.add(spoke.multiply(radius)), along.multiply(speed));
        }
    }

    /** {@code count} sand grains loosened around {@code from}, falling as if under their own weight. */
    static void sandFall(CueKit k, Vec3 from, int count, double spread) {
        CueKit.Brush sand = k.brush(SAND);
        int total = k.count(count);
        for (int grain = 0; grain < total; grain++) {
            k.point(sand, from.add(k.gauss(spread), k.gauss(spread * 0.5D), k.gauss(spread)),
                    new Vec3(k.gauss(0.01D), -SAND_FALL * (0.6D + k.random().nextDouble() * 0.6D), k.gauss(0.01D)));
        }
    }

    /**
     * Afterimages spaced along {@code from} to {@code to}, each drifting back toward {@code from} at {@code drift} blocks
     * per tick, so the trail reads as time running backward along the path.
     */
    static void rewindTrail(CueKit k, Vec3 from, Vec3 to, int points, double drift) {
        Vec3 span = to.subtract(from);
        Vec3 back = span.lengthSquared() < 1.0E-6D ? Vec3.ZERO : span.normalize().multiply(-drift);
        k.line(sprite(k, GHOST), from, to, points, back);
    }

    /** A level ring of chrono rings at {@code radius}, each particle moving out at {@code outward}. */
    static void pulse(CueKit k, Vec3 center, double radius, int points, double outward) {
        k.ring(sprite(k, RING), center, radius, points, outward, 0.0D);
    }

    /** A ring closing in on {@code center}: particles start at {@code radius} and move inward at {@code inward}. */
    static void closing(CueKit k, Vec3 center, double radius, int points, double inward) {
        k.ring(sprite(k, RING), center, radius, points, -inward, 0.0D);
    }

    /** The cue's path from its anchor, as the {@code dx}, {@code dy}, {@code dz} numbers the server sends. */
    static Vec3 path(CueKit k) {
        return new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
    }

    /** An hourglass's two bulbs: rings of {@code radius} at {@code half} either side of {@code center} along {@code axis}. */
    static void hourglass(CueKit k, Vec3 center, Vec3 axis, double half, double radius, int points) {
        Vec3 up = axis.lengthSquared() < 1.0E-6D ? Vec3.UP : axis.normalize();
        CueKit.Brush ring = sprite(k, RING);
        k.disc(ring, center.add(up.multiply(half)), up, radius, points, 0.0D, 0.0D);
        k.disc(ring, center.add(up.multiply(-half)), up, radius, points, 0.0D, 0.0D);
    }

    /**
     * A level arc from {@code startDegrees} through {@code span} degrees around {@code center}; each particle slides
     * along the arc at {@code along} blocks per tick, negative to run it backward.
     */
    static void sweep(CueKit k, CueKit.Brush brush, Vec3 center, double radius, double startDegrees, double span,
                      int points, double along) {
        int total = k.count(points);
        for (int point = 0; point < total; point++) {
            double fraction = total == 1 ? 0.5D : (double) point / (total - 1);
            double angle = Math.toRadians(startDegrees + span * fraction);
            Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 tangent = new Vec3(-spoke.z(), 0.0D, spoke.x());
            k.point(brush, center.add(spoke.multiply(radius)), tangent.multiply(along));
        }
    }

    /** A standing afterimage {@code height} tall from {@code feet}, every particle drifting at {@code drift}. */
    static void ghost(CueKit k, Vec3 feet, double height, int points, Vec3 drift) {
        k.line(sprite(k, GHOST), feet, feet.add(0.0D, height, 0.0D), points, drift);
    }

    /** The level unit vector at {@code degrees}, in the same turn the clock hands use. */
    static Vec3 spoke(double degrees) {
        double angle = Math.toRadians(degrees);
        return new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
    }
}
