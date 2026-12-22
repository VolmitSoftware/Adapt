package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Surfaces golem cues share: rune rings, ropes between two points and single marks. */
final class GolemArt {
    static final Id RUNES = Shells.texture("rune_band");
    static final Id LIGHT = Shells.texture("light_rise");
    static final Id STAR = Shells.texture("star");
    static final Id EDGE = Shells.texture("edge_ring");
    static final Id RIPPLE = Shells.texture("ripple");
    static final Id STRAND = Shells.texture("strand");
    static final Id GLYPH = Shells.texture("glyph");
    static final int ANIMUS = 0x7FE8D8;
    /** Blocks one pass of the strand texture covers along a rope. */
    private static final double STRAND_BLOCKS = 0.5D;

    private GolemArt() {
    }

    /** An upright rune ring {@code tall} blocks high round {@code center}, turning about {@code axis}. */
    static WorldMeshes.Mesh runeRing(Vec3 center, Vec3 axis, double radius, double tall, double turn, int tint, double alpha) {
        return WorldMeshes.band(RUNES, center, radius, -tall * 0.5D, tall * 0.5D).axis(axis).segments(36)
                .repeat(Math.max(2.0D, Math.round(radius * 4.0D))).turn(turn).tint(tint).alpha(alpha);
    }

    /** A flat rune ring from {@code inner} to {@code outer} lying across {@code normal}. */
    static WorldMeshes.Mesh runeDisc(Vec3 center, Vec3 normal, double inner, double outer, double turn, int tint, double alpha) {
        return WorldMeshes.disc(RUNES, center, Math.max(0.02D, inner), Math.max(inner + 0.02D, outer)).axis(normal).segments(40)
                .repeat(Math.max(2.0D, Math.round(outer * 3.0D))).turn(turn).tint(tint).alpha(alpha);
    }

    /** A flat line of light at {@code radius} lying across {@code normal}, for a wave or a pulse. */
    static WorldMeshes.Mesh edgeDisc(Vec3 center, Vec3 normal, double radius, double width, int tint, double alpha) {
        return WorldMeshes.disc(EDGE, center, Math.max(0.01D, radius - width), Math.max(0.02D, radius)).axis(normal)
                .segments(Math.max(24, Math.min(96, (int) Math.round(radius * 24.0D)))).repeat(Math.max(2.0D, Math.round(radius * 4.0D)))
                .tint(tint).alpha(alpha);
    }

    /** A camera-facing mark {@code size} blocks across. */
    static WorldMeshes.Mesh mark(Id texture, Vec3 at, double size, double turn, int tint, double alpha) {
        return WorldMeshes.sprite(texture, at, size, size).turn(turn).tint(tint).alpha(alpha);
    }

    /**
     * A rope {@code width} blocks thick from {@code from} toward {@code to}, drawn as far as {@code reach} of the way,
     * bowing up by {@code bow} at its middle or hanging when negative; its twist runs along it by {@code flow}. Uses
     * slots {@code first} to {@code first + pieces - 1}.
     */
    static void rope(Slots k, int first, int pieces, Vec3 from, Vec3 to, double bow, double reach, double width, double flow,
                     int tint, double alpha) {
        rope(k, STRAND, first, pieces, from, to, bow, reach, width, flow, tint, alpha);
    }

    /** {@link #rope} drawn in {@code texture} instead of the strand. */
    static void rope(Slots k, Id texture, int first, int pieces, Vec3 from, Vec3 to, double bow, double reach, double width,
                     double flow, int tint, double alpha) {
        double shown = Math.max(0.0D, Math.min(1.0D, reach));
        double run = 0.0D;
        Vec3 last = point(from, to, bow, 0.0D);
        for (int piece = 0; piece < pieces; piece++) {
            double t = shown * (piece + 1.0D) / pieces;
            Vec3 next = point(from, to, bow, t);
            Vec3 span = next.subtract(last);
            double length = span.length();
            if (length > 1.0E-4D) {
                double v = run / STRAND_BLOCKS - flow;
                k.mesh(first + piece, WorldMeshes.lathe(texture, last, new double[]{width, width}, new double[]{length, 0.0D})
                        .axis(span).segments(6).rows(v + length / STRAND_BLOCKS, v).tint(tint).alpha(alpha));
            }
            run += length;
            last = next;
        }
    }

    /** Where a cue's numbered surfaces go: {@code CueKit::mesh}, or keyed slots for a cue sent again each tick. */
    interface Slots {
        void mesh(int slot, WorldMeshes.Mesh mesh);
    }

    private static Vec3 point(Vec3 from, Vec3 to, double bow, double t) {
        return from.add(to.subtract(from).multiply(t)).add(0.0D, bow * Math.sin(Math.PI * t), 0.0D);
    }

    /** The level heading of a Minecraft yaw in degrees: 0 faces +z, 90 faces -x. */
    static Vec3 heading(double yaw) {
        double radians = Math.toRadians(yaw);
        return new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
    }

    /** The angle {@link WorldMeshes.Mesh#sweep} reads for a level direction: 0 along +x, turning toward -z. */
    static double sweepAngle(Vec3 direction) {
        return Math.atan2(-direction.z(), direction.x());
    }

    /** The level unit vector at a {@link WorldMeshes.Mesh#sweep} angle. */
    static Vec3 atAngle(double angle) {
        return new Vec3(Math.cos(angle), 0.0D, -Math.sin(angle));
    }

    /** Fades in over {@code in} ticks from the start and out over {@code out} ticks before {@code lifetime}. */
    static double envelope(int age, int lifetime, double in, double out) {
        return Math.min(Shells.ease((age + 1.0D) / in), Shells.ease((lifetime - age) / out));
    }
}
