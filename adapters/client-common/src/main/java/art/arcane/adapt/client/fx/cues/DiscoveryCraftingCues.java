package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Discovery leading Crafting: Discovery's brass on the reading and the line, Crafting's sparks on the gear. */
final class DiscoveryCraftingCues {
    private static final int LINE_KNOTS = 7;
    private static final double LINE_SAG = 0.25D;
    private static final double OUTLINE_HALF = 0.18D;
    private static final double PIECE_OUT = 0.32D;

    private DiscoveryCraftingCues() {
    }

    /**
     * Remembered Stores, for its owner alone: a brass chalk line snaps from the top of the source container to the
     * crafting hand, sagging a little, holds and fades; a glint sits on the container and its lid creaks open.
     */
    static void rememberedStores(CueKit k) {
        if (!k.isSelf("viewer")) {
            return;
        }
        Vec3 top = new Vec3(0.0D, 0.5D, 0.0D);
        Vec3 hand = k.vector("to", k.anchor()).subtract(k.anchor());
        double grow = Shells.ease((k.age() + 1.0D) / 4.0D);
        Vec3[] knots = new Vec3[LINE_KNOTS];
        for (int knot = 0; knot < LINE_KNOTS; knot++) {
            double t = grow * knot / (LINE_KNOTS - 1);
            Vec3 along = top.add(hand.subtract(top).multiply(t));
            knots[knot] = along.add(0.0D, -LINE_SAG * 4.0D * t * (1.0D - t), 0.0D);
        }
        MeshArt.taper(k, 0, DiscoveryArt.BRASS, 0.05D, 0.8D * Looks.strength(k, 3.0D, 6.0D), knots);
        DiscoveryArt.star(k, 1, k.anchor().add(top), 0.12D, DiscoveryArt.envelope(k.age(), 0, 2, k.lifetime(), 6));
        if (k.at(0)) {
            k.sound("minecraft:block.barrel.open", 0.4D, 1.1D);
        }
    }

    /**
     * Pattern Book, for its owner alone. Taking a pattern: a brass chalk square traces the held gear and closes in on
     * itself while insight motes lift off it, with a page turn. A patterned craft: a brass glint flares on the new piece
     * and a few warm forge sparks flick up from it.
     */
    static void patternBook(CueKit k) {
        if (!k.isSelf("viewer")) {
            return;
        }
        Vec3 hand = k.anchor();
        double near = k.nearCamera(hand);
        if (k.flag("craft")) {
            DiscoveryArt.star(k, 0, hand, 0.1D, near * DiscoveryArt.envelope(k.age(), 0, 2, k.lifetime(), 6));
            if (k.at(1)) {
                k.cone(k.brush("adapt:forge_spark", "minecraft:crit").tint(SkillMaterial.CRAFTING_SPARK), hand, Vec3.UP, 40.0D,
                        4, 0.05D, 0.15D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.5D, 1.2D);
            }
            return;
        }
        double half = OUTLINE_HALF * (1.0D - Shells.ease(k.age() / (double) k.lifetime()));
        Vec3 side = CueKit.side(k.heading());
        Vec3[] corners = {
                side.multiply(-half).add(0.0D, -half, 0.0D), side.multiply(half).add(0.0D, -half, 0.0D),
                side.multiply(half).add(0.0D, half, 0.0D), side.multiply(-half).add(0.0D, half, 0.0D)};
        double alpha = 0.8D * near * Looks.strength(k, 2.0D, 4.0D);
        for (int edge = 0; edge < corners.length; edge++) {
            MeshArt.taper(k, edge, DiscoveryArt.BRASS, 0.03D, alpha, corners[edge], corners[(edge + 1) % corners.length]);
        }
        if (k.at(2)) {
            k.scatter(k.brush("adapt:insight_mote", "minecraft:enchant"), hand, 5, 0.15D, 0.03D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.6D, 1.0D);
        }
    }

    /**
     * Trim Lore, for everyone: where the hit lands on the trimmed piece a brass plate glint flashes facing the attacker
     * and a few enchanted-hit sparks and warm forge sparks glance off, with a soft netherite clink.
     */
    static void trimLore(CueKit k) {
        Vec3 from = CueKit.flat(k.vector("from", Vec3.ZERO));
        Vec3 dir = from.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : from.normalize();
        Vec3 piece = k.at(0.0D, k.number("height", 1.3D), 0.0D).add(dir.multiply(PIECE_OUT));
        DiscoveryArt.faceStar(k, 0, piece, dir, 0.12D, k.nearCamera(piece) * DiscoveryArt.envelope(k.age(), 0, 1, k.lifetime(), 5));
        if (k.at(0)) {
            k.cone(k.brush("minecraft:enchanted_hit"), piece, dir, 50.0D, 4, 0.05D, 0.15D);
            k.cone(k.brush("adapt:forge_spark", "minecraft:crit").tint(SkillMaterial.CRAFTING_SPARK), piece, dir, 35.0D, 3,
                    0.06D, 0.18D);
            k.sound("minecraft:item.armor.equip_netherite", 0.4D, 1.1D);
        }
    }
}
