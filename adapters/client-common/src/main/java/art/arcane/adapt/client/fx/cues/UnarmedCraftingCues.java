package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Unarmed leading Crafting: the punch in Unarmed's linen, and what it wins in Crafting's iron and spark: the broken
 * piece crumbling into flakes, the shrapnel burst of a stripped mob and the seam glint of armor that fits.
 */
final class UnarmedCraftingCues {
    static final int IRON = SkillMaterial.CRAFTING_WARM_IRON.packed();
    static final int COLD = SkillMaterial.CRAFTING_COLD_IRON.packed();
    static final int SPARK = SkillMaterial.CRAFTING_SPARK.packed();
    static final int TEMPER_TICKS = 10;
    static final int PARTS_TICKS = 14;
    static final int FIT_TICKS = 16;
    private static final Id IRON_BLOCK = Id.minecraft("iron_block");
    private static final int FLAKES = 8;
    private static final int SHARDS_PER_PIECE = 3;
    private static final int SEAMS = 4;
    /** Seam heights above the feet for head, chest, legs and feet, matching the fitted bit order. */
    private static final double[] SEAM_HEIGHT = {1.6D, 1.1D, 0.65D, 0.2D};
    private static final double SEAM_LENGTH = 0.3D;
    private static final double SEAM_SIDE = 0.22D;

    private UnarmedCraftingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("scrap_temper", TEMPER_TICKS, UnarmedCraftingCues::scrapTemper);
        cues.cue("stripped_for_parts", PARTS_TICKS, UnarmedCraftingCues::strippedForParts);
        cues.cue("tailored_fit", FIT_TICKS, UnarmedCraftingCues::tailoredFit);
    }

    /**
     * Scrap Temper. A broken piece crumples: a warm iron ring closes on the hand and flakes of the piece's material
     * fall away with a grinding scrape. A Temper punch throws one small spark of the last material off the target.
     */
    static void scrapTemper(CueKit k) {
        Vec3 at = k.anchor();
        CueKit.Brush flake = k.block(k.id("block", IRON_BLOCK));
        if (k.flag("broken")) {
            double shrink = 1.0D - Math.min(1.0D, k.age() / (double) (TEMPER_TICKS - 2));
            UnarmedArt.dent(k, 0, at, Vec3.UP, 0.05D, 0.05D + 0.3D * shrink, 3, 0.04D, IRON,
                    0.8D * k.envelope(3, 5) * k.firstPersonFade(at), TEMPER_TICKS);
            if (k.at(0)) {
                k.cone(flake, at, Vec3.UP, 70.0D, FLAKES, 0.04D, 0.16D);
                k.sound("minecraft:block.grindstone.use", 0.7D, 1.0D);
            }
            return;
        }
        MotionArt.impact(k, 0, at, 0.5D, 0, 5, SPARK);
        if (k.at(0)) {
            k.cone(flake, at, k.heading(), 40.0D, 3, 0.06D, 0.2D);
            k.point(k.brush("steel_spark"), at, Vec3.ZERO);
            k.sound("minecraft:entity.player.attack.strong", 0.6D, 1.0D);
            k.sound("minecraft:block.anvil.hit", 0.1D, 1.4D);
        }
    }

    /**
     * Stripped for Parts. Shards of the heaviest piece's material burst out of the mob, one cluster for each piece
     * taken, and a cold iron crack runs out along the ground as far as the shrapnel reached.
     */
    static void strippedForParts(CueKit k) {
        Vec3 at = k.anchor();
        int pieces = Math.max(1, k.integer("pieces", 1));
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        double reach = radius * Math.min(1.0D, (k.age() + 1.0D) / 5.0D);
        Vec3 floor = k.ground();
        MotionArt.crack(k, 0, floor, reach, 0, PARTS_TICKS, COLD);
        if (k.at(0)) {
            k.cone(k.block(k.id("block", IRON_BLOCK)), at, Vec3.UP, 80.0D, SHARDS_PER_PIECE * pieces, 0.1D, 0.4D);
            k.sound("minecraft:entity.item.break", 0.6D, 0.9D);
            k.sound("minecraft:block.anvil.land", 0.15D, 1.3D);
        }
    }

    /**
     * Tailored Fit. A short stitched seam of warm white fades in and out beside each piece that fits, with a few
     * motes along it.
     */
    static void tailoredFit(CueKit k) {
        int fitted = k.integer("fitted", 0);
        Vec3 feet = k.anchor();
        Vec3 side = CueKit.side(k.heading());
        double glow = 0.5D * k.envelope(3, 6);
        for (int seam = 0; seam < SEAMS; seam++) {
            if ((fitted & (1 << seam)) == 0) {
                continue;
            }
            Vec3 at = feet.add(0.0D, SEAM_HEIGHT[seam], 0.0D).add(side.multiply(SEAM_SIDE));
            k.mesh(seam, UnarmedArt.card(at, Vec3.UP, side, SEAM_LENGTH, 0.03D).tint(UnarmedArt.WARM_WHITE)
                    .alpha(glow * k.firstPersonFade(at)));
            if (k.at(2)) {
                k.point(k.dust(SkillMaterial.UNARMED_WARM_WHITE, 0.4F), at, Vec3.ZERO);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_chain", 0.4D, 1.3D);
        }
    }
}
