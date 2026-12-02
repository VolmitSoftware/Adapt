package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;

/**
 * Surface looks for movement and fist cues: a wind burst, an afterimage, ground cracks, a hit flash, a swept arc, a
 * thrust lance and a chi band. Each draws one window of a cue's life, from {@code start} for {@code life} ticks, fading
 * in fast and out slow.
 */
final class MotionArt {
    static final int WHITE = 0xFFFFFF;
    static final int STONE = 0x9A968E;
    private static final Id GUST = Shells.texture("gust");
    private static final Id AFTERIMAGE = Shells.texture("afterimage");
    private static final Id CRACK = Shells.texture("crack");
    private static final Id IMPACT = Shells.texture("impact");
    private static final Id SWEEP = Shells.texture("sweep");
    private static final Id STREAK = Shells.texture("streak");
    private static final Id CHI = Shells.texture("chi");
    private static final Id EDGE = Shells.texture("edge_ring");
    private static final double TAU = Math.PI * 2.0D;

    private MotionArt() {
    }

    /** 0 to 1 to 0 over the window: up in two ticks, down over the last {@code out} share of it; 0 outside. */
    static double strength(CueKit k, int start, int life, double out) {
        int age = k.age() - start;
        if (age < 0 || age >= life) {
            return 0.0D;
        }
        double tail = Math.max(1.0D, life * out);
        return Math.min(Shells.ease((age + 1.0D) / 2.0D), Shells.ease((life - age) / tail));
    }

    /** How far through the window the cue is, 0 to 1. */
    static double through(CueKit k, int start, int life) {
        return Math.max(0.0D, Math.min(1.0D, (k.age() - start + 1.0D) / Math.max(1, life)));
    }

    /** A fixed angle per place, so a cue's cracks and flashes never turn from tick to tick. */
    static double seed(Vec3 at) {
        long bits = Double.doubleToLongBits(Math.floor(at.x() * 8.0D)) * 31L + Double.doubleToLongBits(Math.floor(at.z() * 8.0D));
        bits ^= bits >>> 29;
        bits *= 0x5DEECE66DL;
        return ((bits >>> 11) % 3600L) / 3600.0D * TAU;
    }

    static int rgb(Rgb color, int fallback) {
        return color == null ? fallback : color.packed();
    }

    /** A ring of curled wind strokes on the plane of {@code normal}, blowing out from {@code from} to {@code to}. */
    static void gust(CueKit k, int slot, Vec3 center, Vec3 normal, double from, double to, int start, int life, int tint) {
        double strength = strength(k, start, life, 0.6D);
        if (strength <= 0.0D) {
            return;
        }
        double t = through(k, start, life);
        double reach = 1.0D - (1.0D - t) * (1.0D - t);
        double outer = Math.max(0.15D, from + (to - from) * reach);
        double width = Math.max(0.2D, Math.min(0.9D, outer * 0.5D));
        int tiles = Math.max(2, (int) Math.round(TAU * outer / 1.6D));
        k.mesh(slot, WorldMeshes.disc(GUST, center, Math.max(0.02D, outer - width), outer).axis(normal)
                .segments(Math.max(16, Math.min(64, tiles * 8))).repeat(tiles).turn(seed(center) + t * 0.5D).tint(tint)
                .alpha(strength * 0.95D));
    }

    /** {@link #gust} lying on the ground. */
    static void gust(CueKit k, int slot, Vec3 ground, double from, double to, int start, int life, int tint) {
        gust(k, slot, ground.add(0.0D, 0.08D, 0.0D), Vec3.UP, from, to, start, life, tint);
    }

