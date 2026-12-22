package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Enchanting leading Golemancy: Golem Tooling's chest glyphs, Fortune glint and ember sparks, and Rune Link's thread
 * from the owner to the guarding golem. Ink violet carries the enchanting action, copper and turquoise the golem.
 */
final class EnchantingPairCuesE {
    static final int TOOLING_LIFE = 14;
    static final int LINK_LIFE = 10;
    static final int STAGE_INSCRIBE = 0;
    static final int STAGE_FORTUNE = 1;
    static final int STAGE_SILK = 2;
    static final int STAGE_EMBER = 3;
    static final int MAX_GLYPHS = 3;
    private static final double GOLEM_ROPE_REACH = 24.0D;
    private static final double HIP = 0.9D;
    private static final double GLYPH_SIZE = 0.2D;
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();
    private static final int RUNE = SkillMaterial.GOLEMANCY_RUNE.packed();
    private static final int COPPER = SkillMaterial.GOLEMANCY_COPPER.packed();

    private EnchantingPairCuesE() {
    }

    static void register(CueSet cues) {
        cues.cue("golem_tooling", TOOLING_LIFE, EnchantingPairCuesE::tooling);
        cues.cue("rune_link", LINK_LIFE, EnchantingPairCuesE::runeLink);
    }

    /** The golem's chest in the cue's world, from the golem entity when the client sees it, else the cue anchor. */
    static Vec3 chest(CueKit k) {
        Vec3 body = k.entity("golem");
        if (body == null) {
            return k.anchor();
        }
        Vec3 forward = EnchantingPairCues.heading(k.number("gyaw", 0.0D));
        return body.add(0.0D, 0.7D * k.number("gh", 2.7D), 0.0D).add(forward.multiply(0.5D * k.number("gw", 1.4D) + 0.02D));
    }

    /**
     * Inscribing sets a ring of ink glyphs turning on the golem's chest, one per tool book it holds. A Fortune break
     * pops a brass glint over the block, a Silk Touch break a pale one, and a Fire Aspect punch spits embers.
     */
    static void tooling(CueKit k) {
        int stage = k.integer("stage", STAGE_INSCRIBE);
        Vec3 at = stage == STAGE_INSCRIBE ? chest(k) : k.anchor();
        if (stage == STAGE_INSCRIBE) {
            Vec3 forward = EnchantingPairCues.heading(k.number("gyaw", 0.0D));
            int glyphs = Math.max(1, Math.min(MAX_GLYPHS, k.integer("count", 1)));
            double strength = MotionArt.strength(k, 0, TOOLING_LIFE, 0.5D) * k.nearCamera(at);
            if (strength > 0.0D) {
                double turn = k.age() * 0.2D;
                k.mesh(0, GolemArt.edgeDisc(at, forward, 0.18D, 0.025D, COPPER, 0.7D * strength));
                for (int glyph = 0; glyph < glyphs; glyph++) {
                    double angle = turn + glyph * (Math.PI * 2.0D / glyphs);
                    Vec3 side = EnchantingPairCues.level(forward.cross(Vec3.UP), forward);
                    Vec3 spot = at.add(side.multiply(Math.cos(angle) * 0.14D)).add(0.0D, Math.sin(angle) * 0.14D, 0.0D);
                    k.mesh(1 + glyph, WorldMeshes.card(GolemArt.GLYPH, spot, new double[]{GLYPH_SIZE * 0.5D, GLYPH_SIZE * 0.5D},
                            new double[]{GLYPH_SIZE * 0.5D, -GLYPH_SIZE * 0.5D}).axis(Vec3.UP).across(side).tint(INK).alpha(0.9D * strength));
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.7D, 1.2D);
            }
            return;
        }
        Rgb tint = stage == STAGE_EMBER ? SkillMaterial.NETHER_EMBER : stage == STAGE_SILK ? SkillMaterial.GOLEMANCY_IRON
                : SkillMaterial.DISCOVERY_BRASS;
        GearMeshes.glint(k, 0, tint.packed(), at, stage == STAGE_EMBER ? 0.1D : 0.16D, 0, 6);
        if (k.at(0)) {
            k.scatter(k.brush("adapt:glyph", stage == STAGE_EMBER ? "minecraft:flame" : "minecraft:enchant").tint(tint), at, 2, 0.12D,
                    0.03D);
            k.sound(stage == STAGE_EMBER ? "minecraft:item.firecharge.use" : "minecraft:block.enchantment_table.use", 0.3D, 1.5D);
        }
    }

    /** A thin rune thread runs from the owner's hip to the golem's chest, the chest flares and the thread fades. */
    static void runeLink(CueKit k) {
        Vec3 chest = chest(k);
        Vec3 forward = EnchantingPairCues.heading(k.number("gyaw", 0.0D));
        double glow = GearMeshes.window(k, 1, 7);
        if (glow >= 0.0D) {
            double alpha = GearMeshes.flare(glow);
            k.mesh(0, GolemArt.edgeDisc(chest, forward, 0.16D, 0.16D, RUNE, 0.7D * alpha));
            k.mesh(1, GolemArt.edgeDisc(chest.add(forward.multiply(0.004D)), forward, 0.18D, 0.025D, INK, 0.8D * alpha));
        }
        Vec3 owner = k.entity("owner");
        double rope = GearMeshes.window(k, 0, 7);
        if (owner != null && rope >= 0.0D && owner.distance(chest) <= GOLEM_ROPE_REACH) {
            Vec3 hip = owner.add(0.0D, HIP, 0.0D);
            double reach = Shells.ease(rope * 3.0D);
            double alpha = Shells.ease((1.0D - rope) * 3.0D) * k.nearCamera(hip);
            GolemArt.rope(k::mesh, 2, 6, hip, chest, 0.1D, reach, 0.05D, k.age() * 0.3D, INK, 0.5D * alpha);
            GolemArt.rope(k::mesh, 8, 6, hip, chest, 0.1D, reach, 0.025D, k.age() * 0.3D, RUNE, 0.9D * alpha);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.4D, 1.3D);
        }
    }
}
