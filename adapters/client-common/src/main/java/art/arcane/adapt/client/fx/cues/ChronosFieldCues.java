package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.api.fx.TemporalFragments;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** The bomb arrests flying sand. Stasis catches petals in flight. Frozen Moment splits the air. */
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

    private static void held(CueKit k, StoppedTime style) {
        draw(k::mesh, style, k.anchor(), radius(k), k.age() + 1, 0, 1);
    }

    private static void edge(CueKit k, StoppedTime style) {
        Pulsed frame = pulse(k, style.name());
        if (frame != null) {
            draw(frame, style, k.anchor(), radius(k), frame.age + 1, 0, frame.strength);
        }
    }

    private static void release(CueKit k, StoppedTime style) {
        if (k.at(0)) {
            endPulse(k, style.name());
            if (style == StoppedTime.FROZEN) {
                k.sound("minecraft:block.amethyst_cluster.break", 0.38, 0.75);
            } else {
                k.sound("minecraft:block.amethyst_block.chime", 0.38, 1.25);
            }
        }
        if (style == StoppedTime.FROZEN && k.at(4)) {
            k.sound("minecraft:block.glass.break", 0.21, 1.6);
        }
        draw(k::mesh, style, k.anchor(), radius(k), style.lock(), k.age() + 1, 1 - k.progress() * k.progress());
    }

    private static void draw(BiConsumer<Integer, WorldMeshes.Mesh> show, StoppedTime style, Vec3 center,
                             double radius, double age, double release, double strength) {
        for (int i = 0; i < style.parts(); i++) {
            show.accept(i, WorldMeshes.piece(center, style.shape(i), style.pose(i, radius, age, release))
                    .tint(style.tint(i)).alpha(strength));
        }
        if (style != StoppedTime.STASIS) {
            return;
        }
        // Short curls stop dead with the leading petal. Leave the space between gusts open.
        for (int i = 0; i < style.parts(); i += 3) {
            Vec3[] path = new Vec3[12];
            double[] widths = new double[path.length];
            for (int j = 0; j < path.length; j++) {
                double t = j / 11.0;
                double delay = t * 6.5;
                path[j] = style.drift(i, radius, Math.min(age, style.lock()) - Math.max(0, delay - release),
                        Math.max(0, release - delay)).add(0, 0.14 * Math.sin(5 * t), 0);
                widths[j] = 0.001 + 0.083 * (1 - t) * Shells.ease(age / 4);
            }
            show.accept(style.parts() + i / 3, WorldMeshes.ribbon(MeshArt.BAND, center, path, widths)
                    .tint(0xE8BBFF).alpha(0.83 * strength));
        }
    }

    private static void stasisCast(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.45, 0.65);
        }
        double t = k.progress();
        k.mesh(0, WorldMeshes.sprite(Shells.texture("star"), k.at(0, 0.12 + 0.27 * t, 0),
                0.11 * (1 - t), 0.46 * (1 - t)).turn(t).tint(0xFFDEF5));
    }

    /** The cut races from the thrown shard to each of the five fracture roots. */
    private static void split(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.glass.break", 0.45, 1.4);
        }
        for (int i = 0; i < 5; i++) {
            Vec3 foot = StoppedTime.FROZEN.pose(i * 5, radius(k), 0, 0).translation();
            Vec3 bend = CueKit.side(foot).multiply(0.15);
            double head = Shells.ease((k.age() + 1 - i % 3) / 3.0);
            Vec3[] path = {foot.multiply(0.04), foot.multiply(0.28).add(bend).add(0, 0.12, 0),
                    foot.multiply(0.45).subtract(bend), foot.multiply(0.79).add(bend), foot};
            for (int j = 0; j < path.length; j++) {
                path[j] = path[j].multiply(head).add(0, 0.05, 0);
            }
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), path, new double[]{0.001, 0.036, 0.09, 0.05, 0.01})
                    .tint(0xABF2FF).alpha((1 - k.progress()) * head));
        }
    }

    private static void grip(CueKit k) {
        double close = Shells.ease((k.age() + 1) / 4.0);
        for (int i = 0; i < 3; i++) {
            int sign = i == 0 ? -1 : 1;
            double z = 0.22 - 0.19 * i;
            Vec3[] path = {new Vec3(sign * 0.36, 0.02, z), new Vec3(sign * 0.23, 0.16 * close, z),
                    new Vec3(sign * 0.28, 0.26 * close, z), new Vec3(sign * 0.1, (0.52 - 0.1 * i) * close, z)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), path, new double[]{0.02, 0.11, 0.065, 0.002})
                    .tint(0xD7FFFF).alpha(1 - k.progress() * k.progress()));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.glass.place", 0.18, 1.6);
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
