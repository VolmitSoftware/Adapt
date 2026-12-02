package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The shapes every Rift cue is drawn from, so the skill keeps one look: tears, shards, threads and pulls. */
final class RiftArt {
    static final String TEAR = "adapt:tear_edge";
    static final String SHARD = "adapt:rift_shard";
    static final String MOTE = "adapt:void_mote";
    static final String THREAD = "adapt:thread";
    static final String RIBBON = "adapt:shade_ribbon";
    static final String STREAK = "adapt:speedline";
    static final String IMPACT = "adapt:impact_ring";
    static final Rgb VOID = new Rgb(120, 60, 200);
    static final Rgb AMBER = Rgb.of(0xE0A030);
    static final Rgb CHORUS = Rgb.of(0xB070C8);

    private RiftArt() {
    }

    /** The cue's path from its anchor (arguments {@code dx}, {@code dy}, {@code dz}), or null when none was sent. */
    static Vec3 path(CueKit k) {
        Vec3 path = new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        return path.lengthSquared() < 1.0E-6D ? null : path;
    }

    /** Where the cue's path ends, or the anchor when it has none. */
    static Vec3 pathEnd(CueKit k) {
        Vec3 path = path(k);
        return path == null ? k.anchor() : k.anchor().add(path);
    }

    /** {@code vector} as a unit, or {@code fallback} when it is too short to point anywhere. */
    static Vec3 unit(Vec3 vector, Vec3 fallback) {
        return vector == null || vector.lengthSquared() < 1.0E-6D ? fallback : vector.normalize();
    }

    /**
     * A tear: an upright slit of {@code height} at {@code center} seen from {@code facing}, opened to {@code open} (0
     * shut, 1 full width {@code width}). Its two edges bow apart like a lens and peel outward at {@code peel} blocks per
     * tick, so an opening tear visibly spreads and a closing one (open falling) pinches back to a seam.
     */
    static void tear(CueKit k, Vec3 center, Vec3 facing, double height, double width, double open, int points,
                     double peel) {
        CueKit.Brush edge = k.brush(TEAR);
        Vec3 across = CueKit.side(unit(CueKit.flat(facing), new Vec3(0.0D, 0.0D, 1.0D)));
        int total = k.count(points);
        int perSide = Math.max(2, total / 2);
        for (int index = 0; index < perSide; index++) {
            double t = (double) index / (perSide - 1);
            double bow = Math.sin(Math.PI * t) * width * 0.5D * Math.max(0.0D, Math.min(1.0D, open));
            Vec3 spine = center.add(0.0D, (t - 0.5D) * height, 0.0D);
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 out = across.multiply(sign);
                k.point(edge, spine.add(out.multiply(bow)), out.multiply(peel * Math.sin(Math.PI * t)));
            }
        }
    }

    /** A level tear lying flat, as a hole opening in the ground or overhead: a lens of edges in the plane. */
    static void floorTear(CueKit k, Vec3 center, Vec3 along, double length, double width, double open, int points,
                          double peel) {
        CueKit.Brush edge = k.brush(TEAR);
        Vec3 forward = unit(CueKit.flat(along), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 across = CueKit.side(forward);
        int perSide = Math.max(2, k.count(points) / 2);
        for (int index = 0; index < perSide; index++) {
            double t = (double) index / (perSide - 1);
            double bow = Math.sin(Math.PI * t) * width * 0.5D * Math.max(0.0D, Math.min(1.0D, open));
            Vec3 spine = center.add(forward.multiply((t - 0.5D) * length));
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 out = across.multiply(sign);
                k.point(edge, spine.add(out.multiply(bow)), out.multiply(peel * Math.sin(Math.PI * t)));
            }
        }
    }

    /** Shards flung from {@code at} along {@code direction} within {@code spread} degrees. */
    static void fling(CueKit k, Vec3 at, Vec3 direction, double spread, int count, double minSpeed, double maxSpeed) {
        k.cone(k.brush(SHARD), at, unit(direction, Vec3.UP), spread, count, minSpeed, maxSpeed);
    }

    /**
     * A streak of {@code particle} from {@code from} to {@code to}, every point already moving toward the far end at
     * {@code speed}, so the line reads as travel rather than a dotted rule.
     */
    static void streak(CueKit k, String particle, Vec3 from, Vec3 to, int points, double speed) {
        Vec3 span = to.subtract(from);
        Vec3 drift = span.lengthSquared() < 1.0E-6D ? Vec3.ZERO : span.normalize().multiply(speed);
        k.line(k.brush(particle), from, to, points, drift);
    }

    /** A thread pulled taut from {@code from} to {@code to} that sags by {@code sag} blocks at its middle. */
    static void thread(CueKit k, Vec3 from, Vec3 to, int points, double sag) {
        CueKit.Brush brush = k.brush(THREAD);
        int total = k.count(points);
        Vec3 span = to.subtract(from);
        for (int index = 0; index < total; index++) {
            double t = total == 1 ? 0.5D : (double) index / (total - 1);
            double dip = -4.0D * sag * t * (1.0D - t);
            k.point(brush, from.add(span.multiply(t)).add(0.0D, dip, 0.0D), Vec3.ZERO);
        }
    }



    /** A shock wave: a ground ring at {@code radius} racing outward at {@code outward} with shards lifting off it. */
    static void wave(CueKit k, Vec3 center, double radius, int points, double outward) {
        k.ring(k.brush(SHARD), center, radius, points, outward, 0.04D);
    }
}
