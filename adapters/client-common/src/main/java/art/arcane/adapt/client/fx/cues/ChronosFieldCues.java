package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;

/**
 * The two Chronos domes. The time bomb is running sand: amber bands pour round its edge in counter-turning rings and a
 * funnel drains into its centre. The stasis bubble is stopped time: violet runes hold its edge and motes hang still.
 */
final class ChronosFieldCues {
    private static final Rgb AMBER = Rgb.of(0xE8B860);
    private static final Rgb AMBER_DUST = Rgb.of(0xD9A441);
    private static final Rgb SAND_PALE = Rgb.of(0xEBD08F);
    private static final Rgb VIOLET = Rgb.of(0xA77BFF);
    private static final Rgb VIOLET_PALE = Rgb.of(0xD9C9FF);
    private static final Id AMETHYST = Id.minecraft("amethyst_cluster");
    /** Ceiling of a held dome's cue; its anchor ends it first. */
    private static final int HELD = 2400;
    private static final int SAND_FADE_IN = 20;
    private static final int COLLAPSE = 10;
    private static final int STASIS_FADE_IN = 16;
    private static final int RUNE_REFRESH = 20;
    private static final double TAU = Math.PI * 2.0D;

    private ChronosFieldCues() {
    }

    static void register(CueSet cues) {
        cues.cue("time_bomb", 12, ChronosFieldCues::timeBomb);
        cues.cue("time_bomb_field", HELD, ChronosFieldCues::timeBombField);
        cues.cue("time_bomb_end", COLLAPSE + 4, ChronosFieldCues::timeBombEnd);
        cues.cue("stasis_cast", 6, ChronosFieldCues::stasisCast);
        cues.cue("stasis_bubble", HELD, ChronosFieldCues::stasisBubble);
        cues.cue("stasis_end", 8, ChronosFieldCues::stasisEnd);
    }

