package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** The shapes every Chronos cue is drawn from, so the skill keeps one look: clock faces, sand and afterimages. */
final class ChronosArt {
    static final String RING = "adapt:xp_glint";
    static final String TICK = "adapt:clock_tick";
    static final String SAND = "adapt:sand_grain";
    static final String GHOST = "adapt:afterimage";
    static final String RUNE = "adapt:rune_line";
    /** The colour the protected rewind, recall and echo trails were drawn in before Chronos moved to brass; they keep it. */
    static final Rgb SHADE = Rgb.of(0x42ADAA);
    /** How fast loose sand falls, in blocks per tick. */
    private static final double SAND_FALL = 0.07D;

    private ChronosArt() {
    }

    private static final Id DIAL_BAND = Shells.texture("time_dial");
    private static final Id SAND_BAND = Shells.texture("time_sand");
    private static final Id GHOST_FIGURE = Shells.texture("chrono_ghost");
    private static final Id HAND_CARD = Shells.texture("chrono_hand");
    private static final Id GLASS_BAND = Shells.texture("chrono_hourglass");
    static final Id BLADE_BAND = Shells.texture("chrono_arc");
    private static final int DIAL_TICKS = 10;
    private static final int GHOST_TICKS = 12;
    /** The protected rewind and echo figures start at this alpha; never change it. */
    private static final double GHOST_ALPHA = 0.7D;
    private static final int BRASS = 0xFFF0CC;

    /**
     * A brush for one of Chronos's sprites; skill-tinted ones take the skill colour from the palette. The chrono ring
     * sprite is a large ground decal, so rings and shells built point by point draw with the small clock tick instead.
     */
    static CueKit.Brush sprite(CueKit k, String particle) {
        return k.brush(RING.equals(particle) ? TICK : particle);
    }

    /** A steady clock at the anchor: a tick and a lower tock by turns, one every {@code period} ticks after the first. */
    static void clock(CueKit k, int period, double volume) {
        if (k.age() == 0 || k.age() % period != 0) {
            return;
        }
        boolean tock = (k.age() / period) % 2 == 0;
        k.sound("minecraft:block.lever.click", volume, tock ? 1.25D : 1.7D);
        k.sound("minecraft:block.note_block.hat", volume * 0.7D, tock ? 1.2D : 1.6D);
    }

    /** A clock's chime at the anchor: a struck bell under a bright note, for a start or an end. */
    static void chime(CueKit k, double volume, double pitch) {
        k.sound("minecraft:block.bell.use", volume * 0.5D, pitch);
        k.sound("minecraft:block.note_block.chime", volume, pitch);
    }

