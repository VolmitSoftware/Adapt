package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.api.fx.TemporalFragments;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** The bomb arrests flying sand. Stasis holds sand and amethyst still. Frozen Moment splits the ground into crystal. */
final class ChronosFieldCues {
    private static final Rgb AMBER_DUST = Rgb.of(0xD9A441);
    /** Ceiling of a held dome's cue; its anchor ends it first. */
    private static final int HELD = 2400;
    private static final int SAND_FADE_IN = TemporalFragments.LOCK;
    private static final int COLLAPSE = TemporalFragments.RELEASE;
    private static final double TAU = Math.PI * 2.0D;
    /** Ticks one pulse of a held field lasts, and how long after the last pulse its dome still stands at full. */
    private static final int PULSE_TICKS = 16;
    private static final double PULSE_HOLD = 8.0D;
    private static final long TICK_NANOS = 50_000_000L;
    private static final long PULSE_FORGET_NANOS = 40L * TICK_NANOS;
    /** Each pulsed dome by place: when it first pulsed, when it last did, and whether its end cue has played. */
    private static final Map<String, long[]> PULSES = new ConcurrentHashMap<>();
    private static final Id SAND_SHELL = Shells.texture("suspended_sand");
    private static final double SHELL_ALPHA = 0.2D;
    private static final double RING_ALPHA = 0.4D;
    private static final double RING_WIDTH = 0.25D;
    private static final double SHELL_IN = 6.0D;
    private static final double SHELL_OUT = 10.0D;
    private static final int SHELL_SLOT = 100;
    private static final int SPLIT_TINT = 0xB58AE6;

    private ChronosFieldCues() {
    }

    static void register(CueSet cues) {
        cues.cue("time_bomb", 12, ChronosFieldCues::timeBomb);
        cues.cue("time_bomb_field", HELD, ChronosFieldCues::timeBombField);
        cues.cue("time_bomb_end", COLLAPSE + 4, ChronosFieldCues::timeBombEnd);
        cues.cue("field_lattice", PULSE_TICKS, ChronosFieldCues::fieldPulse);
        cues.cue("stasis_cast", 6, ChronosFieldCues::stasisCast);
        cues.cue("stasis_bubble", HELD, k -> held(k, StoppedTime.STASIS));
        cues.cue("stasis_shell", PULSE_TICKS, k -> edge(k, StoppedTime.STASIS));
        cues.cue("stasis_end", StoppedTime.STASIS.release(), k -> release(k, StoppedTime.STASIS));
        cues.cue("frozen_cast", 7, ChronosFieldCues::split);
        cues.cue("frozen_field", HELD, k -> held(k, StoppedTime.FROZEN));
        cues.cue("frozen_edge", PULSE_TICKS, k -> edge(k, StoppedTime.FROZEN));
        cues.cue("frozen_end", StoppedTime.FROZEN.release(), k -> release(k, StoppedTime.FROZEN));
        cues.cue("frozen_grip", 9, ChronosFieldCues::grip);
    }