    /** A glassy body standing at {@code feet} that drifts by {@code drift} a tick and fades. */
    static void afterimage(CueKit k, int slot, Vec3 feet, Vec3 drift, int start, int life, int tint) {
        double strength = strength(k, start, life, 0.8D);
        if (strength <= 0.0D) {
            return;
        }
        int age = k.age() - start;
        Vec3 at = feet.add(drift.multiply(age)).add(0.0D, 0.95D, 0.0D);
        k.mesh(slot, WorldMeshes.sprite(AFTERIMAGE, at, 0.95D, 1.9D).upright().tint(tint).alpha(strength * 0.7D));
    }

    /** Fissures split out across the ground to {@code radius}, held, then faded. */
    static void crack(CueKit k, int slot, Vec3 ground, double radius, int start, int life, int tint) {
        crack(k, slot, ground.add(0.0D, 0.04D, 0.0D), Vec3.UP, radius, start, life, tint);
    }

    /** {@link #crack} on the face whose outward side is {@code normal}, already lifted off it. */
    static void crack(CueKit k, int slot, Vec3 center, Vec3 normal, double radius, int start, int life, int tint) {
        double strength = strength(k, start, life, 0.45D);
        if (strength <= 0.0D) {
            return;
        }
        double r = Math.max(0.2D, radius) * (0.4D + 0.6D * Shells.ease(through(k, start, 3)));
        int repeat = Math.max(1, (int) Math.round(radius / 1.3D));
        k.mesh(slot, WorldMeshes.disc(CRACK, center, 0.0D, r).axis(normal).segments(Math.max(24, repeat * 24))
                .repeat(repeat).turn(seed(center)).tint(tint).alpha(strength * 0.9D));
    }

    /** A struck-hit flash at {@code at} that pops to {@code size} and fades. */
    static void impact(CueKit k, int slot, Vec3 at, double size, int start, int life, int tint) {
        double strength = strength(k, start, life, 0.7D);
        if (strength <= 0.0D) {
            return;
        }
        double s = size * (0.55D + 0.45D * Shells.ease(through(k, start, 2)));
        k.mesh(slot, WorldMeshes.sprite(IMPACT, at, s, s).turn(seed(at) * 0.25D).tint(tint).alpha(strength));
    }

    /**
     * A crescent swung round {@code center} on the plane of {@code normal}, centred on {@code facing} and {@code span}
     * degrees wide; its leading edge runs across in the first third of the window.
     */
    static void sweep(CueKit k, int slot, Vec3 center, Vec3 normal, Vec3 facing, double radius, double span, double width,
                      int start, int life, int tint) {
        double strength = strength(k, start, life, 0.6D);
        if (strength <= 0.0D) {
            return;
        }
        double total = Math.toRadians(Math.max(10.0D, Math.min(360.0D, span)));
        double shown = total * (0.25D + 0.75D * Shells.ease(through(k, start, Math.max(2, life / 3))));
        double outer = Math.max(0.2D, radius);
        double begin = angle(normal, facing) - total * 0.5D;
        k.mesh(slot, WorldMeshes.disc(SWEEP, center, Math.max(0.02D, outer - Math.max(0.15D, width)), outer).axis(normal)
                .segments(Math.max(8, (int) Math.round(48 * total / TAU))).turn(begin).sweep(0.0D, shown).tint(tint).alpha(strength));
    }

    /** {@link #sweep} lying level. */
    static void sweep(CueKit k, int slot, Vec3 center, Vec3 facing, double radius, double span, int start, int life, int tint) {
        sweep(k, slot, center, Vec3.UP, CueKit.flat(facing), radius, span, Math.max(0.3D, radius * 0.4D), start, life, tint);
    }

    /** A tapering lance of light that shoots from {@code from} to {@code to} and thins away. */
    static void thrust(CueKit k, int slot, Vec3 from, Vec3 to, double width, int start, int life, int tint) {
        double strength = strength(k, start, life, 0.6D);
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (strength <= 0.0D || length < 0.05D) {
            return;
        }
        double reach = length * Shells.ease(through(k, start, 2));
        double w = Math.max(0.02D, width) * (0.4D + 0.6D * strength);
        k.mesh(slot, WorldMeshes.lathe(STREAK, from, new double[]{0.0D, w, w * 0.45D}, new double[]{reach, reach * 0.8D, 0.0D})
                .axis(span).segments(8).rows(0.0D, Math.max(1.0D, reach / 1.5D)).scroll(k.age() * 0.1D, 0.0D)
                .fades(1.0D, 1.0D, 0.15D).tint(tint).alpha(strength));
    }

