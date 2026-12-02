package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Chronos's secondary cues: recall shards, tree growth, field and stasis edges, and the night slept through. */
final class ChronosHitCues {
    private static final Rgb BRASS = Rgb.of(0xE2C478);
    private static final Rgb GLASS = Rgb.of(0xDDEEFF);
    private static final Rgb FROST = Rgb.of(0x78C8FF);

    private ChronosHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("recall_shards", 1, ChronosHitCues::recallShards);
        cues.cue("tree_flourish", 1, ChronosHitCues::treeFlourish);
        cues.cue("field_lattice", 1, ChronosHitCues::fieldLattice);
        cues.cue("stasis_shell", 1, ChronosHitCues::stasisShell);
        cues.cue("sleep_dawn", 16, ChronosHitCues::sleepDawn);
    }

    /** The recall's clock face cracks: its twelve hour marks fly off the chest with the glass break. */
    private static void recallShards(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        CueKit.Brush tick = k.brush(ChronosArt.TICK, "minecraft:end_rod").tint(BRASS);
        for (int hour = 0; hour < 12; hour += 2) {
            double angle = Math.PI * 2.0D * hour / 12.0D;
            Vec3 spoke = new Vec3(Math.cos(angle), Math.sin(angle) * 0.6D, Math.sin(angle) * 0.25D);
            k.point(tick, chest.add(spoke.multiply(0.55D)), spoke.multiply(0.06D));
        }
        k.sound("minecraft:block.glass.break", 0.4D, 1.6D);
    }

    /** A sapling given time grows on the spot; the chime marks it. */
    private static void treeFlourish(CueKit k) {
        k.sound("minecraft:block.azalea_leaves.place", 0.7D, 0.8D);
        k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.4D);
    }

    /** A refresh of a held field's edge: one level ring at its radius. */
    private static void fieldLattice(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        k.ring(k.brush(ChronosArt.RING, "minecraft:end_rod").tint(GLASS), k.anchor(), radius, 12, 0.0D, 0.0D);
    }

    /** A refresh of a live stasis bubble's edge: one frost ring at its equator. */
    private static void stasisShell(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        k.ring(k.brush(ChronosArt.RING, "minecraft:end_rod").tint(FROST), k.anchor(), radius, 12, 0.0D, 0.0D);
    }

    /** A night slept through: a rising chime, then a brighter one. */
    private static void sleepDawn(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.1D);
        }
        if (k.at(15)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.6D);
        }
    }
}
