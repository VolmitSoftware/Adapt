package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Stealth's materials as geometry: smoke tongues, wool fragments, smoked and tinted glass panes. */
final class StealthArt {
    /** A mid smoke grey, between the dark smoke and the wool. */
    static final int SMOKE = mix(SkillMaterial.STEALTH_SMOKE, SkillMaterial.STEALTH_WOOL, 0.55D);
    static final int SMOKE_DARK = SkillMaterial.STEALTH_SMOKE.packed();
    static final Id BLACK_WOOL = Id.minecraft("black_wool");
    static final Id GRAY_WOOL = Id.minecraft("gray_wool");
    static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
    static final Id WARD_GLASS = Id.minecraft("light_blue_stained_glass");
    static final Id VEIL = Shells.texture("veil");
    static final Id CRACK = Shells.texture("crack");
    static final Id STAR = Shells.texture("star");
    static final Id SAND = Shells.texture("time_sand");
    static final Id SPLAT = Shells.texture("gear_splat");
    static final double GRAVITY = 0.04D;
    private static final int KNOTS = 6;

    private StealthArt() {
    }

    /**
     * A smoke tongue from {@code root} along {@code along} for {@code reach} blocks, its tip lifted {@code lift} and
     * {@code width} at its widest; the root thins first.
     */
    static void tongue(CueKit k, int slot, Vec3 root, Vec3 along, double reach, double lift, double width, int tint,
                       double alpha) {
        if (alpha <= 0.01D || reach <= 0.01D) {
            return;
        }
        Vec3 way = along.lengthSquared() < 1.0E-9D ? new Vec3(0.0D, 0.0D, 1.0D) : along.normalize();
        Vec3[] points = new Vec3[KNOTS];
        double[] widths = new double[KNOTS];
        for (int knot = 0; knot < KNOTS; knot++) {
            double t = knot / (KNOTS - 1.0D);
            points[knot] = way.multiply(reach * t).add(0.0D, lift * t * t, 0.0D);
            widths[knot] = Math.max(0.002D, width * Math.sin(Math.PI * (0.15D + 0.85D * t)) * (0.4D + 0.6D * t));
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, root, points, widths).tint(tint).alpha(alpha));
    }

    /** A smoke tongue bent round {@code center} at {@code radius}, from {@code from} through {@code sweep} degrees, level. */
    static void curl(CueKit k, int slot, Vec3 center, double radius, double from, double sweep, double width, int tint,
                     double alpha) {
        if (alpha <= 0.01D) {
            return;
        }
        Vec3[] points = new Vec3[KNOTS + 2];
        double[] widths = new double[points.length];
        for (int knot = 0; knot < points.length; knot++) {
            double t = knot / (points.length - 1.0D);
            points[knot] = ChronosArt.spoke(from + sweep * t).multiply(radius);
            widths[knot] = Math.max(0.002D, width * Math.sin(Math.PI * t));
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, center, points, widths).tint(tint).alpha(alpha));
    }

    /** An upright card of half size {@code halfWidth} by {@code halfHeight} facing {@code facing}. */
    static WorldMeshes.Mesh pane(Id texture, Vec3 center, Vec3 facing, double halfWidth, double halfHeight) {
        Vec3 flat = CueKit.flat(facing);
        Vec3 across = CueKit.side(flat.lengthSquared() < 1.0E-9D ? new Vec3(0.0D, 0.0D, 1.0D) : flat);
        return WorldMeshes.card(texture, center, new double[]{halfWidth, halfWidth}, new double[]{halfHeight, -halfHeight})
                .axis(Vec3.UP).across(across);
    }

    /** A flat card lying across {@code normal}, square {@code half} each way. */
    static WorldMeshes.Mesh facing(Id texture, Vec3 center, Vec3 normal, double half) {
        Vec3 axis = CueKit.side(normal);
        return WorldMeshes.card(texture, center, new double[]{half, half}, new double[]{half, -half}).axis(axis)
                .across(normal.cross(axis));
    }

    /**
     * {@code count} small pieces of {@code block} thrown from {@code origin} along {@code along} at {@code speed}, that
     * fall, bounce once on {@code floorY} and rest there until they shrink away at the end of {@code life}.
     */
    static void pieces(CueKit k, int slot, Vec3 origin, Vec3 along, Id block, int count, double speed, double size,
                       double floorY, int age, int life) {
        if (age < 0 || age >= life) {
            return;
        }
        TradeArt.chipsOut(k, slot, origin, along, block, TradeArt.Chips.thrown(count, speed).spread(30.0D)
                .size(size, size * 1.4D).floor(floorY).bounce(0.25D), age, life);
    }

    /** The level way from the camera to the anchor, or south without a camera. */
    static Vec3 away(CueKit k, Vec3 sent) {
        Vec3 flat = CueKit.flat(sent);
        if (flat.lengthSquared() > 1.0E-6D) {
            return flat.normalize();
        }
        CueKit.Camera camera = k.camera();
        Vec3 view = camera == null ? Vec3.ZERO : CueKit.flat(k.anchor().subtract(camera.position()));
        return view.lengthSquared() > 1.0E-6D ? view.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    /** Where a hand-held accent sits for this viewer: beside the held item in first person, at the hand side otherwise. */
    static Vec3 hand(CueKit k) {
        Vec3 view = k.firstPersonActor() ? k.handView(true) : null;
        return view == null ? k.handPoint(true) : view;
    }

    /**
     * A bead of {@code colour} that forms at {@code from} on tick {@code start}, falls to {@code floorY}, lies there as a
     * splat of {@code splat} and dries away over {@code dry} ticks.
     */
    static void drip(CueKit k, int slot, int colour, Vec3 from, double radius, double splat, int start, double floorY,
                     int dry, double alpha) {
        int t = k.age() - start;
        if (t < 0 || alpha <= 0.0D) {
            return;
        }
        double land = Math.sqrt(2.0D * Math.max(0.0D, from.y() - floorY) / GRAVITY);
        if (t < land) {
            Vec3 at = from.add(0.0D, -0.5D * GRAVITY * t * t, 0.0D);
            k.mesh(slot, WorldMeshes.sphere(MeshArt.BAND, at, radius, 6, 0.0D, 1.0D).segments(8).tint(colour).alpha(alpha));
            return;
        }
        double share = (t - land) / Math.max(1, dry);
        if (share >= 1.0D || splat <= 0.0D) {
            return;
        }
        Vec3 rest = new Vec3(from.x(), floorY + 0.02D, from.z());
        k.mesh(slot, WorldMeshes.disc(SPLAT, rest, 0.0D, splat * (1.0D - 0.4D * share)).segments(16).tint(colour)
                .alpha(alpha * (1.0D - share)));
    }

    /** The tick a {@link #drip} from {@code height} above its floor lands, counted from its start. */
    static int landing(double height) {
        return (int) Math.ceil(Math.sqrt(2.0D * Math.max(0.0D, height) / GRAVITY));
    }

    static int mix(Rgb from, Rgb to, double share) {
        double take = Math.max(0.0D, Math.min(1.0D, share));
        double keep = 1.0D - take;
        int red = (int) Math.round(from.red() * keep + to.red() * take);
        int green = (int) Math.round(from.green() * keep + to.green() * take);
        int blue = (int) Math.round(from.blue() * keep + to.blue() * take);
        return (red << 16) | (green << 8) | blue;
    }

    static int mix(int from, int to, double share) {
        return mix(Rgb.of(from), Rgb.of(to), share);
    }
}
