package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Golemancy's pair abilities: strands between two things, golem dodges, catches, mends and drops. */
final class GolemancyPairCues {
    private static final Rgb SHIELD = Rgb.of(0x7FD6FF);
    private static final Rgb GOLD = Rgb.of(0xFFD86A);
    private static final Rgb GRIT = Rgb.of(0xB4AA98);
    private static final Rgb STONE = Rgb.of(0x8C8C8C);
    private static final Vec3 DOWN = new Vec3(0.0D, -1.0D, 0.0D);
    private static final int TETHER_RUN = 9;
    private static final double RESTING = 1.0E-4D;

    private GolemancyPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("climb_catch", 1, GolemancyPairCues::climbCatch);
        cues.cue("formation_block", 1, GolemancyPairCues::formationBlock);
        cues.cue("medic", 9, GolemancyPairCues::medic);
        cues.cue("moss_mend", 12, GolemancyPairCues::mossMend);
        cues.cue("skid", 6, GolemancyPairCues::skid);
        cues.cue("spark_trail", 20, GolemancyPairCues::sparkTrail);
        cues.cue("stone_draw", 16, GolemancyPairCues::stoneDraw);
        cues.cue("tether", TETHER_RUN + 2, GolemancyPairCues::tether);
        cues.cue("trophy_glint", 12, GolemancyPairCues::trophyGlint);
    }

    /**
     * One tick of a strand that runs from {@code from} to {@code to} over {@code run} ticks: this tick's stretch of
     * {@code core} is laid behind a single {@code bead} at the running end. The strand bows up by {@code bow} blocks at
     * its middle, or hangs when the bow is negative.
     */
    static void strand(CueKit k, CueKit.Brush core, CueKit.Brush bead, Vec3 from, Vec3 to, int run, double bow) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 1.0E-3D || k.age() >= run) {
            return;
        }
        double tail = CueMotifs.easeOut((double) k.age() / run);
        double head = CueMotifs.easeOut((k.age() + 1.0D) / run);
        Vec3 push = span.multiply(0.04D / length);
        int steps = k.count(Math.max(1, Math.min(14, (int) Math.ceil((head - tail) * length / 0.18D))));
        for (int i = 0; i < steps; i++) {
            double t = tail + (head - tail) * (i + 1.0D) / (steps + 1.0D);
            k.point(core, from.add(span.multiply(t)).add(0.0D, bow * Math.sin(Math.PI * t), 0.0D), push);
        }
        k.point(bead, from.add(span.multiply(head)).add(0.0D, bow * Math.sin(Math.PI * head), 0.0D), push);
    }

    /** The golem's hands bite into the climb: a grip mark at each hand on the surface ahead and grit falling from both. */
    private static void climbCatch(CueKit k) {
        Vec3 ahead = k.heading();
        Vec3 across = CueKit.side(ahead).multiply(0.28D);
        Vec3 chest = k.at(0, 0.75D, 0).add(ahead.multiply(0.35D));
        for (int hand = -1; hand <= 1; hand += 2) {
            Vec3 grip = chest.add(across.multiply(hand));
            k.point(k.brush("adapt:scuff").tint(GRIT), grip, Vec3.ZERO);
            k.cone(k.brush("adapt:dirt_clod", "minecraft:composter").tint(GRIT), grip, DOWN, 20.0D, 2, 0.02D, 0.06D);
        }
        k.sound("minecraft:block.ladder.step", 0.6D, 0.9D);
    }

    /** The shot breaks on the golem's guard: a ring snaps open ahead of the owner, cracked through by a star of glints, and steel sparks fly back. */
    private static void formationBlock(CueKit k) {
        Vec3 ahead = k.heading();
        Vec3 point = k.anchor().add(ahead.multiply(0.95D));
        k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack").tint(SHIELD), point, Vec3.ZERO);
        CueMotifs.star(k, k.brush("adapt:ore_glint", "minecraft:wax_off").tint(SHIELD), point, ahead, 6, 0.6D, 3);
        k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), point, ahead.multiply(-1.0D), 55.0D, 6, 0.1D, 0.24D);
        k.sound("minecraft:item.shield.block", 0.6D, 0.9D);
    }

    /** The thrown bottle breaks on the body: slivers of glass fly, the draught bursts out in a crown and its vapour winds up. */
    private static void medic(CueKit k) {
        CueKit.Brush draught = k.brush("adapt:spring", "minecraft:splash");
        if (k.at(0)) {
            k.cone(k.brush("adapt:frost_splinter", "minecraft:crit"), k.anchor(), Vec3.UP, 65.0D, 7, 0.1D, 0.24D);
            k.ring(draught, k.at(0, -0.2D, 0), 0.2D, 14, 0.14D, 0.06D);
            k.ring(draught, k.at(0, -0.5D, 0), 0.35D, 10, 0.07D, 0.02D);
            k.sound("minecraft:entity.splash_potion.break", 0.5D, 1.1D);
        }
        if (k.age() >= 2 && k.every(2)) {
            k.spiral(draught, k.at(0, -0.8D, 0), Vec3.UP, 0.45D, 1.1D, 0.75D, k.age() < 6 ? 5 : 3, k.age() * 50.0D, 0.03D, 0.0D);
        }
    }

    /** Shoots wind up the frame from the ground it stands on, and a few leaves shake loose near the top. */
    private static void mossMend(CueKit k) {
        double height = k.number("height", 1.0D);
        if (k.every(3)) {
            k.spiral(k.brush("adapt:sprout", "minecraft:happy_villager"), k.anchor(), Vec3.UP, 0.45D, height * 0.7D, 0.6D, 4,
                    k.age() * 45.0D, 0.02D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.moss.place", 0.5D, 1.3D);
        }
        if (k.at(9)) {
            k.cone(k.brush("adapt:leaf_fall", "minecraft:composter"), k.at(0, height * 0.8D, 0), Vec3.UP, 60.0D, 3, 0.03D, 0.08D);
        }
    }

    /** The golem slides aside: two skid marks run out under its feet and dirt sprays off the foot that pushed. */
    private static void skid(CueKit k) {
        Vec3 slide = CueKit.flat(k.vector("direction", k.heading()));
        Vec3 along = slide.lengthSquared() < 1.0E-6D ? k.heading() : slide.normalize();
        Vec3 across = CueKit.side(along).multiply(0.22D);
        Vec3 feet = k.at(0, 0.03D, 0).add(along.multiply(0.22D * k.age()));
        k.point(k.brush("adapt:scuff").tint(GRIT), feet.add(across), Vec3.ZERO);
        k.point(k.brush("adapt:scuff").tint(GRIT), feet.subtract(across), Vec3.ZERO);
        if (k.at(0)) {
            k.cone(k.brush("adapt:dirt_clod", "minecraft:composter").tint(GRIT), k.at(0, 0.1D, 0), along.multiply(-1.0D).add(0.0D, 0.5D, 0.0D), 35.0D, 4,
                    0.1D, 0.2D);
            k.sound("minecraft:entity.iron_golem.step", 0.5D, 1.6D);
        }
    }

    /** The fireball the guardian struck back sheds forge sparks behind it, with an ember now and then. */
    private static void sparkTrail(CueKit k) {
        if (k.motion().lengthSquared() < RESTING) {
            return;
        }
        Vec3 back = k.motion().multiply(-0.25D);
        int sparks = k.count(2, k.envelope(4, 0));
        for (int i = 0; i < sparks; i++) {
            k.point(k.brush("adapt:forge_spark", "minecraft:crit"), k.anchor().add(k.gauss(0.12D), k.gauss(0.12D), k.gauss(0.12D)),
                    back.add(k.gauss(0.03D), 0.02D + k.gauss(0.02D), k.gauss(0.03D)));
        }
        if (k.every(3)) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame"), k.anchor(), back.multiply(0.5D));
        }
    }

    /** Stone chips lift off the ground round the golem and wind in onto its frame, which sets with a ring of dust. */
    private static void stoneDraw(CueKit k) {
        if (k.age() < 12 && k.every(2)) {
            k.spiral(k.brush("adapt:rock_chip", "minecraft:white_ash").tint(STONE), k.at(0, 0.05D, 0), Vec3.UP, 1.25D - 0.08D * k.age(), 1.1D, 0.75D, 5,
                    k.age() * 37.0D, 0.04D, -0.09D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.stone.hit", 0.4D, 1.2D);
        }
        if (k.at(12)) {
            k.ring(k.brush("adapt:dustwave").tint(STONE), k.at(0, 0.5D, 0), 0.45D, 6, 0.0D, 0.0D);
            k.sound("minecraft:block.stone.place", 0.6D, 0.7D);
        }
    }

    /** A hanging thread runs from the anchor to the far thing, where the pair's own mote bursts as it arrives. */
    private static void tether(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = k.at(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        CueKit.Brush bead = k.brush(k.id("particle", Id.adapt("animus")), Id.minecraft("end_rod"));
        CueKit.Brush thread = k.brush("adapt:thread", "minecraft:end_rod");
        strand(k, thread, thread, from, to, TETHER_RUN, -Math.min(0.4D, 0.06D * to.subtract(from).length()));
        if (k.at(TETHER_RUN)) {
            k.disc(bead, to, to.subtract(from), 0.22D, 5, 0.03D, 0.0D);
        }
    }

    /** A gold glint winks over the kill, widens once and thins out as the trophy drops. */
    private static void trophyGlint(CueKit k) {
        CueKit.Brush glint = k.brush("adapt:ore_glint", "minecraft:wax_off").tint(GOLD);
        if (k.at(0)) {
            k.point(glint, k.at(0, 0.35D, 0), Vec3.ZERO);
            k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.9D);
        }
        if (k.at(3)) {
            k.ring(glint, k.at(0, 0.35D, 0), 0.28D, 5, 0.0D, 0.0D);
        }
        if (k.at(7)) {
            k.ring(glint, k.at(0, 0.5D, 0), 0.4D, 4, 0.0D, 0.0D);
        }
        if (k.at(11)) {
            k.point(glint, k.at(0, 0.7D, 0), Vec3.ZERO);
        }
    }
}
