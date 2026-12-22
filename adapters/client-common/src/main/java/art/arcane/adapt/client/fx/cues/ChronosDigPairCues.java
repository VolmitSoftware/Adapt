package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Chronos pair cues that age the ground: Erosion, Overburden and Weathered Rock. */
final class ChronosDigPairCues {
    static final int EROSION_TICKS = 20;
    static final int OVERBURDEN_TICKS = 20;
    private static final int LIFT = 0;
    private static final int HANG = 1;

    private ChronosDigPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("erosion", EROSION_TICKS, ChronosDigPairCues::erosion);
        cues.cue("overburden", OVERBURDEN_TICKS, ChronosDigPairCues::overburden);
        cues.cue("weathered_rock", 2, ChronosDigPairCues::weatheredRock);
    }

    /**
     * Erosion: a wave of crumbling runs away from the player through the 3 by 3 face, in the ground's own crack bits,
     * with brass sand drifting off the front and one chime per stroke.
     */
    static void erosion(CueKit k) {
        Vec3 axis = k.vector("axis", new Vec3(0.0D, 0.0D, 1.0D));
        int depth = Math.max(1, Math.min(8, k.integer("depth", 2)));
        int ticks = Math.max(1, Math.min(EROSION_TICKS, k.integer("ticks", EROSION_TICKS)));
        Id ground = k.id("block", null);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.8D);
        }
        if (k.age() > ticks || !k.every(2)) {
            return;
        }
        double front = depth * Math.min(1.0D, (k.age() + 1.0D) / ticks);
        Vec3 at = k.anchor().add(axis.multiply(front));
        k.scatter(k.block(ground), at, k.count(6), 0.9D, 0.03D);
        k.scatter(k.dust(SkillMaterial.CHRONOS_SAND, 0.6F), at, k.count(3), 0.7D, 0.01D);
        if (k.every(6)) {
            k.sound("minecraft:block.sand.break", 0.25D, 0.8D);
            k.sound("minecraft:block.gravel.break", 0.2D, 0.9D);
        }
    }

    /**
     * Overburden, anchored on the ground under a clod: the lift throws soil up, the hang keeps a dark ring on the ground
     * and falling dust of the clod's block beneath it, and the drop slams soil out around the ring.
     */
    static void overburden(CueKit k) {
        int phase = k.integer("phase", HANG);
        Id ground = k.id("block", null);
        double hang = Math.max(1.0D, Math.min(6.0D, k.number("hang", 3.0D)));
        double ring = Math.max(0.4D, Math.min(2.0D, k.number("ring", 1.0D)));
        Vec3 floor = k.anchor().add(0.0D, 0.05D, 0.0D);
        if (phase == LIFT) {
            if (k.at(0)) {
                k.cone(k.block(ground), floor, Vec3.UP, 25.0D, k.count(10), 0.15D, 0.3D);
                k.sound("minecraft:block.rooted_dirt.break", 0.6D, 0.9D);
            }
            return;
        }
        if (phase == HANG) {
            if (k.every(4)) {
                k.ring(k.dust(SkillMaterial.EXCAVATION_SOIL, 0.7F), floor, ring, k.count(10), 0.0D, 0.0D);
                k.point(k.block(ground), floor.add(0.0D, hang - 0.1D, 0.0D), new Vec3(0.0D, -0.04D, 0.0D));
            }
            return;
        }
        if (k.at(0)) {
            k.ring(k.block(ground), floor, ring, k.count(14), 0.12D, 0.08D);
            k.scatter(k.dust(SkillMaterial.CHRONOS_SAND, 0.6F), floor.add(0.0D, 0.3D, 0.0D), k.count(4), 0.5D, 0.02D);
            k.sound("minecraft:block.gravel.fall", 0.9D, 0.8D);
            if (k.flag("last")) {
                k.sound("minecraft:block.anvil.land", 0.25D, 0.7D);
            }
        }
    }

    /** Weathered Rock: the broken rock goes up in a puff of grey gravel dust with the gravel break pitched down. */
    static void weatheredRock(CueKit k) {
        if (k.at(0)) {
            k.scatter(k.block(Id.minecraft("gravel")), k.anchor(), k.count(8), 0.35D, 0.03D);
            k.scatter(k.dust(SkillMaterial.EXCAVATION_FLINT, 0.7F), k.anchor(), k.count(4), 0.3D, 0.01D);
            k.sound("minecraft:block.gravel.break", 0.6D, 0.8D);
        }
    }
}
