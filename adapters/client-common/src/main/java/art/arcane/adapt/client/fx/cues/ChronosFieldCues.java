package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * The two Chronos domes, each a textured shell. The time bomb is running sand: two shells of sand streams turn against
 * each other over a clock dial whose hands sweep the ground. The stasis bubble is stopped time: a still shell of amethyst
 * facets with a slow glint.
 */
final class ChronosFieldCues {
    private static final Rgb AMBER_DUST = Rgb.of(0xD9A441);
    private static final Rgb VIOLET = Rgb.of(0xA77BFF);
    private static final Id AMETHYST = Id.minecraft("amethyst_cluster");
    private static final Id SAND_SHELL = Shells.texture("time_sand");
    private static final Id DIAL = Shells.texture("time_dial");
    private static final Id HAND = Shells.texture("time_hand");
    private static final Id CRYSTAL_SHELL = Shells.texture("stasis_shell");
    private static final Id CRYSTAL_GLINT = Shells.texture("stasis_glint");
    /** Ceiling of a held dome's cue; its anchor ends it first. */
    private static final int HELD = 2400;
    private static final int SAND_FADE_IN = 20;
    private static final int COLLAPSE = 10;
    private static final int STASIS_FADE_IN = 16;
    private static final int STASIS_FADE_OUT = 12;
    private static final double TAU = Math.PI * 2.0D;
    private static final Vec3 INNER_LEAN = new Vec3(0.22D, 1.0D, 0.12D);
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
        cues.cue("stasis_cast", 6, ChronosFieldCues::stasisCast);
        cues.cue("stasis_bubble", HELD, ChronosFieldCues::stasisBubble);
        cues.cue("stasis_end", STASIS_FADE_OUT, ChronosFieldCues::stasisEnd);
        cues.cue("field_lattice", PULSE_TICKS, ChronosFieldCues::fieldPulse);
        cues.cue("stasis_shell", PULSE_TICKS, ChronosFieldCues::stasisPulse);
    }

    /** The bomb breaks: a little sand thrown out along the ground. */
    private static void timeBomb(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 0.8D));
        if (k.at(0)) {
            ChronosArt.sandRing(k, k.anchor(), 0.3D, radius / 10.0D);
            k.sound("minecraft:entity.splash_potion.break", 0.4D, 0.8D);
            k.sound("minecraft:block.sand.break", 0.6D, 0.7D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.note_block.hat", 0.35D, 1.6D);
        }
    }

    /**
     * The held time bomb dome: an outer shell of sand strata turns one way and sinks, a leaning inner one turns the other, over a dial on
     * the ground whose two hands sweep at different rates. A few amber motes drift inside and a clock ticks and tocks.
     */
    private static void timeBombField(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 6.0D));
        int age = k.age();
        double fade = Shells.ease((age + 1.0D) / SAND_FADE_IN);
        Vec3 center = k.anchor();
        sandShells(k, center, radius * (0.6D + 0.4D * fade), radius, age, fade);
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

    private static void sandShells(CueKit k, Vec3 center, double radius, double full, int age, double strength) {
        sandShells(k::mesh, center, radius, full, age, strength);
    }

    private static void sandShells(BiConsumer<Integer, WorldMeshes.Mesh> show, Vec3 center, double radius, double full,
                                   double age, double strength) {
        show.accept(0, Shells.sphere(SAND_SHELL, center, radius, full).scroll(age * 0.014D, -age * 0.0025D).alpha(0.95D * strength));
        show.accept(1, Shells.sphere(SAND_SHELL, center, radius * 0.93D, full).axis(INNER_LEAN).scroll(-age * 0.009D, 0.37D)
                .alpha(0.6D * strength));
        Vec3 floor = center.add(0.0D, 0.06D, 0.0D);
        show.accept(2, WorldMeshes.disc(DIAL, floor, radius * 0.8D, radius * 0.98D).segments(48).repeat(12.0D).alpha(strength));
        show.accept(3, WorldMeshes.disc(HAND, floor, radius * 0.08D, radius * 0.78D).segments(128).turn(age * TAU / 60.0D)
                .alpha(strength));
        show.accept(4, WorldMeshes.disc(HAND, floor, radius * 0.08D, radius * 0.5D).segments(128).turn(age * TAU / 720.0D + 2.0D)
                .alpha(strength));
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
        sandShells(held, k.anchor(), radius * (0.6D + 0.4D * fade), radius, held.age, fade * held.strength);
    }

    /** As {@link #fieldPulse}, for a stasis bubble's shell. */
    private static void stasisPulse(CueKit k) {
        Pulsed held = pulse(k, "stasis");
        if (held == null) {
            return;
        }
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        double fade = Shells.ease((held.age + 1.0D) / STASIS_FADE_IN);
        crystalShell(held, k.anchor(), radius * (0.35D + 0.65D * fade), radius, held.age, fade * held.strength);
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

    /** The dome runs out: its shells and dial draw in to the centre and fade, then the last sand bursts out. */
    private static void timeBombEnd(CueKit k) {
        if (k.at(0)) {
            endPulse(k, "sand");
        }
        double radius = Math.max(1.0D, k.number("radius", 6.0D));
        Vec3 center = k.anchor();
        int age = k.age();
        if (age < COLLAPSE) {
            double left = 1.0D - Shells.ease((age + 1.0D) / COLLAPSE);
            sandShells(k, center, radius * (0.15D + 0.85D * left), radius, HELD + age * 4, Math.min(1.0D, left * 1.6D));
            if (age % 3 == 0) {
                k.sound("minecraft:block.note_block.hat", 0.3D, 1.5D + age * 0.05D);
            }
        }
        if (k.at(COLLAPSE)) {
            ChronosArt.sandPop(k, center, 0.3D, 1.6D);
            k.sound("minecraft:block.sand.break", 0.9D, 0.6D);
            ChronosArt.chime(k, 0.5D, 0.5D);
        }
    }

    /** The shard shatters at the centre. */
    private static void stasisCast(CueKit k) {
        if (k.at(0)) {
            k.scatter(k.block(AMETHYST), k.anchor(), 12, 0.2D, 0.12D);
            k.sound("minecraft:block.amethyst_cluster.break", 0.7D, 1.2D);
            k.sound("minecraft:block.respawn_anchor.deplete", 0.4D, 0.7D);
        }
    }

    /**
     * The held stasis bubble: nothing in it turns. A shell of amethyst facets grows out from the shard and stands still,
     * a layer of glints breathing over it; a few violet motes hang at fixed points inside and a low chime hums.
     */
    private static void stasisBubble(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        int age = k.age();
        Vec3 center = k.anchor();
        double fade = Shells.ease((age + 1.0D) / STASIS_FADE_IN);
        crystalShell(k, center, radius * (0.35D + 0.65D * fade), radius, age, fade);
        int motes = Math.max(4, Math.min(10, (int) Math.round(radius * 1.5D)));
        Random place = new Random(Double.doubleToLongBits(center.x() * 31.0D + center.y() * 17.0D + center.z()));
        CueKit.Brush mote = k.dust(VIOLET, 1.0F);
        for (int index = 0; index < motes; index++) {
            Vec3 at = inside(place, radius * 0.8D);
            if (fade >= 1.0D && (age + index * 5) % 20 == 0) {
                k.point(mote, center.add(at.x(), Math.max(-0.5D, at.y()), at.z()), Vec3.ZERO);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 0.5D);
            ChronosArt.chime(k, 0.35D, 1.2D);
        }
        if (age > 0 && age % 40 == 0) {
            k.sound("minecraft:block.amethyst_block.chime", 0.25D, 0.5D);
        }
        ChronosArt.clock(k, 20, 0.22D);
    }

    private static void crystalShell(CueKit k, Vec3 center, double radius, double full, int age, double strength) {
        crystalShell(k::mesh, center, radius, full, age, strength);
    }

    private static void crystalShell(BiConsumer<Integer, WorldMeshes.Mesh> show, Vec3 center, double radius, double full,
                                     double age, double strength) {
        show.accept(0, Shells.sphere(CRYSTAL_SHELL, center, radius, full).alpha(0.85D * strength));
        show.accept(1, Shells.sphere(CRYSTAL_GLINT, center, radius * 1.005D, full).scroll(age * 0.0006D, age * 0.0004D)
                .alpha(strength * (0.65D + 0.3D * Math.sin(age * 0.06D))));
    }

    /** The bubble lets go: its shell swells a little and fades while amethyst shards fall from its edge, with a glass crack. */
    private static void stasisEnd(CueKit k) {
        if (k.at(0)) {
            endPulse(k, "stasis");
        }
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        Vec3 center = k.anchor();
        double gone = Shells.ease((k.age() + 1.0D) / STASIS_FADE_OUT);
        crystalShell(k, center, radius * (1.0D + 0.05D * gone), radius, HELD + k.age(), 1.0D - gone);
        if (k.at(0)) {
            CueKit.Brush shard = k.block(AMETHYST);
            int points = Math.max(4, Math.min(8, (int) Math.round(radius * 1.5D)));
            for (int point = 0; point < points; point++) {
                double angle = TAU * point / points;
                k.scatter(shard, center.add(Math.cos(angle) * radius, 0.0D, Math.sin(angle) * radius), 3, 0.15D, 0.08D);
            }
            k.sound("minecraft:block.amethyst_cluster.break", 0.7D, 0.9D);
            k.sound("minecraft:block.glass.break", 0.4D, 1.3D);
            ChronosArt.chime(k, 0.35D, 0.7D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.amethyst_block.break", 0.4D, 0.7D);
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
