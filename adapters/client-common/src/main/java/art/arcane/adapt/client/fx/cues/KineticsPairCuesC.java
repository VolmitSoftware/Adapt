package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Architect mutation: Shrapnel Smash, Pillar Launch and Palisade. */
final class KineticsPairCuesC {
    static final int SHRAPNEL_TICKS = 8;
    static final int PILLAR_TICKS = 10;
    static final int PALISADE_TICKS = 10;
    /** Ticks the pillar takes to climb to its top, and the wall to spread from its middle to its ends. */
    private static final double PILLAR_CLIMB = 6.0D;
    private static final Id STONE = Id.minecraft("stone");

    private KineticsPairCuesC() {
    }

    static void register(CueSet cues) {
        cues.cue("shrapnel", SHRAPNEL_TICKS, KineticsPairCuesC::shrapnel);
        cues.cue("pillar_launch", PILLAR_TICKS, KineticsPairCuesC::pillarLaunch);
        cues.cue("palisade", PALISADE_TICKS, KineticsPairCuesC::palisade);
    }

    /**
     * Shrapnel Smash, at the foe the block hits: a chunk of the thrown block tumbles in from the thrower along the
     * line of flight, trailing its own crumbs, and shatters into its break particles on the foe.
     */
    static void shrapnel(CueKit k) {
        Vec3 given = k.vector("direction", k.heading());
        Vec3 aim = given.lengthSquared() > 1.0E-6D ? given.normalize() : k.heading();
        double reach = Math.max(0.5D, k.number("distance", 2.6D));
        Id block = k.id("block", STONE);
        double flown = Math.min(1.0D, (k.age() + 1.0D) / (SHRAPNEL_TICKS - 1.0D));
        Vec3 chunk = k.anchor().subtract(aim.multiply(reach * (1.0D - flown)));
        KineticStrokes.SHARD.draw(k, chunk, aim, 1, SkillMaterial.KINETICS_AIR.packed(), 0);
        k.point(k.block(block), chunk, aim.multiply(-0.05D));
        if (k.at(0) && k.flag("first")) {
            k.sound("minecraft:entity.snowball.throw", 0.5D, 0.6D);
        }
        if (k.at(SHRAPNEL_TICKS - 1)) {
            k.scatter(k.block(block), k.anchor(), 14, 0.25D, 0.12D);
            k.cone(k.block(block), k.anchor(), aim, 60.0D, 6, 0.1D, 0.3D);
            if (k.flag("first")) {
                k.sound("minecraft:block.stone.break", 0.7D, 1.2D);
            }
        }
    }

    /**
     * Pillar Launch at the player's feet: a stone-dust ring kicks out, blocks of the pillar's material stack upward one
     * row after another with their place sound, then the pillar crumbles from the top down with its break sound.
     */
    static void pillarLaunch(CueKit k) {
        int height = Math.max(1, k.integer("height", 4));
        CueKit.Brush block = k.block(k.id("block", STONE));
        if (k.flag("crumble")) {
            int row = height - 1 - (int) Math.min(height - 1, k.age() * height / (double) (PILLAR_TICKS - 1));
            k.scatter(block, k.at(0.0D, row + 0.5D, 0.0D), 8, 0.35D, 0.08D);
            if (k.at(0)) {
                k.sound("minecraft:block.stone.break", 0.6D, 0.9D);
            }
            return;
        }
        int upTo = (int) Math.min(height - 1, Math.floor((k.age() + 1.0D) * height / PILLAR_CLIMB));
        int from = (int) Math.min(height - 1, Math.floor(k.age() * height / PILLAR_CLIMB));
        for (int row = from; row <= upTo; row++) {
            k.scatter(block, k.at(0.0D, row + 0.5D, 0.0D), 6, 0.3D, 0.05D);
        }
        Looks.wave(k, 0, k.at(0.0D, 0.05D, 0.0D), 0.3D, 2.5D, SkillMaterial.KINETICS_IMPACT.packed());
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.9D, 0.8D);
            k.cone(k.brush("poof"), k.at(0.0D, 0.1D, 0.0D), Vec3.UP, 50.0D, 6, 0.05D, 0.15D);
        }
        if (k.at((int) PILLAR_CLIMB)) {
            k.scatter(k.brush("cloud"), k.at(0.0D, height + 0.5D, 0.0D), 6, 0.3D, 0.04D);
        }
    }

    /**
     * Palisade at the middle of the wall: the columns rise outward from the middle, each throwing up its own block's
     * crumbs along the base, with a ground wave under them; on the way down the columns sink and shed break particles.
     */
    static void palisade(CueKit k) {
        Vec3 given = k.vector("direction", k.heading());
        Vec3 along = given.lengthSquared() > 1.0E-6D ? given.normalize() : k.heading();
        Vec3 across = CueKit.side(along);
        int half = Math.max(0, k.integer("width", 3) / 2);
        int height = Math.max(1, k.integer("height", 2));
        CueKit.Brush block = k.block(k.id("block", STONE));
        boolean sinking = k.flag("sink");
        int tick = sinking ? 0 : k.age();
        for (int offset = -half; offset <= half; offset++) {
            int arrives = Math.abs(offset);
            if (sinking) {
                int row = height - 1 - (int) Math.min(height - 1, k.age() * height / (double) (PALISADE_TICKS - 1));
                k.scatter(block, k.at(0.0D, 0.0D, 0.0D).add(across.multiply(offset)).add(0.0D, row, 0.0D), 3, 0.3D, 0.06D);
            } else if (arrives == tick) {
                for (int row = 0; row < height; row++) {
                    k.scatter(block, k.at(0.0D, 0.0D, 0.0D).add(across.multiply(offset)).add(0.0D, row, 0.0D), 5, 0.3D, 0.05D);
                }
            }
        }
        if (!sinking) {
            Looks.wave(k, 0, k.at(0.0D, -0.45D, 0.0D), 0.4D, half + 1.5D, SkillMaterial.KINETICS_IMPACT.packed());
        }
        if (k.at(0)) {
            k.sound(sinking ? "minecraft:block.stone.break" : "minecraft:block.stone.place", sinking ? 0.5D : 0.9D, sinking ? 0.9D : 0.7D);
        }
    }
}