    /** The bomb breaks: sand thrown out to the dome's edge and a widening ring of amber ticks under it. */
    private static void timeBomb(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 0.8D));
        Vec3 center = k.anchor();
        if (k.at(0)) {
            k.ring(k.brush(ChronosArt.SAND), center, 0.3D, Math.min(28, 8 + (int) Math.round(radius * 3.0D)),
                    radius / 13.0D, 0.12D);
            k.sound("minecraft:entity.splash_potion.break", 0.4D, 0.8D);
            k.sound("minecraft:block.sand.break", 0.6D, 0.7D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.note_block.hat", 0.35D, 1.6D);
        }
        if (k.age() < 7) {
            double reach = radius * (k.age() + 1.0D) / 7.0D;
            int points = Math.min(24, 8 + (int) Math.round(radius * 1.5D));
            k.ring(k.dust(k.age() % 2 == 0 ? AMBER_DUST : SAND_PALE, 1.2F), center, reach, points, 0.0D, 0.0D);
            if (k.at(6)) {
                k.ring(amber(k), center, reach, Math.min(12, 4 + (int) Math.round(radius)), 0.0D, 0.0D);
            }
        }
    }

    /**
     * The held time bomb dome: two bands of sand pour round its edge, the equator one way and the upper one the other,
     * each head leaving a ribbon of sand that hangs a moment and dropping loose grains, with a clock tick riding a few
     * heads; a funnel of sand turns down into the centre and a thin stream runs out under it; a few amber motes drift
     * inside. A clock ticks and tocks while it holds.
     */
    private static void timeBombField(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 6.0D));
        int age = k.age();
        double fade = Math.min(1.0D, (age + 1.0D) / SAND_FADE_IN);
        Vec3 center = k.anchor();
        CueKit.Brush sand = k.brush(ChronosArt.SAND);
        CueKit.Brush tick = amber(k);
        CueKit.Brush grain = k.dust(age % 2 == 0 ? AMBER_DUST : SAND_PALE, 1.1F);
        double upper = radius * 0.5D;
        sandBand(k, grain, age % 2 == 0 ? sand : null, age % 6 == 0 ? tick : null, center, radius * 0.97D, 0.0D, 5,
                age * 0.03D, 1.0D, fade);
        sandBand(k, grain, age % 2 == 1 ? sand : null, age % 6 == 3 ? tick : null, center,
                Math.sqrt(radius * radius - upper * upper) * 0.97D, upper, 4, Math.PI / 4.0D - age * 0.04D, -1.0D, fade);
        double mouth = Math.min(radius * 0.35D, 2.2D);
        int funnel = k.count(3, fade);
        for (int step = 0; step < funnel; step++) {
            double depth = (step + k.random().nextDouble()) / 3.0D;
            double angle = age * 0.3D + depth * TAU * 1.5D + step * 2.1D;
            double ring = mouth * depth;
            k.point(grain, center.add(Math.cos(angle) * ring, 2.2D * depth, Math.sin(angle) * ring), Vec3.ZERO);
        }
        if (age % 2 == 1 && fade >= 0.5D) {
            k.point(sand, center.add(k.gauss(0.03D), -0.1D, k.gauss(0.03D)), new Vec3(0.0D, -0.05D, 0.0D));
        }
        if (age % 4 == 0) {
            k.point(tick, center, Vec3.ZERO);
        }
        if (age % 3 == 0 && k.random().nextDouble() < fade) {
            Vec3 at = inside(k.random(), radius * 0.8D);
            k.point(k.dust(AMBER_DUST, 0.6F), center.add(at.x(), Math.max(-0.8D, at.y()), at.z()),
                    new Vec3(0.0D, 0.004D, 0.0D));
        }
        if (age > 0 && age % 10 == 0) {
            k.sound("minecraft:block.note_block.hat", 0.25D, (age / 10) % 2 == 0 ? 1.7D : 1.3D);
        }
    }

    /**
     * One band of {@code heads} pour points turning at {@code phase}, {@code turn} the way they travel: each head lays
     * a grain of sand dust that lingers as its trail, and when given, drops a falling grain and shows a clock tick.
     */
    private static void sandBand(CueKit k, CueKit.Brush grain, CueKit.Brush sand, CueKit.Brush tick, Vec3 center,
                                 double ring, double height, int heads, double phase, double turn, double fade) {
        int shown = k.count(heads, fade);
        for (int head = 0; head < shown; head++) {
            double angle = phase + TAU * head / heads;
            Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 along = new Vec3(-spoke.z(), 0.0D, spoke.x()).multiply(turn);
            Vec3 at = center.add(spoke.multiply(ring)).add(0.0D, height, 0.0D);
            k.point(grain, at, Vec3.ZERO);
            if (sand != null) {
                k.point(sand, at, along.multiply(0.05D).add(spoke.multiply(-0.01D)));
            }
            if (tick != null) {
                k.point(tick, at, Vec3.ZERO);
            }
        }
    }

    /** The dome runs out: its sand draws in from the edge to the centre, then bursts out with the last tick. */
    private static void timeBombEnd(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 6.0D));
        Vec3 center = k.anchor();
        int age = k.age();
        if (age < COLLAPSE) {
            double ring = radius * (1.0D - 0.85D * age / COLLAPSE);
            int points = Math.min(16, 6 + (int) Math.round(radius));
            k.ring(k.brush(ChronosArt.SAND), center, ring, points, -radius / 40.0D, 0.02D);
            k.ring(k.dust(age % 2 == 0 ? AMBER_DUST : SAND_PALE, 1.1F), center.add(0.0D, radius * 0.3D, 0.0D),
                    ring * 0.9D, points, 0.0D, 0.0D);
            if (age % 3 == 0) {
                k.sound("minecraft:block.note_block.hat", 0.3D, 1.5D + age * 0.05D);
            }
        }
        if (k.at(COLLAPSE)) {
            k.sphere(k.brush(ChronosArt.SAND), center, 0.3D, 30, 0.2D, false);
            k.sphere(k.dust(SAND_PALE, 1.3F), center, radius * 0.25D, 24, 0.0D, false);
            k.ring(amber(k), center, 0.6D, 8, 0.0D, 0.0D);
            k.sound("minecraft:block.sand.break", 0.9D, 0.6D);
            k.sound("minecraft:block.note_block.chime", 0.5D, 0.5D);
        }
    }

    /** The shard shatters at the centre and a rune line is drawn round the bubble's edge in one sweep. */
    private static void stasisCast(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        Vec3 center = k.anchor();
        if (k.at(0)) {
            k.scatter(k.block(AMETHYST), center, 12, 0.2D, 0.12D);
            k.sound("minecraft:block.amethyst_cluster.break", 0.7D, 1.2D);
            k.sound("minecraft:block.respawn_anchor.deplete", 0.4D, 0.7D);
        }
        int points = runePoints(radius);
        int from = points * k.age() / 6;
        int until = points * (k.age() + 1) / 6;
        CueKit.Brush rune = rune(k);
        for (int point = from; point < until; point++) {
            double angle = TAU * point / points;
            k.point(rune, center.add(Math.cos(angle) * radius * 0.97D, 0.0D, Math.sin(angle) * radius * 0.97D), Vec3.ZERO);
        }
    }

    /**
     * The held stasis bubble: nothing in it turns. Two rune rings hold its edge and creep a few degrees per refresh;
     * violet motes and pale glints hang at fixed points inside, appearing over the first second; a low chime hums.
     */
    private static void stasisBubble(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        int age = k.age();
        Vec3 center = k.anchor();
        if (age >= 10 && (age - 10) % RUNE_REFRESH == 0) {
            int points = runePoints(radius);
            double creep = Math.toRadians(3.0D * (age - 10) / RUNE_REFRESH);
            CueKit.Brush rune = rune(k);
            runeRing(k, rune, center, radius * 0.97D, 0.0D, k.count(points), creep);
            double upper = radius * 0.6D;
            runeRing(k, rune, center, Math.sqrt(radius * radius - upper * upper) * 0.97D, upper,
                    k.count(Math.max(6, points * 3 / 5)), -creep);
        }
        double fade = Math.min(1.0D, (age + 1.0D) / STASIS_FADE_IN);
        int motes = Math.max(8, Math.min(24, (int) Math.round(radius * 3.0D)));
        int shown = (int) Math.ceil(motes * fade);
        Random place = new Random(Double.doubleToLongBits(center.x() * 31.0D + center.y() * 17.0D + center.z()));
        CueKit.Brush mote = k.dust(VIOLET, 1.4F);
        CueKit.Brush glint = k.brush(ChronosArt.TICK, "minecraft:end_rod").tint(VIOLET_PALE);
        for (int index = 0; index < motes; index++) {
            Vec3 at = inside(place, radius * 0.85D);
            if (index >= shown) {
                continue;
            }
            Vec3 spot = center.add(at.x(), Math.max(-0.5D, at.y()), at.z());
            if ((age + index) % 8 == 0) {
                k.point(mote, spot, Vec3.ZERO);
            }
            if (index % 3 == 0 && (age + index) % 10 == 0) {
                k.point(glint, spot, Vec3.ZERO);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 0.5D);
        }
        if (age > 0 && age % 40 == 0) {
            k.sound("minecraft:block.amethyst_block.chime", 0.25D, 0.5D);
        }
    }

    /** The bubble lets go: the rune ring breaks into amethyst shards that fall from its edge, with a glass crack. */
    private static void stasisEnd(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        Vec3 center = k.anchor();
        if (k.at(0)) {
            CueKit.Brush shard = k.block(AMETHYST);
            int points = Math.min(12, runePoints(radius) / 2);
            for (int point = 0; point < points; point++) {
                double angle = TAU * point / points;
                k.scatter(shard, center.add(Math.cos(angle) * radius, 0.0D, Math.sin(angle) * radius), 4, 0.15D, 0.08D);
            }
            k.scatter(shard, center, 10, radius * 0.4D, 0.05D);
            k.sphere(k.dust(VIOLET_PALE, 1.4F), center, radius * 0.9D, 20, 0.0D, true);
            k.sound("minecraft:block.amethyst_cluster.break", 0.7D, 0.9D);
            k.sound("minecraft:block.glass.break", 0.4D, 1.3D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.amethyst_block.break", 0.4D, 0.7D);
        }
    }

    private static void runeRing(CueKit k, CueKit.Brush rune, Vec3 center, double ring, double height, int points,
                                 double phase) {
        for (int point = 0; point < points; point++) {
            double angle = phase + TAU * point / points;
            k.point(rune, center.add(Math.cos(angle) * ring, height, Math.sin(angle) * ring), Vec3.ZERO);
        }
    }

    private static int runePoints(double radius) {
        return Math.max(12, Math.min(40, (int) Math.round(TAU * radius / 1.2D)));
    }

    private static CueKit.Brush amber(CueKit k) {
        return k.brush(ChronosArt.TICK, "minecraft:wax_on").tint(AMBER);
    }

    private static CueKit.Brush rune(CueKit k) {
        return k.brush(ChronosArt.RUNE, "minecraft:enchant").tint(VIOLET);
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
