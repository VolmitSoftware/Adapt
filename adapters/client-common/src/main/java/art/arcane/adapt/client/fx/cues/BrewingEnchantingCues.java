package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Brewing led into enchanting: books brewed into bottles, runes lifted by a running brew, and charmed splashes. */
final class BrewingEnchantingCues {
    static final int VIAL_LIFE = 20;
    static final int RUNES_LIFE = 12;
    static final int FLASK_LIFE = 16;
    private static final int GLYPH_POINTS = 8;
    private static final int GLYPH_FALL = 12;
    private static final double GLYPH_DROP = 0.9D;
    private static final Vec3[] BOTTLES = {new Vec3(0.31D, 0.0D, 0.0D), new Vec3(-0.16D, 0.0D, 0.27D), new Vec3(-0.16D, 0.0D, -0.27D)};

    private BrewingEnchantingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("vial_glint", VIAL_LIFE, BrewingEnchantingCues::vialGlint);
        cues.cue("brimming_runes", RUNES_LIFE, BrewingEnchantingCues::brimmingRunes);
        cues.cue("charmed_flask", FLASK_LIFE, BrewingEnchantingCues::charmedFlask);
    }

    /**
     * The book is taken: violet glyph strands spiral down from above the stand into each filled bottle's neck, one strand
     * per added effect, and each neck rings once in the added effect's colour as its strand lands.
     */
    static void vialGlint(CueKit k) {
        int bottles = Math.max(1, Math.min(BOTTLES.length, k.integer("bottles", BOTTLES.length)));
        int gifts = Math.max(1, Math.min(2, k.integer("gifts", 1)));
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        Vec3 stand = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.5D, 1.2D);
        }
        double fall = Math.min(1.0D, (k.age() + 1.0D) / GLYPH_FALL);
        for (int bottle = 0; bottle < bottles; bottle++) {
            Vec3 neck = BOTTLES[bottle].add(0.0D, 0.2D, 0.0D);
            for (int strand = 0; strand < gifts; strand++) {
                double turn = strand * Math.PI;
                Vec3[] points = new Vec3[GLYPH_POINTS];
                double[] widths = new double[GLYPH_POINTS];
                for (int i = 0; i < GLYPH_POINTS; i++) {
                    double along = fall * i / (GLYPH_POINTS - 1.0D);
                    double angle = turn + along * Math.PI * 2.0D + bottle;
                    double spread = 0.18D * (1.0D - along);
                    points[i] = neck.add(Math.cos(angle) * spread, GLYPH_DROP * (1.0D - along), Math.sin(angle) * spread);
                    widths[i] = 0.01D + 0.03D * along;
                }
                double alpha = 0.8D * k.envelope(3, 6) * (1.0D - Math.max(0.0D, (k.age() - GLYPH_FALL) / 8.0D));
                k.mesh(bottle * 4 + strand, WorldMeshes.ribbon(MeshArt.BAND, stand, points, widths)
                        .tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(Math.max(0.0D, alpha)));
            }
            int landed = k.age() - GLYPH_FALL;
            if (landed >= 0) {
                double ring = Math.min(1.0D, (landed + 1.0D) / 6.0D);
                k.mesh(bottle * 4 + 3, WorldMeshes.band(MeshArt.BAND, stand.add(neck), 0.05D + 0.07D * ring, -0.01D, 0.01D)
                        .segments(16).tint(potion.packed()).alpha(0.8D * (1.0D - ring * 0.6D) * k.envelope(3, 6)));
            }
        }
    }

    /**
     * A raised brew takes hold: a thin violet ring tightens around the boosted gear, at the main hand or around the
     * worn armour, once per raised family, and a single glint leaves it.
     */
    static void brimmingRunes(CueKit k) {
        boolean hand = "hand".equals(k.args().text("slot", "hand"));
        int families = Math.max(1, Math.min(2, k.integer("families", 1)));
        Vec3 at = k.anchor();
        double fade = k.envelope(3, 6) * (hand ? k.firstPersonFade(at) : 1.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.25D, 1.5D);
        }
        for (int ring = 0; ring < families; ring++) {
            double t = Math.min(1.0D, Math.max(0.0D, (k.age() - ring * 2.0D + 1.0D) / 8.0D));
            double radius = (hand ? 0.28D : 0.55D) * (1.0D - 0.5D * Shells.ease(t));
            WorldMeshes.Mesh band = WorldMeshes.band(MeshArt.BAND, at.add(0.0D, (hand ? 0.0D : 0.3D) * t, 0.0D), radius,
                    -0.01D, 0.01D).segments(24).tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(0.6D * fade);
            k.mesh(ring, hand ? band.axis(k.heading()) : band);
        }
        if (k.at(6)) {
            k.point(k.brush("adapt:xp_glint", "minecraft:enchant").tint(SkillMaterial.ENCHANTING_EXPERIENCE), at,
                    new Vec3(0.0D, 0.03D, 0.0D));
        }
    }

    /**
     * A charmed bottle breaks: a ring in the brew's colour lies at each burst on the ground. Multishot throws two violet
     * glyph strands out to the side bursts; Power doubles the ring with an inner violet one; Punch sends a fast outward
     * ripple; Flame lays small flames on the ring; Infinity and a cloud keep the ring wide, without shrinking, to the end.
     */
    static void charmedFlask(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        Vec3 forward = k.vector("forward", new Vec3(0.0D, 0.0D, 1.0D));
        double spacing = k.number("spacing", 3.0D);
        boolean multishot = k.flag("multishot");
        boolean punch = k.flag("punch");
        boolean flame = k.flag("flame");
        boolean power = k.flag("power");
        boolean held = k.flag("infinity") || k.flag("cloud");
        Vec3 right = new Vec3(-forward.z(), 0.0D, forward.x()).multiply(spacing);
        Vec3[] bursts = multishot ? new Vec3[]{Vec3.ZERO, right, right.multiply(-1.0D)} : new Vec3[]{Vec3.ZERO};
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.6D, 1.1D);
        }
        double fade = k.envelope(2, 6);
        for (int index = 0; index < bursts.length; index++) {
            int start = index == 0 ? 0 : 3;
            int t = k.age() - start;
            Vec3 point = k.anchor().add(bursts[index]);
            Vec3 floor = k.groundAt(point);
            Vec3 at = (floor == null ? point : floor).add(0.0D, 0.02D, 0.0D);
            if (index > 0 && k.age() < start + 4) {
                double reach = Math.min(1.0D, (k.age() + 1.0D) / (start + 1.0D));
                Vec3[] strand = new Vec3[GLYPH_POINTS];
                double[] widths = new double[GLYPH_POINTS];
                for (int i = 0; i < GLYPH_POINTS; i++) {
                    double along = reach * i / (GLYPH_POINTS - 1.0D);
                    strand[i] = bursts[index].multiply(along).add(0.0D, 0.6D * along * (1.0D - along) + 0.2D, 0.0D);
                    widths[i] = 0.02D + 0.04D * along;
                }
                k.mesh(10 + index, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), strand, widths)
                        .tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(0.85D * fade));
            }
            if (t < 0) {
                continue;
            }
            double grow = Shells.ease(Math.min(1.0D, (t + 1.0D) / 5.0D));
            double radius = held ? 1.4D + 1.1D * grow : 0.4D + 1.4D * grow;
            k.mesh(index * 4, WorldMeshes.disc(MeshArt.BAND, at, Math.max(0.0D, radius - 0.12D), radius).segments(32)
                    .tint(potion.packed()).alpha(0.55D * fade));
            if (power) {
                k.mesh(index * 4 + 1, WorldMeshes.disc(MeshArt.BAND, at.add(0.0D, 0.01D, 0.0D), radius * 0.55D,
                        radius * 0.55D + 0.06D).segments(28).tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(0.6D * fade));
            }
            if (punch && t < 6) {
                double ripple = 0.5D + 2.5D * (t + 1.0D) / 6.0D;
                k.mesh(index * 4 + 2, WorldMeshes.band(MeshArt.BAND, at, ripple, 0.0D, 0.25D * (1.0D - t / 6.0D))
                        .segments(32).tint(SkillMaterial.BREWING_VAPOUR.packed()).alpha(0.5D * (1.0D - t / 6.0D)));
            }
            if (flame && t == 2) {
                for (int lick = 0; lick < 6; lick++) {
                    double angle = Math.PI * 2.0D * lick / 6.0D + index;
                    k.point(k.brush("minecraft:small_flame"), at.add(Math.cos(angle) * radius, 0.05D, Math.sin(angle) * radius),
                            new Vec3(0.0D, 0.02D, 0.0D));
                }
            }
        }
    }
}
