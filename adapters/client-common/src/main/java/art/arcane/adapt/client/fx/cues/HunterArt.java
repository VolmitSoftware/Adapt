package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Hunter's small pieces: nicks cut on a body, blood drops that fall and spot the ground. */
final class HunterArt {
    /** Black of a wither wound's rim. */
    static final int WITHER_RIM = 0x141414;
    /** Blocks a tick per tick a falling drop gains. */
    static final double DROP_GRAVITY = 0.08D;

    private HunterArt() {
    }

    /** A level unit vector from {@code vector}, else {@code fallback}. */
    static Vec3 level(Vec3 vector, Vec3 fallback) {
        Vec3 flat = CueKit.flat(vector == null ? Vec3.ZERO : vector);
        return flat.lengthSquared() < 1.0E-6D ? fallback : flat.normalize();
    }

    /**
     * The near face of a body standing at {@code feet}: {@code mid} up, {@code halfWidth} plus a hair back toward the
     * striker along {@code direction}, which runs from the striker to the body.
     */
    static Vec3 nearFace(Vec3 feet, double mid, Vec3 direction, double halfWidth) {
        return feet.add(0.0D, mid, 0.0D).subtract(direction.multiply(halfWidth + 0.02D));
    }

    /** Upright, leaned {@code degrees} toward the side of {@code direction}: the line a diagonal cut runs along. */
    static Vec3 cut(Vec3 direction, double degrees) {
        double radians = Math.toRadians(degrees);
        return Vec3.UP.multiply(Math.cos(radians)).add(CueKit.side(direction).multiply(Math.sin(radians)));
    }

    /**
     * A lens-shaped nick standing on a body surface at {@code at}, {@code halfLength} each way along {@code cut} and
     * {@code halfWidth} across at its middle, its face toward the striker.
     */
    static WorldMeshes.Mesh nick(Vec3 at, Vec3 cut, Vec3 direction, double halfLength, double halfWidth, int tint, double alpha) {
        return WorldMeshes.card(ElementLooks.SLASH_TEXTURE, at, new double[]{0.004D, halfWidth, 0.004D},
                new double[]{halfLength, 0.0D, -halfLength}).axis(cut).across(cut.cross(direction)).tint(tint).alpha(alpha);
    }

    /** A drop of liquid from {@code top} to its heavy bead at {@code tip}, or null when it has no length or no strength. */
    static WorldMeshes.Mesh drop(Vec3 top, Vec3 tip, double width, int tint, double alpha) {
        Vec3 delta = tip.subtract(top);
        if (alpha <= 0.0D || delta.lengthSquared() < 1.0E-7D) {
            return null;
        }
        Vec3[] points = {Vec3.ZERO, delta.multiply(0.5D), delta.multiply(0.81D), delta};
        double[] widths = {0.001D, width * 0.33D, width, 0.001D};
        return WorldMeshes.ribbon(MeshArt.BAND, top, points, widths).tint(tint).alpha(alpha);
    }

    /** A round stain lying on the ground at {@code at}. */
    static WorldMeshes.Mesh spot(Vec3 at, double radius, int tint, double alpha) {
        return WorldMeshes.disc(GearMeshes.SPLAT, at, 0.0D, Math.max(0.005D, radius)).segments(20).turn(GearMeshes.lay(at))
                .tint(tint).alpha(alpha);
    }

    /** Where a drop let go at {@code from} has fallen {@code ticks} later, stopped at {@code floor} when there is one. */
    static Vec3 fallen(Vec3 from, double ticks, double floor) {
        double y = from.y() - 0.5D * DROP_GRAVITY * ticks * ticks;
        return new Vec3(from.x(), Double.isNaN(floor) ? y : Math.max(floor, y), from.z());
    }

    /** Whole ticks a drop let go at {@code height} above the floor takes to reach it. */
    static int fallTicks(double height) {
        return (int) Math.ceil(Math.sqrt(2.0D * Math.max(0.0D, height) / DROP_GRAVITY));
    }

    /** 1 up to {@code from}, then easing to 0 at {@code to}. */
    static double fadeAfter(int age, int from, int to) {
        if (age <= from) {
            return 1.0D;
        }
        return Shells.ease((to - age) / (double) Math.max(1, to - from));
    }
}