    /**
     * {@code hands} brass clock hands lying level round {@code center}, {@code radius} long and swept to
     * {@code degrees}; called each tick they turn, the last pose fading a few ticks after.
     */
    static void hands(CueKit k, Vec3 center, double radius, int hands, double degrees) {
        for (int hand = 0; hand < hands; hand++) {
            double length = radius * (hand % 2 == 0 ? 1.0D : 0.7D);
            MeshArt.flat(k, HAND_CARD, center, spoke(degrees + 360.0D * hand / Math.max(1, hands)), length,
                    Math.max(0.1D, length * 0.28D), 3, 0xFFFFFF, 1.0D);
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

    /** One sand grain in {@code tone} at {@code at}, falling under its own weight and carried by {@code drift}. */
    static void grain(CueKit k, Rgb tone, Vec3 at, Vec3 drift) {
        k.point(k.brush(SAND).tint(tone), at, drift.add(0.0D, -SAND_FALL, 0.0D));
    }

    /**
     * Standing afterimages spaced along {@code from} to {@code to} at the feet, fainter toward {@code to}, each drifting
     * back toward {@code from} at {@code drift} blocks per tick, so the trail reads as time running backward.
     */
    static void rewindTrail(CueKit k, Vec3 from, Vec3 to, int figures, double drift) {
        Vec3 span = to.subtract(from);
        Vec3 back = span.lengthSquared() < 1.0E-6D ? Vec3.ZERO : span.normalize().multiply(-drift);
        int total = Math.max(2, Math.min(4, figures));
        for (int index = 0; index < total; index++) {
            double share = (double) index / (total - 1);
            MeshArt.figure(k, GHOST_FIGURE, from.add(span.multiply(share)), 1.8D, back, GHOST_TICKS, BRASS,
                    0.7D * (1.0D - 0.6D * share));
        }
    }

    /** A streak of brass that runs from {@code from} to {@code to}, read as time pulled along it. */
    static void streak(CueKit k, Vec3 from, Vec3 to) {
        MeshArt.streak(k, BLADE_BAND, from, to, 0.06D, 7, 0xFFFFFF);
    }

    /** A band of sand round {@code center} at {@code radius}, filled {@code share} of the way round, held while sent. */
    static void bank(CueKit k, Vec3 center, double radius, double share) {
        k.flourish(14, (int age) -> WorldMeshes.disc(SAND_BAND, center, Math.max(0.05D, radius - 0.2D), radius)
                .turn(-Math.PI * 0.5D).sweep(0.0D, Math.PI * 2.0D * share).segments(Math.max(6, (int) Math.round(48.0D * share)))
                .repeat(Math.max(1.0D, Math.round(12.0D * share)) * share).alpha(age < 10 ? 0.9D : 0.9D * (14 - age) / 4.0D));
    }

    /** A shell of sand that swells from {@code from} to {@code to} round {@code center} and thins away. */
    static void sandPop(CueKit k, Vec3 center, double from, double to) {
        MeshArt.pop(k, SAND_BAND, center, from, to, 8, 0xFFFFFF);
    }

    /** A level ring of chrono rings at {@code radius}, each particle moving out at {@code outward}. */
    static void pulse(CueKit k, Vec3 center, double radius, int points, double outward) {
        dial(k, center, radius, outward);
    }

    /** A ring closing in on {@code center}: particles start at {@code radius} and move inward at {@code inward}. */
    static void closing(CueKit k, Vec3 center, double radius, int points, double inward) {
        dial(k, center, radius, -inward);
    }

    /**
     * A level clock face of twelve brass marks at {@code radius} that runs {@code outward} blocks a tick, inward when
     * negative, turns a little and fades as it goes.
     */
    static void dial(CueKit k, Vec3 center, double radius, double outward) {
        k.flourish(DIAL_TICKS, (int age) -> {
            double reach = Math.max(0.15D, radius + outward * age);
            double strength = Math.min(Shells.ease((age + 1.0D) / 2.0D), Shells.ease((DIAL_TICKS - age) / 5.0D));
            return dialFace(center, reach).turn(-age * 0.05D).alpha(strength);
        });
    }

    /** The cue's path from its anchor, as the {@code dx}, {@code dy}, {@code dz} numbers the server sends. */
    static Vec3 path(CueKit k) {
        return new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
    }

    /**
     * A glass hourglass with brass caps {@code half} either side of {@code center} along {@code axis}, its bulbs
     * {@code radius} wide; called each tick it turns with the axis.
     */
    static void hourglass(CueKit k, Vec3 center, Vec3 axis, double half, double radius) {
        k.flourish(3, (int age) -> hourglassMesh(center, axis, half, radius).alpha(MeshArt.fade(age, 3)));
    }

    /** The glass of {@link #hourglass} as one surface, for a caller that holds it. */
    static WorldMeshes.Mesh hourglassMesh(Vec3 center, Vec3 axis, double half, double radius) {
        Vec3 up = axis.lengthSquared() < 1.0E-6D ? Vec3.UP : axis.normalize();
        double[] radii = {radius, radius, radius * 0.85D, radius * 0.12D, radius * 0.85D, radius, radius};
        double[] heights = {half, half * 0.9D, half * 0.55D, 0.0D, -half * 0.55D, -half * 0.9D, -half};
        return WorldMeshes.lathe(GLASS_BAND, center, radii, heights).axis(up).segments(12).repeat(2.0D);
    }

    /**
     * A level arc of {@code texture} from {@code startDegrees} through {@code span} degrees round {@code center},
     * {@code width} deep at {@code radius}, that turns {@code spin} radians a tick and fades.
     */
    static void sweep(CueKit k, Id texture, Vec3 center, double radius, double width, double startDegrees, double span,
                      double spin) {
        double share = Math.max(0.01D, Math.min(1.0D, span / 360.0D));
        double start = -Math.toRadians(startDegrees + span);
        k.flourish(DIAL_TICKS, (int age) -> WorldMeshes.disc(texture, center, Math.max(0.02D, radius - width), radius)
                .turn(start - spin * age).sweep(0.0D, Math.PI * 2.0D * share).segments(Math.max(8, (int) Math.round(32.0D * share)))
                .repeat(Math.max(1.0D, Math.round(span / 30.0D)) * share).alpha(MeshArt.fade(age, DIAL_TICKS)));
    }

    /** A standing afterimage of a body {@code height} tall from {@code feet}, drifting at {@code drift} and fading. */
    static void ghost(CueKit k, Vec3 feet, double height, Vec3 drift) {
        ghost(k, feet, height, drift, GHOST_ALPHA);
    }

    /** {@link #ghost(CueKit, Vec3, double, Vec3)} at its own starting {@code alpha}, for a fainter figure. */
    static void ghost(CueKit k, Vec3 feet, double height, Vec3 drift, double alpha) {
        MeshArt.figure(k, GHOST_FIGURE, feet, height, drift, GHOST_TICKS, BRASS, alpha);
    }

    /**
     * The clock face of {@link #dial} lying still at {@code center}, drawn into this cue's surface {@code slot} at
     * {@code strength}; called each tick it holds for as long as the caller keeps it.
     */
    static void heldDial(CueKit k, int slot, Vec3 center, double radius, double strength) {
        k.mesh(slot, dialFace(center, radius).alpha(strength));
    }

    private static WorldMeshes.Mesh dialFace(Vec3 center, double radius) {
        return WorldMeshes.disc(DIAL_BAND, center.add(0.0D, 0.03D, 0.0D), radius * 0.55D, radius).segments(36).repeat(12.0D);
    }

    /** The level unit vector at {@code degrees}, in the same turn the clock hands use. */
    static Vec3 spoke(double degrees) {
        double angle = Math.toRadians(degrees);
        return new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
    }
}
