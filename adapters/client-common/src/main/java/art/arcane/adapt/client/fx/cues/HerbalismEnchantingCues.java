package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Enchanting: the thorns Bramble Mail throws at an attacker, and the glyphs that
 * drift off a Spellseed as it is planted, ripens, is ready and is picked.
 */
final class HerbalismEnchantingCues {
    static final int PLANT = 0;
    static final int GROW = 1;
    static final int RIPE = 2;
    static final int HARVEST = 3;
    static final int SPELLSEED_TICKS = 20;
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Id STAR = Shells.texture("star");
    private static final int BRAMBLE_TICKS = 10;
    private static final int MOST_SPIKES = 9;
    private static final int LEAVES = 4;
    private static final double SPIKE_LENGTH = 0.6D;
    private static final double SPROUT_HEIGHT = 0.35D;

    private HerbalismEnchantingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("bramble_mail", BRAMBLE_TICKS, HerbalismEnchantingCues::brambleMail);
        cues.cue("spellseed", SPELLSEED_TICKS, HerbalismEnchantingCues::spellseed);
    }

    /** Spikes to throw for {@code thorns} levels worn: four, and one more a level, to nine. */
    static int spikes(int thorns) {
        return Math.max(4, Math.min(MOST_SPIKES, 3 + thorns));
    }

    /**
     * Thorn spikes fan out of the armour toward the attacker, one more for each Thorns level worn: a root-brown blade
     * with an ink glint at its tip that shoots out over three ticks and fades.
     */
    static void brambleMail(CueKit k) {
        Vec3 toward = CueKit.flat(k.vector("direction", new Vec3(0.0D, 0.0D, 1.0D)));
        Vec3 side = CueKit.side(toward);
        int spikes = spikes(k.integer("thorns", 1));
        Vec3 chest = k.anchor();
        double reach = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 3.0D));
        double fade = k.envelope(1, 5);
        for (int spike = 0; spike < spikes; spike++) {
            double fan = (spike - (spikes - 1) / 2.0D) / Math.max(1.0D, spikes - 1.0D);
            Vec3 axis = toward.add(side.multiply(fan * 1.2D)).add(0.0D, 0.25D * Math.sin(spike * 2.1D), 0.0D).normalize();
            Vec3 base = chest.add(axis.multiply(0.25D));
            double length = SPIKE_LENGTH * reach;
            double alpha = 0.9D * fade * k.firstPersonFade(base);
            if (alpha <= 0.0D) {
                continue;
            }
            k.mesh(spike * 2, HerbalismArt.leaf(base, axis, Vec3.UP, length, SkillMaterial.HERBALISM_ROOT.packed(), alpha));
            k.mesh(spike * 2 + 1, HerbalismArt.bead(base.add(axis.multiply(length)), 0.025D,
                    SkillMaterial.ENCHANTING_INK.packed(), alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:enchant.thorns.hit", 0.8D, 1.0D);
            k.sound("minecraft:block.sweet_berry_bush.break", 0.6D, 1.0D);
        }
    }

    /**
     * The sprout stands on its farmland block. Planting lifts a ring of leaves and the book's glyphs; ripening drifts
     * more glyphs up as the progress grows; ripe pops a star over it; picking throws a column of glyphs and the leaves
     * back out.
     */
    static void spellseed(CueKit k) {
        int phase = k.integer("phase", GROW);
        Vec3 sprout = k.anchor().add(0.0D, SPROUT_HEIGHT, 0.0D);
        double progress = Math.max(0.0D, Math.min(1.0D, k.number("progress", 0.0D)));
        double fade = k.envelope(2, 6);
        switch (phase) {
            case PLANT -> {
                double lift = Shells.ease((k.age() + 1.0D) / 8.0D);
                for (int leaf = 0; leaf < LEAVES; leaf++) {
                    Vec3 out = HerbalismArt.round(leaf * 360.0D / LEAVES + 20.0D);
                    k.mesh(leaf, HerbalismArt.leaf(sprout.add(0.0D, -0.2D, 0.0D), out.add(0.0D, 0.6D, 0.0D).normalize(),
                            HerbalismArt.round(leaf * 90.0D + 110.0D), 0.28D * lift, SkillMaterial.HERBALISM_LEAF.packed(), 0.85D * fade));
                }
                glyphs(k, 4, 3, sprout, Shells.ease((k.age() + 1.0D) / 16.0D), 0.9D * fade);
                if (k.at(0)) {
                    k.sound("minecraft:item.crop.plant", 0.7D, 1.0D);
                }
            }
            case GROW -> {
                glyphs(k, 0, 1 + (int) Math.round(progress * 2.0D), sprout, k.age() / (double) SPELLSEED_TICKS, 0.7D * fade);
            }
            case RIPE -> {
                double pop = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 4.0D));
                k.mesh(0, WorldMeshes.sprite(STAR, sprout.add(0.0D, 0.35D * pop, 0.0D), 0.14D * pop, 0.14D * pop)
                        .tint(SkillMaterial.ENCHANTING_EXPERIENCE.packed()).alpha(0.95D * fade));
                glyphs(k, 1, 3, sprout, k.age() / (double) SPELLSEED_TICKS, 0.8D * fade);
                if (k.at(0)) {
                    k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.4D);
                }
            }
            default -> {
                double rise = Shells.ease((k.age() + 1.0D) / 14.0D);
                glyphs(k, 0, 8, sprout, rise, 0.9D * fade);
                for (int leaf = 0; leaf < LEAVES; leaf++) {
                    Vec3 out = HerbalismArt.round(leaf * 360.0D / LEAVES + 45.0D);
                    Vec3 at = sprout.add(out.multiply(0.5D * rise)).add(0.0D, 0.3D * rise - 0.5D * rise * rise, 0.0D);
                    k.mesh(10 + leaf, HerbalismArt.leaf(at, out, Vec3.UP, 0.22D, SkillMaterial.HERBALISM_LEAF.packed(), 0.8D * fade));
                }
                if (k.at(0)) {
                    k.sound("minecraft:block.enchantment_table.use", 0.6D, 1.3D);
                    k.sound("minecraft:block.crop.break", 0.7D, 1.0D);
                }
            }
        }
    }

    /** {@code count} ink glyph cards spaced round the sprout, lifted {@code rise} of a block and a half. */
    private static void glyphs(CueKit k, int firstSlot, int count, Vec3 sprout, double rise, double alpha) {
        for (int glyph = 0; glyph < count; glyph++) {
            double turn = 360.0D * glyph / Math.max(1, count) + k.age() * 4.0D;
            Vec3 spot = HerbalismArt.round(turn).multiply(0.2D);
            Vec3 across = HerbalismArt.round(turn + 90.0D);
            double height = 1.5D * Math.min(1.0D, rise + glyph * 0.07D);
            k.mesh(firstSlot + glyph, WorldMeshes.card(GLYPH, sprout.add(spot).add(0.0D, height, 0.0D),
                            new double[]{0.07D, 0.07D}, new double[]{0.07D, -0.07D}).across(across)
                    .tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(alpha * (1.0D - 0.6D * Math.min(1.0D, rise))));
        }
    }
}
