package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The shapes every Rift cue is drawn from, so the skill keeps one look: tears, cracks, shards, threads and rings. */
final class RiftArt {
    static final String SHARD = "adapt:rift_shard";
    static final String MOTE = "adapt:void_mote";
    static final String THREAD = "adapt:thread";
    static final String RIBBON = "adapt:shade_ribbon";
    static final String IMPACT = "adapt:impact_ring";
    private static final Id RING_BAND = Shells.texture("gate_ring");
    private static final Id TEAR_CARD = Shells.texture("rift_tear");
    private static final Id CRACK_CARD = Shells.texture("rift_crack");
    private static final Id THREAD_TUBE = Shells.texture("rift_thread");
    private static final int TEAR_LINGER = 5;
    private static final int THREAD_LINGER = 6;
    private static final double THREAD_RADIUS = 0.035D;
    private static final int RING_TICKS = 9;
    private static final double RING_WIDTH = 0.25D;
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
     * A tear: an upright slit of void {@code height} tall at {@code center}, seen from {@code facing}, opened to
     * {@code open} of its full {@code width}. Called every tick it follows the opening; once, it lingers and fades.
     */
    static void tear(CueKit k, Vec3 center, Vec3 facing, double height, double width, double open) {
        tear(k, center, facing, height, width, open, 0xFFFFFF);
    }

    /** As {@link #tear}, its lips tinted {@code tint}. */
    static void tear(CueKit k, Vec3 center, Vec3 facing, double height, double width, double open, int tint) {
        Vec3 across = CueKit.side(unit(CueKit.flat(facing), new Vec3(0.0D, 0.0D, 1.0D)));
        MeshArt.lens(k, TEAR_CARD, center, Vec3.UP, across, height, width, open, TEAR_LINGER, tint, 0.95D);
    }

    /** A level tear lying flat, as a hole opening in the ground or overhead. */
    static void floorTear(CueKit k, Vec3 center, Vec3 along, double length, double width, double open) {
        Vec3 forward = unit(CueKit.flat(along), new Vec3(0.0D, 0.0D, 1.0D));
        MeshArt.lens(k, TEAR_CARD, center, forward, CueKit.side(forward), length, width, open, TEAR_LINGER, 0xFFFFFF, 0.95D);
    }

    /** A crack of void {@code length} long run out flat across the ground from {@code start} along {@code along}. */
    static void crack(CueKit k, Vec3 start, Vec3 along, double length, double width, int ticks) {
        MeshArt.flat(k, CRACK_CARD, start, along, length, width, ticks, 0xFFFFFF, 1.0D);
    }

    /** A shell of void shards that swells from {@code from} to {@code to} round {@code center} and thins away. */
    static void pop(CueKit k, Vec3 center, double from, double to, int tint) {
        MeshArt.pop(k, MeshArt.RIPPLE, center, from, to, 7, tint);
    }

    /** Shards flung from {@code at} along {@code direction} within {@code spread} degrees. */
    static void fling(CueKit k, Vec3 at, Vec3 direction, double spread, int count, double minSpeed, double maxSpeed) {
        k.cone(k.brush(SHARD), at, unit(direction, Vec3.UP), spread, count, minSpeed, maxSpeed);
    }

    /** A dart of void glass that runs from {@code from} to {@code to}, read as travel. */
    static void streak(CueKit k, Vec3 from, Vec3 to) {
        streak(k, from, to, 0xFFFFFF);
    }

    /** As {@link #streak}, tinted {@code tint}. */
    static void streak(CueKit k, Vec3 from, Vec3 to, int tint) {
        MeshArt.streak(k, THREAD_TUBE, from, to, 0.07D, 6, tint);
    }

    /** A thread pulled taut from {@code from} to {@code to} that sags by {@code sag} blocks at its middle. */
    static void thread(CueKit k, Vec3 from, Vec3 to, double sag) {
        Vec3 middle = from.add(to.subtract(from).multiply(0.5D)).add(0.0D, -sag, 0.0D);
        MeshArt.tube(k, THREAD_TUBE, from, middle, THREAD_RADIUS, THREAD_LINGER, 0xFFFFFF, 0.9D);
        MeshArt.tube(k, THREAD_TUBE, middle, to, THREAD_RADIUS, THREAD_LINGER, 0xFFFFFF, 0.9D);
    }

    /** A void slash: a level arc of {@code degrees} at {@code radius} round {@code center}, centred on {@code facing}. */
    static void slash(CueKit k, Vec3 center, Vec3 facing, double radius, double degrees, int tint) {
        MeshArt.slash(k, THREAD_TUBE, center, facing, radius, degrees, 0.24D, 7, tint);
    }

    /** A shock wave: a ring of ender eyes at {@code radius} racing outward at {@code outward} with a few shards lifting off it. */
    static void wave(CueKit k, Vec3 center, double radius, int points, double outward) {
        ring(k, center, radius, outward);
        k.ring(k.brush(SHARD), center, radius, Math.max(3, points / 4), outward, 0.04D);
    }

    /**
     * A level ring of the rift's eye band at {@code radius} that runs {@code outward} blocks a tick, inward when
     * negative, and fades as it goes.
     */
    static void ring(CueKit k, Vec3 center, double radius, double outward) {
        k.flourish(RING_TICKS, (int age) -> {
            double reach = Math.max(0.12D, radius + outward * age);
            double strength = Math.min(Shells.ease((age + 1.0D) / 2.0D), Shells.ease((RING_TICKS - age) / 5.0D));
            return WorldMeshes.disc(RING_BAND, center.add(0.0D, 0.03D, 0.0D), Math.max(0.02D, reach - RING_WIDTH), reach)
                    .segments(Math.max(16, Math.min(64, (int) Math.round(reach * 20.0D))))
                    .repeat(Math.max(1.0D, Math.round(Math.PI * reach))).turn(age * 0.08D).alpha(strength);
        });
    }
}
