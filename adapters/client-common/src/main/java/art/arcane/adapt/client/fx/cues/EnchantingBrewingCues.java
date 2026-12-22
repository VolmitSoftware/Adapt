package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Enchanting leading Brewing: draught glyphs rising off raised gear, potion coatings on steel, and runed splashes. */
final class EnchantingBrewingCues {
    static final int DRAUGHT_LIFE = 16;
    static final int COAT_LIFE = 12;
    static final int SPLASH_LIFE = 12;
    static final double GLYPH_RISE = 0.55D;
    static final double SPLASH_RADIUS = 1.6D;
    /** Feet offsets of the four armor pieces, head first, after the two hands in the server's slot bits. */
    private static final double[] ARMOR_HEIGHT = {1.75D, 1.3D, 0.8D, 0.2D};
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();
    private static final int EXPERIENCE = SkillMaterial.ENCHANTING_EXPERIENCE.packed();
    private static final int GLASS = SkillMaterial.BREWING_GLASS.packed();
    private static final int COAT = 0;
    private static final int HIT = 1;

    private EnchantingBrewingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("ascendant_draught", DRAUGHT_LIFE, EnchantingBrewingCues::ascendantDraught);
        cues.cue("coated_steel", COAT_LIFE, EnchantingBrewingCues::coatedSteel);
        cues.cue("runed_splash", SPLASH_LIFE, EnchantingBrewingCues::runedSplash);
    }

    /**
     * On a drink, an ink glyph rises off each piece of gear that took the draught and a glass vapour ring settles at the
     * feet; on a brew, three glyphs rise out of the stand's bottles.
     */
    static void ascendantDraught(CueKit k) {
        double fade = GearMeshes.life(k, 3, 5);
        double rise = GLYPH_RISE * Shells.ease((k.age() + 1.0D) / DRAUGHT_LIFE);
        int slot = 0;
        if (k.flag("brewed")) {
            int bottles = Math.max(1, Math.min(3, k.integer("bottles", 3)));
            for (int bottle = 0; bottle < bottles; bottle++) {
                double angle = bottle * Math.PI * 2.0D / 3.0D;
                Vec3 at = k.anchor().add(Math.cos(angle) * 0.3D, -0.2D + rise, Math.sin(angle) * 0.3D);
                glyph(k, slot++, at, 0.07D, bottle == 0 ? EXPERIENCE : INK, 0.9D * fade);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.5D);
            }
            return;
        }
        int slots = k.integer("slots", 1);
        for (int bit = 0; bit < 6; bit++) {
            if ((slots & (1 << bit)) == 0) {
                continue;
            }
            Vec3 from = bit < 2 ? k.handPoint(bit == 0) : k.anchor().add(0.0D, ARMOR_HEIGHT[bit - 2], 0.0D);
            Vec3 at = from.add(0.0D, rise, 0.0D);
            glyph(k, slot++, at, 0.08D, (bit & 1) == 0 ? INK : EXPERIENCE, 0.9D * fade * k.firstPersonFade(at));
        }
        Vec3 feet = k.ground();
        k.mesh(slot, GolemArt.edgeDisc(feet, Vec3.UP, 0.35D + 0.25D * rise, 0.06D, GLASS, 0.45D * fade * k.nearCamera(feet)));
        if (k.at(1)) {
            k.sound("minecraft:block.enchantment_table.use", 0.6D, 1.3D);
        }
    }

    /**
     * A coating: a tipped bottle pours three drops of the potion's colour down onto the steel; a coated hit flings drops
     * off the contact point; a worn coating starting to run lays a thin band of its colour round the wearer.
     */
    static void coatedSteel(CueKit k) {
        int kind = k.integer("kind", COAT);
        int color = k.color("color", SkillMaterial.BREWING_GLASS).packed();
        double fade = GearMeshes.life(k, 2, 5);
        Vec3 at = k.anchor();
        double floor = BrewDrops.floorY(k, at);
        if (kind == COAT) {
            double tip = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 4.0D));
            Vec3 neck = at.add(0.0D, 0.35D, 0.0D);
            k.mesh(0, WorldMeshes.lathe(GearMeshes.SPLASH, neck, new double[]{0.0D, 0.06D, 0.06D, 0.03D},
                    new double[]{-0.2D, -0.18D, -0.06D, 0.0D}).axis(new Vec3(Math.sin(tip * 2.0D), Math.cos(tip * 2.0D), 0.0D))
                    .tint(GLASS).alpha(0.6D * fade * k.firstPersonFade(neck)));
            for (int drop = 0; drop < 3; drop++) {
                BrewDrops.fling(k, 1 + drop, color, neck.add(0.04D * drop, 0.0D, 0.0D), new Vec3(0.0D, -0.02D, 0.0D), 0.03D,
                        0.06D, 2 + drop * 2, Math.max(floor, at.y() - 0.4D), 4, 0.9D * k.firstPersonFade(neck));
            }
            glyph(k, 4, at.add(0.0D, 0.05D, 0.0D), 0.06D, INK, 0.8D * GearMeshes.window(k, 4, 6));
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.empty", 0.7D, 1.1D);
            }
            return;
        }
        if (kind == HIT) {
            for (int drop = 0; drop < 3; drop++) {
                double angle = drop * Math.PI * 2.0D / 3.0D + 0.4D;
                BrewDrops.fling(k, drop, color, at, new Vec3(Math.cos(angle) * 0.06D, 0.08D, Math.sin(angle) * 0.06D), 0.035D,
                        0.08D, 0, floor, 5, 0.9D);
            }
            glyph(k, 3, at, 0.05D, INK, 0.7D * GearMeshes.window(k, 0, 4));
            if (k.at(0)) {
                k.sound("minecraft:entity.splash_potion.break", 0.25D, 1.6D);
            }
            return;
        }
        double turn = k.age() * 0.08D;
        k.mesh(0, WorldMeshes.band(GolemArt.RUNES, at, 0.45D, -0.03D, 0.03D).segments(32).repeat(4.0D).turn(turn).tint(color)
                .alpha(0.5D * fade * k.firstPersonFade(at)));
        if (k.at(0)) {
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.35D, 1.2D);
        }
    }

    /**
     * Rune glyphs in the weapon enchantment's colour flash out across the ground of the splash, then the potion's
     * colour spreads over them; each struck creature shows a short spark.
     */
    static void runedSplash(CueKit k) {
        Vec3 ground = k.ground();
        int rune = k.color("rune", SkillMaterial.ENCHANTING_INK).packed();
        int color = k.color("color", SkillMaterial.BREWING_GLASS).packed();
        double fade = GearMeshes.life(k, 2, 6) * k.nearCamera(ground, 3.0D);
        double open = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 4.0D));
        k.mesh(0, GolemArt.runeDisc(ground.add(0.0D, 0.02D, 0.0D), Vec3.UP, SPLASH_RADIUS * 0.6D * open, SPLASH_RADIUS * open,
                k.age() * 0.05D, rune, 0.75D * fade * (1.0D - GearMeshes.window(k, 4, 8))));
        if (k.age() >= 3) {
            double spread = Shells.ease(Math.min(1.0D, (k.age() - 2.0D) / 6.0D));
            k.mesh(1, WorldMeshes.disc(GearMeshes.SPLAT, ground.add(0.0D, 0.03D, 0.0D), 0.0D, SPLASH_RADIUS * spread).segments(24)
                    .tint(color).alpha(0.4D * fade));
        }
        int hits = Math.max(0, Math.min(3, k.integer("hits", 0)));
        for (int index = 0; index < hits; index++) {
            Vec3 hit = k.anchor().add(k.vector("hit" + index, Vec3.ZERO));
            double spark = GearMeshes.window(k, 1, 5);
            if (spark > 0.0D) {
                k.mesh(2 + index, GolemArt.mark(GolemArt.STAR, hit, 0.25D * spark, k.age() * 0.3D, EXPERIENCE,
                        0.9D * spark * k.firstPersonFade(hit)));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.35D, 1.4D);
        }
    }

    private static void glyph(CueKit k, int slot, Vec3 at, double half, int tint, double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        Vec3 across = CueKit.side(k.heading());
        k.mesh(slot, WorldMeshes.card(GolemArt.GLYPH, at, new double[]{half, half}, new double[]{half, -half}).axis(Vec3.UP)
                .across(across).tint(tint).alpha(alpha));
    }
}