    /** A breathing band of chi lying round {@code center}, slowly turning. */
    static void chi(CueKit k, int slot, Vec3 center, double radius, double strength, int tint) {
        if (strength <= 0.0D) {
            return;
        }
        double outer = Math.max(0.3D, radius);
        int tiles = Math.max(2, (int) Math.round(TAU * outer / 2.0D));
        k.mesh(slot, WorldMeshes.disc(CHI, center.add(0.0D, 0.04D, 0.0D), Math.max(0.05D, outer - 0.35D), outer).segments(Math.max(24, tiles * 12))
                .repeat(tiles).turn(k.age() * 0.05D).tint(tint).alpha(strength));
    }

    /** A thin bright ring lying round {@code center}, slowly turning. */
    static void halo(CueKit k, int slot, Vec3 center, double radius, double strength, int tint) {
        halo(k, slot, center, Vec3.UP, radius, strength, tint);
    }

    /** {@link #halo} on the plane of {@code normal}. */
    static void halo(CueKit k, int slot, Vec3 center, Vec3 normal, double radius, double strength, int tint) {
        if (strength <= 0.0D) {
            return;
        }
        k.mesh(slot, Shells.ring(EDGE, center, Math.max(0.3D, radius)).axis(normal).turn(k.age() * 0.03D).tint(tint).alpha(strength));
    }

    /**
     * A jagged bolt of {@code joints} straight lengths from {@code from} to {@code to}, each joint pushed aside by up to
     * {@code sway}; the same {@code seed} always draws the same bolt. Uses slots {@code slot} on.
     */
    static void bolt(CueKit k, int slot, Vec3 from, Vec3 to, int joints, double sway, double width, long seed, int start,
                     int life, int tint) {
        double strength = strength(k, start, life, 0.6D);
        if (strength <= 0.0D) {
            return;
        }
        Random random = new Random(seed);
        Vec3 last = from;
        int count = Math.max(1, joints);
        for (int joint = 1; joint <= count; joint++) {
            double share = (double) joint / count;
            double push = joint == count ? 0.0D : sway * (1.0D - share * 0.5D);
            Vec3 next = from.add(to.subtract(from).multiply(share)).add(random.nextGaussian() * push, random.nextGaussian() * push * 0.3D,
                    random.nextGaussian() * push);
            Vec3 span = next.subtract(last);
            double length = span.length();
            if (length > 0.02D) {
                double w = width * (0.5D + 0.5D * strength);
                k.mesh(slot + joint - 1, WorldMeshes.lathe(STREAK, last, new double[]{w, w}, new double[]{length, 0.0D}).axis(span)
                        .segments(6).rows(0.0D, Math.max(1.0D, length / 1.5D)).tint(tint).alpha(strength));
            }
            last = next;
        }
    }

    /** The lathe angle round {@code normal} that points along {@code facing}. */
    private static double angle(Vec3 normal, Vec3 facing) {
        double nl = normal.length();
        Vec3 up = nl < 1.0E-9D ? Vec3.UP : normal.multiply(1.0D / nl);
        Vec3 side = Math.abs(up.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(up.z(), 0.0D, -up.x()).normalize();
        Vec3 front = new Vec3(up.y() * side.z() - up.z() * side.y(), up.z() * side.x() - up.x() * side.z(),
                up.x() * side.y() - up.y() * side.x());
        return Math.atan2(facing.dot(front), facing.dot(side));
    }
}
