package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SurfaceProfile;
import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Drawn shapes for the axes, blocking, brewing, swords and ranged cues: shock rings, crowns, crescents, strands, ropes,
 * faces and walls as textured meshes, each timed over a window of the cue's ticks.
 */
final class GearMeshes {
    static final Id SHOCK = Shells.texture("gear_shock");
    static final Id SLASH = Shells.texture("gear_slash");
    static final Id ROPE = Shells.texture("gear_rope");
    static final Id STRAND = Shells.texture("gear_strand");
    static final Id SWIRL = Shells.texture("gear_swirl");
    static final Id WARD = Shells.texture("gear_ward");
    static final Id TARGE = Shells.texture("gear_targe");
    static final Id FLAME = Shells.texture("gear_flame");
    static final Id SOUL_FLAME = Shells.texture("gear_soulflame");
    static final Id SPLASH = Shells.texture("gear_splash");
    static final Id RIPPLE = Shells.texture("ripple");

    private static final Id FACE = Shells.texture("gear_clockface");
    private static final Id HAND = Shells.texture("time_hand");
    private static final Id STAR = Shells.texture("star");
    static final Id VEIL = Shells.texture("veil");
    static final Id SPLAT = Shells.texture("gear_splat");
    static final int WHITE = 0xFFFFFF;
    private static final double TAU = Math.PI * 2.0D;
    private static final Vec3 UP = new Vec3(0.0D, 1.0D, 0.0D);

    private GearMeshes() {
    }

    static int rgb(Rgb color) {
        return color == null ? WHITE : color.packed();
    }

    /** How far through ticks {@code from} to {@code from + length} the cue is, 0 to 1, or -1 outside them. */
    static double window(CueKit k, int from, int length) {
        int into = k.age() - from;
        if (into < 0 || into >= Math.max(1, length)) {
            return -1.0D;
        }
        return Math.min(1.0D, (into + 1.0D) / Math.max(1, length));
    }

    /** Fades in over {@code in} ticks and out over the last {@code out} of the cue's life. */
    static double life(CueKit k, int in, int out) {
        return Math.min(Shells.ease((k.age() + 1.0D) / Math.max(1, in)), Shells.ease((k.lifetime() - k.age()) / (double) Math.max(1, out)));
    }

    /** Strength of a window that rises over its first ticks and fades out through its second half. */
    static double flare(double share) {
        return Math.min(Shells.ease(share * 4.0D), Shells.ease((1.0D - share) * 2.2D + 0.05D));
    }

    /** A low cut that skims the ground from {@code from} to {@code to} through its window, thinning as it fades. */
    static void shock(CueKit k, int slot, Id texture, int tint, Vec3 center, double from, double to, int start, int length) {
        double share = window(k, start, length);
        if (share < 0.0D) {
            return;
        }
        double eased = 1.0D - (1.0D - share) * (1.0D - share);
        double radius = from + (to - from) * eased;
        double width = Math.max(0.2D, Math.min(1.1D, radius * 0.45D)) * (1.0D - share * 0.4D);
        k.mesh(slot, MeshArt.stroke(BrushPath.CUT, texture, center, UP, radius, width, share)
                .tint(tint).alpha(flare(share)));
    }

    /** An upright crown round {@code center} that widens from {@code from} to {@code to} and rises then sinks. */
    static void crown(CueKit k, int slot, Id texture, int tint, Vec3 center, double from, double to, double height, int start,
                      int length) {
        double share = window(k, start, length);
        if (share < 0.0D) {
            return;
        }
        double eased = 1.0D - (1.0D - share) * (1.0D - share);
        double radius = from + (to - from) * eased;
        double tall = height * Math.sin(Math.PI * Math.min(1.0D, share * 1.1D));
        k.mesh(slot, WorldMeshes.band(texture, center, radius, 0.0D, Math.max(0.05D, tall)).segments(segments(radius))
                .panels(SurfaceProfile.FLAME).repeat(tiles(radius, 1.0D)).tint(tint).alpha(flare(share)));
    }

    /**
     * A crescent of {@code spanDegrees} at {@code radius} round {@code center} in the plane across {@code axis}, its head
     * swinging {@code travelDegrees} across {@code facing} through its window; a negative travel swings the other way.
     */
    static void slash(CueKit k, int slot, int tint, Vec3 center, Vec3 axis, Vec3 facing, double radius, double spanDegrees,
                      double travelDegrees, int start, int length) {
        double share = window(k, start, length);
        if (share < 0.0D) {
            return;
        }
        Vec3 normal = unit(travelDegrees < 0.0D ? axis.multiply(-1.0D) : axis, UP);
        double travel = Math.toRadians(Math.abs(travelDegrees));
        double span = Math.toRadians(Math.max(10.0D, spanDegrees));
        double head = angle(normal, facing) - travel / 2.0D + travel * Shells.ease(share) + span / 2.0D;
        double grown = span * Math.min(1.0D, 0.35D + share * 1.3D);
        k.mesh(slot, WorldMeshes.disc(SLASH, center, radius * 0.45D, radius).axis(normal).sweep(0.0D, Math.min(Math.PI * 2.0D, grown)).turn(head - grown)
                .segments(18).ends(0.36D, 0.06D).tint(tint).alpha(flare(share)));
    }

