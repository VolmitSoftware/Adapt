package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Crafting leading Excavation: a crafted shovel biting stone, a rampart of packed earth and earth tamped onto crafted
 * armor. Forge iron where the crafter's tool or armor acts, the dug earth where the ground answers.
 */
final class CraftingExcavationCues {
    private static final Id STONE = Id.minecraft("stone");
    private static final Id COARSE_DIRT = Id.minecraft("coarse_dirt");
    private static final int EARTHWORK_TICKS = 24;
    private static final int CHIP_SLOTS = 8;

    private CraftingExcavationCues() {
    }

    static void register(CueSet cues) {
        cues.cue("stonebiter", 6, CraftingExcavationCues::stonebiter);
        cues.cue("earthwork", EARTHWORK_TICKS, CraftingExcavationCues::earthwork);
        cues.cue("packed_earth", 12, CraftingExcavationCues::packedEarth);
    }

    /** Stonebiter: a gravel crunch under the stone's own break and a small puff of its dust; the break itself draws the rest. */
    static void stonebiter(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        Id block = k.id("block", STONE);
        k.scatter(k.block(block), k.anchor(), 4, 0.25D, 0.02D);
        k.sound("minecraft:block.gravel.break", 0.35D, 0.7D);
    }

    /**
     * Earthwork: an iron-grey crease runs along the base as the crafter tamps, then each row heaves up in turn with
     * clods of coarse dirt thrown off the face and a plume of earth dust. {@code width}, {@code height} and
     * {@code rise} follow the server's rampart; {@code along} lies across it.
     */
    static void earthwork(CueKit k) {
        Vec3 along = k.vector("along", new Vec3(1.0D, 0.0D, 0.0D)).normalize();
        int width = Math.clamp(k.integer("width", 5), 1, 15);
        int height = Math.clamp(k.integer("height", 3), 1, 6);
        int rise = Math.clamp(k.integer("rise", 10), 1, EARTHWORK_TICKS - 4);
        double half = width * 0.5D;
        Vec3 base = k.anchor().add(0.0D, 0.02D, 0.0D);
        Vec3 left = base.subtract(along.multiply(half));
        Vec3 right = base.add(along.multiply(half));
        if (k.at(0)) {
            k.line(k.dust(SkillMaterial.CRAFTING_COLD_IRON, 0.6F), left, right, width * 3, Vec3.ZERO);
            k.sound("minecraft:block.rooted_dirt.place", 1.0D, 0.8D);
        }
        int rowTicks = Math.max(1, rise / Math.max(1, height - 1));
        for (int row = 0; row < height; row++) {
            if (!k.at(row * rowTicks)) {
                continue;
            }
            for (int column = 0; column < width; column++) {
                Vec3 face = left.add(along.multiply(column + 0.5D)).add(0.0D, row + 0.5D, 0.0D);
                k.cone(k.block(COARSE_DIRT), face, Vec3.UP, 35.0D, 2, 0.04D, 0.1D);
            }
        }
        Vec3 middle = base.add(0.0D, 0.1D, 0.0D);
        TradeArt.chipsOut(k, 0, middle, Vec3.UP, COARSE_DIRT,
                TradeArt.Chips.clods(Math.min(CHIP_SLOTS, width), 0.16D, 60.0D, 0.06D, 0.12D, base.y(), base.y()),
                k.age(), EARTHWORK_TICKS);
        if (k.every(4) && k.age() <= rise) {
            k.scatter(k.dust(SkillMaterial.EXCAVATION_SOIL, 0.8F), middle.add(0.0D, height * 0.5D, 0.0D), width, half,
                    0.01D);
        }
    }

    /**
     * Packed Earth: a cold-iron glint crosses the chest as the armor takes the earth, and crumbs of the dug block settle
     * down the body; the cue fills with the layer, {@code points} of {@code cap}.
     */
    static void packedEarth(CueKit k) {
        Vec3 chest = k.anchor();
        Id block = k.id("block", COARSE_DIRT);
        double fill = Math.clamp(k.number("points", 1.0D) / Math.max(1.0D, k.number("cap", 8.0D)), 0.0D, 1.0D);
        if (k.at(0)) {
            k.ring(k.dust(SkillMaterial.CRAFTING_COLD_IRON, 0.5F), chest, 0.35D, 6, 0.0D, 0.0D);
            k.sound("minecraft:block.rooted_dirt.place", 0.45D, 1.0D + 0.4D * fill);
        }
        TradeArt.chipsOut(k, 0, chest.add(0.0D, 0.35D, 0.0D), null, block,
                TradeArt.Chips.settle(3 + (int) Math.round(3.0D * fill), 0.05D, 0.02D, k.ground().y()), k.age(), 12);
        if (k.every(3)) {
            k.scatter(k.block(block), chest, 2, 0.2D, 0.0D);
        }
    }
}
