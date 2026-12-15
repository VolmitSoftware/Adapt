package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Surfaces the Rift and Chronos cues share: lens cards, flat cards, tubes, travelling streaks, slashes, tinted rings,
 * popping shells and standing afterimages. Each plays as a flourish, so a cue that calls it every tick holds it and a
 * one-tick cue leaves it to fade.
 */
final class MeshArt {
    static final Id BAND = Shells.texture("tint_band");
    static final Id RIPPLE = Shells.texture("ripple");
    private static final int LENS_POINTS = 9;

    private MeshArt() {
    }

    /** A tapered strip in local coordinates, with its thickest point near the start. */
    static void taper(CueKit k, int slot, int tint, double width, double amount, Vec3... knots) {
        if (amount <= 0) {
            return;
        }
        double[] widths = new double[knots.length];
        for (int i = 0; i < knots.length; i++) {
            double t = (double) i / (knots.length - 1);
            widths[i] = 0.001 + width * Math.min(1, t * 8) * (1 - t * t);
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), knots, widths).tint(tint).alpha(amount));
    }

    /** Draw an open stroke, feeding the leading edge through the path and thinning both tips. */
    static WorldMeshes.Mesh stroke(BrushPath path, Id texture, Vec3 center, Vec3 normal, double radius,
                                   double width, double phase) {
        Vec3 up = normal.lengthSquared() < 1.0E-8 ? Vec3.UP : normal.normalize();
        Vec3 side = CueKit.side(up);
        Vec3 across = side.cross(up);
        Vec3[] points = new Vec3[13];
        double[] widths = new double[points.length];
        double progress = Math.max(0, Math.min(1, phase));
        double head = 0.38 + 0.62 * Shells.ease(progress * 1.55);
        double tail = 0.68 * Shells.ease((progress - 0.42) / 0.58);
        for (int i = 0; i < points.length; i++) {
            double t = i / (points.length - 1.0);
            Vec3 p = path.at(tail + (head - tail) * t);
            points[i] = side.multiply(p.x()).add(up.multiply(p.y())).add(across.multiply(p.z()))
                    .multiply(Math.max(0.08, radius));
            widths[i] = Math.max(0.001, Math.min(width, radius * 0.24) * Math.sin(t * Math.PI) * (0.3 + t));
        }
        return WorldMeshes.ribbon(texture, center, points, widths);
    }

    /** How strong a flourish of {@code ticks} is at {@code age}: full on arrival, eased away over its life. */
    static double fade(int age, int ticks) {
        return Shells.ease((ticks - age) / (double) Math.max(1, ticks));
    }

    /**
     * A lens-shaped card of {@code length} along {@code axis}, {@code width} across at its middle times {@code open},
     * its width lying along {@code across}; it holds for {@code ticks} and fades.
     */
    static void lens(CueKit k, Id texture, Vec3 center, Vec3 axis, Vec3 across, double length, double width, double open,
                     int ticks, int tint, double alpha) {
        double opened = Math.max(0.0D, Math.min(1.0D, open));
        if (opened <= 0.02D || length <= 0.0D) {
            return;
        }
        double[] halves = new double[LENS_POINTS];
        double[] heights = new double[LENS_POINTS];
        for (int index = 0; index < LENS_POINTS; index++) {
            double t = (double) index / (LENS_POINTS - 1);
            halves[index] = Math.max(0.005D, Math.pow(Math.sin(Math.PI * t), 0.75D) * width * 0.5D * opened);
            heights[index] = (0.5D - t) * length;
        }
        k.flourish(ticks, (int age) -> WorldMeshes.card(texture, center, halves, heights).axis(axis).across(across)
                .tint(tint).alpha(alpha * fade(age, ticks)));
    }

    /** A flat card from {@code start} running {@code length} along {@code along}, {@code width} wide, lying on its side. */
    static void flat(CueKit k, Id texture, Vec3 start, Vec3 along, double length, double width, int ticks, int tint,
                     double alpha) {
        Vec3 axis = RiftArt.unit(along, new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 across = Math.abs(axis.y()) > 0.95D ? new Vec3(1.0D, 0.0D, 0.0D) : CueKit.side(axis);
        double half = width * 0.5D;
        k.flourish(ticks, (int age) -> WorldMeshes.card(texture, start, new double[]{half, half}, new double[]{length, 0.0D})
                .axis(axis).across(across).tint(tint).alpha(alpha * fade(age, ticks)));
    }

    /** A thin tube from {@code from} to {@code to} that holds for {@code ticks} and fades. */
    static void tube(CueKit k, Id texture, Vec3 from, Vec3 to, double radius, int ticks, int tint, double alpha) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 0.05D) {
            return;
        }
        k.flourish(ticks, (int age) -> WorldMeshes.band(texture, from, radius, 0.0D, length).axis(span).segments(6)
                .repeat(1.0D).tint(tint).alpha(alpha * fade(age, ticks)));
    }

    /** A bright dart that runs from {@code from} to {@code to} over {@code ticks}, its tail thinning to nothing. */
    static void streak(CueKit k, Id texture, Vec3 from, Vec3 to, double radius, int ticks, int tint) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 0.05D) {
            return;
        }
        k.flourish(ticks, (int age) -> {
            double run = (age + 1.0D) / ticks * 1.5D;
            double head = length * Math.min(1.0D, run);
            double tail = length * Math.max(0.0D, Math.min(1.0D, run - 0.6D));
            double middle = tail + (head - tail) * 0.75D;
            return WorldMeshes.lathe(texture, from, new double[]{radius * 0.4D, radius, radius * 0.25D},
                            new double[]{head, middle, tail}).axis(span).segments(6).fades(1.0D, 0.85D, 0.0D)
                    .tint(tint).alpha(Math.min(1.0D, fade(age, ticks) * 1.6D));
        });
    }

    /**
     * A level slash: an arc of {@code degrees} round {@code center} centred on {@code facing}, {@code width} deep at
     * {@code radius}, that sweeps open over its first ticks and fades.
     */
    static void slash(CueKit k, Id texture, Vec3 center, Vec3 facing, double radius, double degrees, double width,
                      int ticks, int tint) {
        Vec3 flat = RiftArt.unit(CueKit.flat(facing), new Vec3(0.0D, 0.0D, 1.0D));
        double middle = Math.atan2(-flat.z(), flat.x());
        double share = degrees / 360.0D;
        k.flourish(ticks, (int age) -> {
            double swept = Math.min(1.0D, (age + 1.0D) / 3.0D);
            double reach = radius + 0.04D * age;
            return WorldMeshes.disc(texture, center, Math.max(0.02D, reach - width), reach)
                    .turn(middle - Math.PI * share).sweep(0.0D, Math.PI * 2.0D * share * swept).segments(16)
                    .repeat(Math.max(1.0D, Math.round(degrees / 45.0D)) * share * swept)
                    .tint(tint).alpha(fade(age, ticks));
        });
    }

    /** A level ring tinted {@code tint}, {@code width} deep, that runs {@code outward} blocks a tick and fades. */
    static void ring(CueKit k, Id texture, Vec3 center, double radius, double outward, double width, int ticks, int tint) {
        k.flourish(ticks, (int age) -> {
            double reach = Math.max(0.1D, radius + outward * age);
            double strength = Math.min(Shells.ease((age + 1.0D) / 2.0D), fade(age, ticks));
            return stroke(BrushPath.CUT, texture, center, Vec3.UP, reach, width, (age + 1.0) / ticks)
                    .tint(tint).alpha(strength);
        });
    }

    /** A wisp that unfurls from {@code from} to {@code to} round {@code center} over {@code ticks} and thins away. */
    static void pop(CueKit k, Id texture, Vec3 center, double from, double to, int ticks, int tint) {
        k.flourish(ticks, (int age) -> {
            double grown = Shells.ease((age + 1.0D) / ticks);
            return stroke(BrushPath.WISP, texture, center, Vec3.UP, from + (to - from) * grown, 0.16, grown)
                    .tint(tint).alpha(0.8 * fade(age, ticks));
        });
    }

    /** A standing figure {@code height} tall from {@code feet}, drifting {@code drift} a tick and fading. */
    static void figure(CueKit k, Id texture, Vec3 feet, double height, Vec3 drift, int ticks, int tint, double alpha) {
        Vec3 middle = feet.add(0.0D, height * 0.5D, 0.0D);
        k.flourish(ticks, (int age) -> WorldMeshes.sprite(texture, middle.add(drift.multiply(age)), height * 0.5D, height)
                .tint(tint).alpha(alpha * fade(age, ticks)));
    }
}