    /** The bomb breaks: a little sand thrown out along the ground. */
    private static void timeBomb(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 0.8D));
        if (k.at(0)) {
            Vec3 breeze = k.heading().multiply(Math.min(.21, radius * .05));
            for (int grain = 0; grain < 4; grain++) {
                k.point(k.dust(AMBER_DUST, .72F), k.anchor(),
                        breeze.multiply(.25 + .24 * grain).add(0, .06 + .035 * (grain % 3), 0));
            }
            k.sound("minecraft:entity.splash_potion.break", 0.4D, 0.8D);
            k.sound("minecraft:block.sand.break", 0.6D, 0.7D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.note_block.hat", 0.35D, 1.6D);
        }
    }

    private static void timeBombField(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 6.0D));
        int age = k.age();
        double fade = Shells.ease((age + 1.0D) / SAND_FADE_IN);
        Vec3 center = k.anchor();
        sandFlight(k::mesh, center, radius, age, 0, fade);
        if (age % 3 == 0 && k.random().nextDouble() < fade) {
            Vec3 at = inside(k.random(), radius * 0.8D);
            k.point(k.dust(AMBER_DUST, 0.6F), center.add(at.x(), Math.max(-0.8D, at.y()), at.z()),
                    new Vec3(0.0D, 0.004D, 0.0D));
        }
        if (k.at(0)) {
            ChronosArt.chime(k, 0.45D, 0.8D);
        }
        ChronosArt.clock(k, 10, 0.4D);
    }

    private static void sandFlight(BiConsumer<Integer, WorldMeshes.Mesh> show, Vec3 center, double radius,
                                   double age, double release, double strength) {
        for (int i = 0; i < TemporalFragments.PARTS; i++) {
            show.accept(i, WorldMeshes.piece(center, TemporalFragments.shape(i),
                    TemporalFragments.pose(i, radius, age, release)).tint(TemporalFragments.tint(i)).alpha(strength));
        }
    }

    /**
     * A field held by a pulse: the server sends this cue every few ticks while the field stands, and every pulse draws
     * the one dome of its place, aged from the first pulse. The dome fades once the pulses stop or its end cue plays.
     */
    private static void fieldPulse(CueKit k) {
        Pulsed held = pulse(k, "sand");
        if (held == null) {
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 6.0D));
        double fade = Shells.ease((held.age + 1.0D) / SAND_FADE_IN);
        sandFlight(held, k.anchor(), radius, held.age, 0, fade * held.strength);
    }

    /** The dome this pulse belongs to, or null once its end cue has played. */
    private static Pulsed pulse(CueKit k, String kind) {
        Vec3 at = k.anchor();
        String place = kind + '@' + Math.round(at.x() * 4.0D) + ',' + Math.round(at.y() * 4.0D) + ',' + Math.round(at.z() * 4.0D);
        long now = System.nanoTime();
        PULSES.values().removeIf((long[] seen) -> now - seen[1] > PULSE_FORGET_NANOS);
        long[] seen = PULSES.get(place);
        if (seen != null && seen[2] != 0L) {
            return null;
        }
        if (k.at(0)) {
            if (seen == null) {
                seen = new long[]{now, now, 0L};
                PULSES.put(place, seen);
            }
            seen[1] = now;
        }
        if (seen == null) {
            return null;
        }
        double silent = (now - seen[1]) / (double) TICK_NANOS;
        return new Pulsed(place, (now - seen[0]) / (double) TICK_NANOS,
                1.0D - Shells.ease((silent - PULSE_HOLD) / (PULSE_TICKS - PULSE_HOLD)));
    }

    /** Ends the pulsed dome at this cue's anchor, so its end cue takes over. */
    private static void endPulse(CueKit k, String kind) {
        Vec3 at = k.anchor();
        String place = kind + '@' + Math.round(at.x() * 4.0D) + ',' + Math.round(at.y() * 4.0D) + ',' + Math.round(at.z() * 4.0D);
        long[] seen = PULSES.get(place);
        if (seen != null) {
            seen[2] = 1L;
        }
    }

    /** One pulsed dome this tick: where its surfaces are shown, its age in ticks and how far it has faded. */
    private record Pulsed(String place, double age, double strength) implements BiConsumer<Integer, WorldMeshes.Mesh> {
        @Override
        public void accept(Integer slot, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(place + '#' + slot, mesh);
        }
    }

    /** The hanging sand falls and the last grains strike the ground. */
    private static void timeBombEnd(CueKit k) {
        if (k.at(0)) {
            endPulse(k, "sand");
        }
        double radius = Math.max(1.0D, k.number("radius", 6.0D));
        Vec3 center = k.anchor();
        int age = k.age();
        if (age < COLLAPSE) {
            double left = 1.0D - Shells.ease((age + 1.0D) / COLLAPSE);
            sandFlight(k::mesh, center, radius, SAND_FADE_IN, age + 1, Math.min(1.0D, left * 1.6D));
            if (age % 3 == 0) {
                k.sound("minecraft:block.note_block.hat", 0.3D, 1.5D + age * 0.05D);
            }
        }
        if (k.at(COLLAPSE)) {
            k.point(k.dust(AMBER_DUST, .8F), center, new Vec3(0, .035, 0));
            k.sound("minecraft:block.sand.break", 0.9D, 0.6D);
            ChronosArt.chime(k, 0.5D, 0.5D);
        }
    }

    private static double radius(CueKit k) {
        return Math.max(0.5, k.number("radius", 3));
    }

    /** The ground under {@code center} and, for Frozen Moment, under each split's end, as this client sees it. */
    static StoppedTime.Floor floor(CueKit k, StoppedTime style, Vec3 center, double radius) {
        int reach = style.groundReach(radius);
        return style.floor(radius, (double dx, double dz) -> {
            Vec3 hit = k.groundAt(center.add(dx, 0.0D, dz), reach);
            return hit == null ? Double.NaN : hit.y() - CueKit.GROUND_LIFT - center.y();
        });
    }

    static void held(CueKit k, StoppedTime style) {
        double radius = radius(k);
        StoppedTime.Floor floor = floor(k, style, k.anchor(), radius);
        draw(k::mesh, style, k.anchor(), radius, floor, k.age() + 1, 0, 1);
        if (style == StoppedTime.STASIS) {
            volume(k, k.anchor(), radius, floor, Shells.ease((k.age() + 1.0D) / SHELL_IN));
        }
    }

    private static void edge(CueKit k, StoppedTime style) {
        Pulsed frame = pulse(k, style.name());
        if (frame == null) {
            return;
        }
        double radius = radius(k);
        StoppedTime.Floor floor = floor(k, style, k.anchor(), radius);
        draw(frame, style, k.anchor(), radius, floor, frame.age + 1, 0, frame.strength);
        if (style == StoppedTime.STASIS) {
            volume(k, k.anchor(), radius, floor, Shells.ease((frame.age + 1.0D) / SHELL_IN) * frame.strength);
        }
    }

    static void release(CueKit k, StoppedTime style) {
        if (k.at(0)) {
            endPulse(k, style.name());
            if (style == StoppedTime.FROZEN) {
                k.sound("minecraft:block.amethyst_cluster.break", 0.38, 0.75);
            } else {
                k.sound("minecraft:block.amethyst_block.chime", 0.38, 1.25);
            }
        }
        if (style == StoppedTime.FROZEN && k.at(4)) {
            k.sound("minecraft:block.small_amethyst_bud.break", 0.3, 1.2);
        }
        double radius = radius(k);
        StoppedTime.Floor floor = floor(k, style, k.anchor(), radius);
        draw(k::mesh, style, k.anchor(), radius, floor, style.lock(), k.age() + 1, 1 - k.progress() * k.progress());
        if (style == StoppedTime.STASIS) {
            double left = 1.0D - Math.min(1.0D, (k.age() + 1.0D) / SHELL_OUT);
            volume(k, k.anchor(), radius, floor, 0.5D * left * left);
        }
    }

    /**
     * The Stasis Field look round {@code center} for a cue at {@code age} of its lifetime: it locks over the style's
     * lock ticks, holds, and releases over the style's release ticks before the lifetime ends. It fills this cue's
     * surfaces 0 to {@link #STASIS_SLOTS} - 1.
     */
    static void stasis(CueKit k, Vec3 center, double radius, int age, double strength) {
        StoppedTime style = StoppedTime.STASIS;
        StoppedTime.Floor floor = floor(k, style, center, radius);
        int releaseAt = Math.max(style.lock(), k.lifetime() - style.release());
        if (age < releaseAt) {
            draw(k::mesh, style, center, radius, floor, age + 1, 0, strength);
            return;
        }
        double gone = Math.min(1.0D, (age - releaseAt) / (double) Math.max(1, style.release() - 1));
        draw(k::mesh, style, center, radius, floor, style.lock(), age - releaseAt + 1, strength * (1.0D - gone * gone));
    }

    /** How many surfaces {@link #stasis} draws. */
    static final int STASIS_SLOTS = StoppedTime.STASIS.parts();

    private static void draw(BiConsumer<Integer, WorldMeshes.Mesh> show, StoppedTime style, Vec3 center, double radius,
                             StoppedTime.Floor floor, double age, double release, double strength) {
        for (int i = 0; i < style.parts(); i++) {
            if (style.drawn(i, floor)) {
                show.accept(i, WorldMeshes.piece(center, style.shape(i), style.pose(i, radius, age, release, floor))
                        .tint(style.tint(i)).alpha(strength));
            }
        }
    }

    /**
     * The stasis volume: a faint sand-glass shell at the radius and a sand ring on the ground under the centre. From
     * inside, only the ring and the far half of the shell show.
     */
    private static void volume(CueKit k, Vec3 center, double radius, StoppedTime.Floor floor, double strength) {
        if (strength <= 0.0D) {
            return;
        }
        if (floor.present()) {
            Vec3 ground = center.add(0.0D, floor.height() + CueKit.GROUND_LIFT, 0.0D);
            k.mesh(SHELL_SLOT, WorldMeshes.disc(SAND_SHELL, ground, Math.max(0.0D, radius - RING_WIDTH), radius).segments(48)
                    .tint(StoppedTime.SAND_TINT).alpha(RING_ALPHA * strength));
        }
        Vec3 viewer = FieldLookCues.viewer(k);
        double reach = radius + 1.0D;
        WorldMeshes.Mesh shell = Shells.sphere(SAND_SHELL, center, radius);
        if (k.followsSelf() || viewer != null && viewer.subtract(center).lengthSquared() < reach * reach) {
            Vec3 away = viewer == null ? Vec3.ZERO : CueKit.flat(center.subtract(viewer));
            if (away.lengthSquared() < 0.09D) {
                away = CueKit.flat(k.look());
            }
            double facing = Math.atan2(-away.z(), away.x());
            shell = shell.sweep(facing - Math.PI * 0.5D, facing + Math.PI * 0.5D)
                    .repeat(Math.max(1, Shells.tiles(radius) / 2)).ends(0.2D, 0.2D);
        }
        k.mesh(SHELL_SLOT + 1, shell.tint(StoppedTime.SAND_TINT).alpha(SHELL_ALPHA * strength));
    }

    private static void stasisCast(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.45, 0.65);
        }
        double t = k.progress();
        k.mesh(0, WorldMeshes.sprite(Shells.texture("star"), k.at(0, 0.12 + 0.27 * t, 0),
                0.11 * (1 - t), 0.46 * (1 - t)).turn(t).tint(0xFFDEF5));
    }

    /** The cut races along the ground from under the thrown shard to each split's foot. */
    static void split(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.break", 0.5, 1.2);
        }
        StoppedTime style = StoppedTime.FROZEN;
        double radius = radius(k);
        StoppedTime.Floor floor = floor(k, style, k.anchor(), radius);
        if (!floor.present()) {
            return;
        }
        double lift = floor.height() + 0.05D;
        for (int i = 0; i < StoppedTime.SPLITS; i++) {
            if (!style.drawn(i * StoppedTime.SECTIONS, floor)) {
                continue;
            }
            Vec3 seam = style.pose(i * StoppedTime.SECTIONS, radius, style.lock(), 0, floor).translation().withY(0.0D);
            Vec3 foot = seam.multiply(2.0D).subtract(seam.normalize().multiply(0.05D * radius));
            Vec3 bend = CueKit.side(foot).multiply(0.15);
            double head = Shells.ease((k.age() + 1 - i % 3) / 3.0);
            Vec3[] path = {foot.multiply(0.04), foot.multiply(0.28).add(bend), foot.multiply(0.45).subtract(bend),
                    foot.multiply(0.79).add(bend), foot};
            for (int j = 0; j < path.length; j++) {
                path[j] = path[j].multiply(head).withY(lift);
            }
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), path, new double[]{0.001, 0.036, 0.09, 0.05, 0.01})
                    .tint(SPLIT_TINT).alpha((1 - k.progress()) * head));
        }
    }

    static void grip(CueKit k) {
        double close = Shells.ease((k.age() + 1) / 4.0);
        for (int i = 0; i < 3; i++) {
            int sign = i == 0 ? -1 : 1;
            double z = 0.22 - 0.19 * i;
            Vec3[] path = {new Vec3(sign * 0.36, 0.02, z), new Vec3(sign * 0.23, 0.16 * close, z),
                    new Vec3(sign * 0.28, 0.26 * close, z), new Vec3(sign * 0.1, (0.52 - 0.1 * i) * close, z)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), path, new double[]{0.02, 0.11, 0.065, 0.002})
                    .tint(StoppedTime.SAND_TINT).alpha(1 - k.progress() * k.progress()));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_cluster.place", 0.25, 1.4);
        }
    }

    /** A point spread evenly through a ball of {@code radius} round the origin. */
    private static Vec3 inside(Random random, double radius) {
        double y = random.nextDouble() * 2.0D - 1.0D;
        double angle = random.nextDouble() * TAU;
        double across = Math.sqrt(Math.max(0.0D, 1.0D - y * y));
        double reach = radius * Math.cbrt(random.nextDouble());
        return new Vec3(Math.cos(angle) * across * reach, y * reach, Math.sin(angle) * across * reach);
    }
}
