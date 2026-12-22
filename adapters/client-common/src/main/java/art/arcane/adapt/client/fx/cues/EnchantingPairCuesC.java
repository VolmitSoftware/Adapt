package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Enchanting leading Architect: Warded Masonry's placement shimmer and blast flash, Wide Script's corner glyphs and
 * fill ripple, and Silken Erasure's chalk ghost folding into the player. Chalk blue carries the architect result, ink
 * violet the enchanting action.
 */
final class EnchantingPairCuesC {
    static final int WARD_LIFE = 12;
    static final int FLASH_LIFE = 8;
    static final int SCRIPT_LIFE = 12;
    static final int ERASURE_LIFE = 8;
    static final int MAX_GLINTS = 12;
    static final double GLINT_SIZE = 0.15D;
    private static final double TAU = Math.PI * 2.0D;
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Id STONE = Id.minecraft("stone");
    private static final Id STAR = Shells.texture("star");
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();

    private EnchantingPairCuesC() {
    }

    static void register(CueSet cues) {
        cues.cue("ward_inscribe", WARD_LIFE, EnchantingPairCuesC::wardInscribe);
        cues.cue("ward_flash", FLASH_LIFE, EnchantingPairCuesC::wardFlash);
        cues.cue("wide_script", SCRIPT_LIFE, EnchantingPairCuesC::wideScript);
        cues.cue("silken_erasure", ERASURE_LIFE, EnchantingPairCuesC::silkenErasure);
    }

    /** Chalk-blue glints crawl in a slow ring over the warded blocks, then fade where they lie. */
    static void wardInscribe(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 1.0D));
        int count = Math.max(1, Math.min(MAX_GLINTS, k.integer("count", 4)));
        double strength = MotionArt.strength(k, 0, WARD_LIFE, 0.5D);
        double sweep = k.age() * 0.25D;
        for (int glint = 0; glint < count && strength > 0.0D; glint++) {
            double angle = glint * (TAU / count) + sweep;
            double reach = radius * (0.35D + 0.65D * ((glint % 3) / 2.0D));
            Vec3 at = k.anchor().add(Math.cos(angle) * reach, 0.5D + 0.2D * Math.sin(angle * 2.0D + sweep), Math.sin(angle) * reach);
            k.mesh(glint, WorldMeshes.sprite(STAR, at, GLINT_SIZE, GLINT_SIZE).tint(CHALK).alpha(0.85D * strength));
        }
        if (k.at(0)) {
            k.scatter(k.brush("adapt:glyph", "minecraft:enchant").tint(SkillMaterial.ENCHANTING_INK), k.anchor(), k.count(count),
                    Math.min(radius, 2.0D), 0.02D);
        }
    }

    /** Three ink glyphs lift off the block that held and a chalk ring opens round it; the first one rings a chime. */
    static void wardFlash(CueKit k) {
        double strength = MotionArt.strength(k, 0, FLASH_LIFE, 0.6D);
        if (strength > 0.0D) {
            double rise = 0.5D * Shells.ease(MotionArt.through(k, 0, FLASH_LIFE));
            for (int glyph = 0; glyph < 3; glyph++) {
                double angle = glyph * (TAU / 3.0D) + k.age() * 0.4D;
                Vec3 at = k.anchor().add(Math.cos(angle) * 0.4D, 0.1D + rise, Math.sin(angle) * 0.4D);
                k.mesh(glyph, WorldMeshes.sprite(GLYPH, at, GLINT_SIZE, GLINT_SIZE).tint(INK).alpha(0.9D * strength));
            }
            double ring = 0.3D + 0.5D * Shells.ease(MotionArt.through(k, 0, FLASH_LIFE));
            k.mesh(3, WorldMeshes.disc(MeshArt.RIPPLE, k.anchor().add(0.0D, 0.55D, 0.0D), ring - 0.08D, ring).segments(24)
                    .tint(CHALK).alpha(0.6D * strength));
        }
        if (k.at(0) && k.flag("voice")) {
            k.sound("minecraft:block.amethyst_block.chime", 0.7D, 1.2D);
        }
    }

    /** Glyphs mark the four corners of the laid face for a moment and a ripple of enchant sparkle crosses it. */
    static void wideScript(CueKit k) {
        Vec3 half = k.vector("half", new Vec3(1.0D, 0.5D, 1.0D));
        double[] extent = {half.x(), half.y(), half.z()};
        int thin = 0;
        for (int axis = 1; axis < 3; axis++) {
            if (extent[axis] < extent[thin]) {
                thin = axis;
            }
        }
        int first = (thin + 1) % 3;
        int second = (thin + 2) % 3;
        double strength = MotionArt.strength(k, 0, SCRIPT_LIFE, 0.5D);
        for (int corner = 0; corner < 4 && strength > 0.0D; corner++) {
            double[] offset = new double[3];
            offset[first] = (corner % 2 == 0 ? 1.0D : -1.0D) * (extent[first] + 0.1D);
            offset[second] = (corner < 2 ? 1.0D : -1.0D) * (extent[second] + 0.1D);
            offset[thin] = extent[thin] + 0.1D;
            Vec3 at = k.anchor().add(offset[0], offset[1], offset[2]);
            k.mesh(corner, WorldMeshes.sprite(GLYPH, at, GLINT_SIZE, GLINT_SIZE).tint(CHALK).alpha(0.6D * strength));
        }
        if (k.at(1)) {
            k.scatter(k.brush("adapt:glyph", "minecraft:enchant").tint(SkillMaterial.ENCHANTING_INK), k.anchor(), k.count(8),
                    Math.max(extent[first], extent[second]), 0.04D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.15D, 1.4D);
        }
    }

    /** The erased block lifts as a chalk-outlined ghost that shrinks and folds into the player's chest. */
    static void silkenErasure(CueKit k) {
        Vec3 toward = k.vector("toward", new Vec3(0.0D, 1.0D, 0.0D));
        double along = Shells.ease(MotionArt.through(k, 0, ERASURE_LIFE));
        double strength = MotionArt.strength(k, 0, ERASURE_LIFE, 0.5D);
        if (strength > 0.0D) {
            double size = 0.98D - 0.78D * along;
            k.mesh(0, WorldMeshes.box(k.anchor(), new Transform(toward.multiply(along), Quat.IDENTITY,
                    new Vec3(size, size, size), Quat.IDENTITY)).tint(CHALK).alpha(0.35D * strength));
        }
        TradeArt.chipsOut(k, 1, k.anchor(), Vec3.UP, k.id("block", STONE), TradeArt.Chips.settle(3, 0.1D, 0.08D, k.anchor().y() - 0.5D)
                .size(0.05D, 0.08D), k.age(), ERASURE_LIFE - 1);
        if (k.at(0) && k.flag("voice")) {
            k.sound("minecraft:block.chiseled_bookshelf.pickup", 0.6D, 1.1D);
        }
    }
}
