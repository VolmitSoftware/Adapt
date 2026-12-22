package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Ranged's cues for the abilities of the Excavation pair. */
final class RangedPairCuesE {
    private static final int DIG_TICKS = 12;
    private static final int SLEEP_TICKS = 12;
    private static final int MARK_TICKS = 46;
    private static final int ERUPT_TICKS = 14;
    private static final int BURST_TICKS = 12;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final int SOIL = SkillMaterial.EXCAVATION_SOIL.packed();
    private static final int CRACK = SkillMaterial.EXCAVATION_FLINT.packed();
    private static final double[][] CRACKS = {{0.28D, 0.06D}, {-0.22D, 0.14D}, {0.1D, -0.27D}, {-0.12D, -0.2D}};

    private RangedPairCuesE() {
    }

    static void register(CueSet cues) {
        cues.cue("digging_shot", DIG_TICKS, RangedPairCuesE::diggingShot);
        cues.cue("sleeper_shot", SLEEP_TICKS, RangedPairCuesE::sleeperShot);
        cues.cue("sleeper_mark", MARK_TICKS, RangedPairCuesE::sleeperMark);
        cues.cue("sleeper_erupt", ERUPT_TICKS, RangedPairCuesE::sleeperErupt);
        cues.cue("clod_burst", BURST_TICKS, RangedPairCuesE::clodBurst);
    }

    /**
     * Digging Shot: a soil-coloured outline of the 3 by 3 patch lies on the struck face and fades, crumbs of the dug
     * block and a puff of soil dust lift off every cell, with the gravel break and a shovel scrape.
     */
    static void diggingShot(CueKit k) {
        Vec3 normal = GearMeshes.unit(k.vector("normal", Vec3.UP), Vec3.UP);
        Vec3 centre = k.anchor();
        TradeArt.blueprint(k, 0, centre.add(normal.multiply(0.51D)), normal, 1.5D, k.envelope(3, 6), SOIL);
        if (k.at(0)) {
            Vec3 across = CueKit.side(normal);
            Vec3 down = normal.cross(across).normalize();
            Id block = k.id("block", DIRT);
            for (int a = -1; a <= 1; a++) {
                for (int b = -1; b <= 1; b++) {
                    Vec3 cell = centre.add(across.multiply(a)).add(down.multiply(b)).add(normal.multiply(0.5D));
                    k.scatter(k.block(block), cell, 2, 0.25D, 0.04D);
                }
            }
            k.scatter(k.dust(SkillMaterial.EXCAVATION_SOIL, 0.6F), centre.add(normal.multiply(0.6D)), 6, 0.9D, 0.02D);
            k.sound("minecraft:block.gravel.break", 0.7D, 0.9D);
        }
        if (k.at(4)) {
            k.sound("minecraft:item.shovel.flatten", 0.6D, 1.2D);
        }
    }

    /**
     * Sleeper Shot arming: the arrow sinks shaft first into the ground with the gravel step and a spill of the block's
     * crumbs; the crack that stays comes from the mark cue.
     */
    static void sleeperShot(CueKit k) {
        Vec3 top = k.anchor();
        if (k.at(0)) {
            k.scatter(k.block(k.id("block", DIRT)), top, 5, 0.2D, 0.04D);
            k.sound("minecraft:block.gravel.step", 0.6D, 0.8D);
        }
        double sunk = Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
        double fade = 1.0D - k.age() / (double) SLEEP_TICKS;
        Vec3 nock = top.add(0.0D, 0.7D * (1.0D - sunk), 0.0D);
        GearMeshes.strand(k, 0, GearMeshes.STRAND, RangedArt.FLETCHING, nock, nock.add(0.0D, 0.7D, 0.0D), 0.06D, 0.6D * fade, 0.0D);
    }

    /**
     * Sleeper Shot, armed: a hairline crack on the top face that stays while the arrow waits, and one faint puff of the
     * block's own crumbs. Anyone watching the ground can see it.
     */
    static void sleeperMark(CueKit k) {
        Vec3 top = k.anchor().add(0.0D, 0.02D, 0.0D);
        double alpha = 0.55D * k.envelope(4, 6);
        for (int i = 0; i < CRACKS.length; i++) {
            Vec3 end = top.add(CRACKS[i][0], 0.0D, CRACKS[i][1]);
            GearMeshes.strand(k, i, GearMeshes.STRAND, CRACK, top, end, 0.025D, alpha, i * 0.7D);
        }
        if (k.at(2)) {
            k.scatter(k.block(k.id("block", DIRT)), top.add(0.0D, 0.1D, 0.0D), 2, 0.12D, 0.015D);
        }
    }

    /**
     * Sleeper Shot, fired: a ring of crack particles the size of a dug block bursts round the mob's feet, crumbs
     * spray up, and the arrow shaft drives straight up through where it stood with the arrow hit sound.
     */
    static void sleeperErupt(CueKit k) {
        Vec3 feet = k.anchor();
        Id block = k.id("block", DIRT);
        if (k.at(0)) {
            k.ring(k.block(block), feet.add(0.0D, 0.05D, 0.0D), 0.7D, 10, 0.06D, 0.1D);
            k.cone(k.block(block), feet, Vec3.UP, 20.0D, 8, 0.15D, 0.35D);
            k.sound("minecraft:entity.arrow.hit", 0.8D, 0.9D);
            k.sound("minecraft:block.gravel.break", 0.6D, 0.8D);
        }
        double rise = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
        double fade = 1.0D - Math.max(0.0D, (k.age() - 4.0D) / (ERUPT_TICKS - 4.0D));
        Vec3 tail = feet.add(0.0D, 1.9D * rise, 0.0D);
        GearMeshes.strand(k, 0, GearMeshes.STRAND, RangedArt.FLETCHING, feet, tail, 0.07D, 0.7D * fade, 0.0D);
    }

    /**
     * Clod Burst: the ground under the struck creature bursts into crumbs of its own block and a ring of soil dust
     * with the gravel break; the clods themselves fly as real projectiles.
     */
    static void clodBurst(CueKit k) {
        Vec3 at = k.anchor();
        if (k.at(0)) {
            int clods = Math.max(1, k.integer("clods", 2));
            k.scatter(k.block(k.id("block", DIRT)), at.add(0.0D, 0.1D, 0.0D), 4 + 2 * clods, 0.4D, 0.1D);
            k.ring(k.dust(SkillMaterial.EXCAVATION_SOIL, 0.6F), at.add(0.0D, 0.05D, 0.0D), 0.7D, 8, 0.05D, 0.01D);
            k.sound("minecraft:block.gravel.break", 0.8D, 0.9D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.5D, 1.1D);
        }
    }
}
