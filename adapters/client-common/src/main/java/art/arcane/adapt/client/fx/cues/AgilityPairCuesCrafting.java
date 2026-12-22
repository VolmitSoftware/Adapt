package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Crafting: Tailored Stride's stitches, Forged Line's metal line and Spare Plates' sparks. */
final class AgilityPairCuesCrafting {
    static final int STITCH_EVERY = 3;
    static final int LINE_TICKS = 8;
    static final int PLATES_TICKS = 8;
    private static final double[] PIECE_HEIGHTS = {1.55D, 1.1D, 0.6D, 0.12D};
    private static final int[] TIER_TINTS = {SkillMaterial.CRAFTING_COLD_IRON.packed(), SkillMaterial.CRAFTING_SPARK.packed(),
            SkillMaterial.GOLEMANCY_RUNE.packed(), SkillMaterial.NETHER_CRUST.packed()};

    private AgilityPairCuesCrafting() {
    }

    static void register(CueSet cues) {
        cues.cue("tailored_stride", 20, AgilityPairCuesCrafting::tailoredStride);
        cues.cue("forged_line", LINE_TICKS, AgilityPairCuesCrafting::forgedLine);
        cues.cue("spare_plates", PLATES_TICKS, AgilityPairCuesCrafting::sparePlates);
    }

    /** A thread of white stitches runs down the body, one stitch row for each Masterwork piece worn. */
    static void tailoredStride(CueKit k) {
        int pieces = Math.max(1, Math.min(PIECE_HEIGHTS.length, (int) Math.round(k.number("pieces", 1.0D))));
        Vec3 back = CueKit.flat(k.heading()).multiply(-0.22D);
        MotionArt.thrust(k, 0, k.at(0.0D, PIECE_HEIGHTS[0], 0.0D).add(back), k.at(0.0D, 0.1D, 0.0D).add(back), 0.04D, 0, 12,
                SkillMaterial.AGILITY_AIR.packed());
        if (k.every(STITCH_EVERY)) {
            for (int i = 0; i < pieces; i++) {
                Vec3 at = k.at(0.0D, PIECE_HEIGHTS[i], 0.0D).add(back);
                k.point(k.brush("minecraft:end_rod"), at, new Vec3(0.0D, -0.03D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_iron", 0.25D, 1.4D);
        }
    }

    /** The line flashes down from the hand to the hook in its metal's colour, white when the hook was free. */
    static void forgedLine(CueKit k) {
        Vec3 anchor = k.vector("anchor", k.anchor());
        Vec3 hand = k.handPoint(true);
        int tier = Math.max(0, Math.min(TIER_TINTS.length - 1, k.integer("tier", 0)));
        int tint = k.flag("free") ? SkillMaterial.AGILITY_AIR.packed() : TIER_TINTS[tier];
        MotionArt.thrust(k, 0, hand, anchor, 0.035D, 0, LINE_TICKS, tint);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:crit"), anchor, k.count(4), 0.15D, 0.08D);
            if (k.flag("creature")) {
                MotionArt.impact(k, 1, anchor, 0.5D, 0, 5, SkillMaterial.CRAFTING_SPARK.packed());
            }
            k.sound("minecraft:entity.fishing_bobber.throw", 0.5D, 1.4D);
        }
    }

    /** Thread and iron nuggets spray from the piece that took the hit. */
    static void sparePlates(CueKit k) {
        Id item = k.id("item", Id.minecraft("iron_chestplate"));
        String name = item.path();
        double height = name.endsWith("helmet") ? PIECE_HEIGHTS[0] : name.endsWith("leggings") ? PIECE_HEIGHTS[2]
                : name.endsWith("boots") ? PIECE_HEIGHTS[3] : PIECE_HEIGHTS[1];
        Vec3 piece = k.at(0.0D, height, 0.0D);
        MotionArt.impact(k, 0, piece, 0.45D, 0, 5, SkillMaterial.CRAFTING_SPARK.packed());
        if (k.at(0)) {
            Vec3 out = CueKit.flat(k.heading());
            k.cone(k.item(Id.minecraft("iron_nugget")), piece, out.add(0.0D, 0.3D, 0.0D), 50.0D, k.count(5), 0.05D, 0.2D);
            k.cone(k.item(Id.minecraft("string")), piece, out.add(0.0D, 0.4D, 0.0D), 60.0D, k.count(3), 0.04D, 0.12D);
            k.sound("minecraft:item.armor.equip_leather", 0.6D, 1.1D);
        }
    }
}