    /** A straight strand from {@code from} to {@code to}, {@code thickness} across, its texture scrolled by {@code scroll}. */
    static void strand(CueKit k, int slot, Id texture, int tint, Vec3 from, Vec3 to, double thickness, double alpha, double scroll) {
        Vec3 along = to.subtract(from);
        double length = along.length();
        if (length < 1.0E-3D || alpha <= 0.0D) {
            return;
        }
        double radius = Math.max(0.01D, thickness * 0.5D);
        k.mesh(slot, WorldMeshes.lathe(texture, from, new double[]{radius, radius}, new double[]{length, 0.0D}).axis(along)
                .segments(6).rows(scroll, scroll + length / Math.max(0.25D, thickness * 4.0D)).tint(tint).alpha(alpha));
    }

    /** A strand that grows from {@code from} to {@code to} over the window and thins away after it lands. */
    static void streak(CueKit k, int slot, Id texture, int tint, Vec3 from, Vec3 to, double thickness, int start, int length) {
        double share = window(k, start, length);
        if (share < 0.0D) {
            return;
        }
        double reach = Math.min(1.0D, share * 2.5D);
        double tail = Math.max(0.0D, share * 1.6D - 0.6D);
        Vec3 along = to.subtract(from);
        strand(k, slot, texture, tint, from.add(along.multiply(tail)), from.add(along.multiply(reach)),
                thickness * (1.0D - share * 0.5D), flare(share), share);
    }

    /** A rope sagging {@code sag} blocks between its ends, drawn as four strands in slots {@code slot} to {@code slot + 3}. */
    static void rope(CueKit k, int slot, Vec3 from, Vec3 to, double sag, double thickness, double alpha) {
        rope(k, slot, from, to, sag, thickness, alpha, WHITE);
    }

    /** {@link #rope(CueKit, int, Vec3, Vec3, double, double, double)} in {@code tint}. */
    static void rope(CueKit k, int slot, Vec3 from, Vec3 to, double sag, double thickness, double alpha, int tint) {
        int pieces = 4;
        Vec3 previous = from;
        double run = 0.0D;
        for (int piece = 1; piece <= pieces; piece++) {
            double t = (double) piece / pieces;
            Vec3 next = from.add(to.subtract(from).multiply(t)).add(0.0D, -sag * 4.0D * t * (1.0D - t), 0.0D);
            strand(k, slot + piece - 1, ROPE, tint, previous, next, thickness, alpha, run);
            run += previous.subtract(next).length() / Math.max(0.25D, thickness * 4.0D);
            previous = next;
        }
    }

    /** A flat face across {@code normal}, from {@code inner} to {@code outer}, turned by {@code turn}. */
    static void face(CueKit k, int slot, Id texture, int tint, Vec3 center, Vec3 normal, double inner, double outer, double turn,
                     double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        if (texture.equals(STRAND)) {
            k.mesh(slot, MeshArt.stroke(BrushPath.WISP, texture, center, normal, outer, outer - inner, k.progress())
                    .tint(tint).alpha(alpha));
            return;
        }
        k.mesh(slot, WorldMeshes.disc(texture, center, inner, outer).axis(unit(normal, UP)).segments(segments(outer))
                .turn(turn).tint(tint).alpha(alpha));
    }

    /** A round shield face in front of {@code center} that pops out over its window and settles back. */
    static void targe(CueKit k, int slot, int tint, Vec3 center, Vec3 facing, double radius, int start, int length) {
        double share = window(k, start, length);
        if (share < 0.0D) {
            return;
        }
        double pop = 0.6D + 0.4D * Shells.ease(share * 3.0D);
        face(k, slot, TARGE, tint, center, facing, 0.0D, radius * pop, 0.0D, flare(share));
        face(k, slot + 1, WARD, tint, center.add(unit(facing, UP).multiply(0.02D)), facing, radius * pop * 0.9D,
                radius * pop * (1.05D + 0.5D * share), share, flare(share) * 0.8D);
    }

    /**
     * A curved wall of {@code spanDegrees} centred on {@code facing}, {@code radius} out from {@code center} and from
     * {@code low} to {@code high} above it.
     */
    static void wall(CueKit k, int slot, Id texture, int tint, Vec3 center, Vec3 facing, double radius, double spanDegrees,
                     double low, double high, double alpha, double scroll) {
        if (alpha <= 0.0D) {
            return;
        }
        double span = Math.toRadians(Math.max(10.0D, Math.min(360.0D, spanDegrees)));
        double arc = span * radius;
        double tall = Math.max(0.05D, high - low);
        k.mesh(slot, WorldMeshes.band(texture, center, radius, low, high).sweep(0.0D, span).turn(angle(UP, facing) - span / 2.0D)
                .segments(Math.max(8, Math.min(48, (int) Math.round(arc * 4.0D)))).repeat(Math.max(1.0D, Math.round(arc / 2.0D)))
                .rows(scroll, scroll + tall / 2.0D).tint(tint).alpha(alpha));
    }

    /**
     * A standing ring of {@code texture} round {@code center}, {@code high} tall with the whole texture once up it and
     * one repeat per {@code tile} blocks round it, drifting round by {@code drift}.
     */
    static void fence(CueKit k, int slot, Id texture, int tint, Vec3 center, double radius, double high, double tile, double drift,
                      double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        k.mesh(slot, WorldMeshes.band(texture, center, radius, 0.0D, high).segments(segments(radius)).repeat(tiles(radius, tile))
                .scroll(drift, 0.0D).tint(tint).alpha(alpha));
    }

    /** A turning band of wind streaks round {@code axis}, for spirals and helices. */
    static void swirl(CueKit k, int slot, Id texture, int tint, Vec3 base, Vec3 axis, double radius, double height, double turn,
                      double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        k.mesh(slot, WorldMeshes.band(texture, base, radius, 0.0D, height).axis(unit(axis, UP)).segments(segments(radius))
                .repeat(tiles(radius, 2.0D)).turn(turn).rows(0.0D, Math.max(0.5D, height / 2.0D)).tint(tint).alpha(alpha));
    }

    /** A clock face of {@code radius} across {@code normal} with a hand turned {@code hand} radians, for Axes' time cuts. */
    static void clock(CueKit k, int slot, int tint, Vec3 center, Vec3 normal, double radius, double hand, double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        Vec3 axis = unit(normal, UP);
        k.mesh(slot, WorldMeshes.disc(FACE, center, 0.0D, radius).axis(axis).segments(48).tint(tint).alpha(alpha));
        k.mesh(slot + 1, WorldMeshes.disc(HAND, center.add(axis.multiply(0.02D)), radius * 0.08D, radius * 0.8D).axis(axis).segments(128)
                .turn(hand).tint(tint).alpha(alpha));
    }

    /**
     * A stain laid flat on the ground at {@code center} that splashes out to {@code radius} in its first ticks, holds, then
     * soaks away through the last third of its window; {@code turn} sets which way its lobes lie.
     */
    static void splat(CueKit k, int slot, int tint, Vec3 center, double radius, double turn, int start, int length) {
        double share = window(k, start, length);
        if (share < 0.0D) {
            return;
        }
        double spread = Shells.ease(share * Math.max(1.0D, length / 3.0D));
        double soak = Shells.ease((1.0D - share) * 3.0D);
        k.mesh(slot, WorldMeshes.disc(SPLAT, center.add(0.0D, 0.02D + 0.002D * (slot % 8), 0.0D), 0.0D, radius * (0.35D + 0.65D * spread))
                .segments(32).turn(turn).tint(tint).alpha(0.92D * soak));
    }

    /** A turn for a stain at {@code at} that stays the same every tick. */
    static double lay(Vec3 at) {
        long bits = Double.doubleToLongBits(Math.floor(at.x() * 8.0D)) * 31L + Double.doubleToLongBits(Math.floor(at.z() * 8.0D));
        return (bits & 1023L) / 1023.0D * TAU;
    }

    /** A glint sprite that opens and closes over the window. */
    static void glint(CueKit k, int slot, int tint, Vec3 at, double size, int start, int length) {
        double share = window(k, start, length);
        if (share < 0.0D) {
            return;
        }
        double open = Math.sin(Math.PI * share);
        k.mesh(slot, WorldMeshes.sprite(STAR, at, size * (0.4D + 0.6D * open), size * (0.4D + 0.6D * open)).turn(share * 0.8D)
                .tint(tint).alpha(open));
    }

    /** The up axis leaned {@code degrees} toward the right of {@code facing}, for a swing that cuts on a slant. */
    static Vec3 lean(Vec3 facing, double degrees) {
        Vec3 ahead = unit(new Vec3(facing.x(), 0.0D, facing.z()), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 right = new Vec3(-ahead.z(), 0.0D, ahead.x());
        double radians = Math.toRadians(degrees);
        return UP.multiply(Math.cos(radians)).add(right.multiply(Math.sin(radians)));
    }

    /** The angle round {@code axis} that the lathe frame gives to direction {@code toward}. */
    static double angle(Vec3 axis, Vec3 toward) {
        Vec3 up = unit(axis, UP);
        Vec3 side = Math.abs(up.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : unit(new Vec3(up.z(), 0.0D, -up.x()), UP);
        Vec3 front = up.cross(side);
        return Math.atan2(toward.dot(front), toward.dot(side));
    }

    static Vec3 unit(Vec3 vector, Vec3 fallback) {
        double length = vector == null ? 0.0D : vector.length();
        return length < 1.0E-6D ? fallback : vector.multiply(1.0D / length);
    }

    private static int segments(double radius) {
        return Math.max(16, Math.min(96, (int) Math.round(radius * 14.0D)));
    }

    private static double tiles(double radius, double blocksPerTile) {
        return Math.max(2.0D, Math.round(TAU * radius / blocksPerTile));
    }
}
