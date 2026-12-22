package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Enchanting mutation: Torn Folio, Spell Splash and Borrowed Weight. */
final class KineticsPairCuesEnchanting {
    static final int FOLIO_TICKS = 80;
    static final int SPLASH_TICKS = 12;
    static final int WEIGHT_TICKS = 8;
    private static final int FADE_IN = 3;
    private static final int FADE_OUT = 8;
    private static final int GLYPH_PERIOD = 4;
    private static final int GLYPHS = 6;
    private static final int PAGE_TURN_LEAD = 6;
    private static final double RING_WIDTH = 0.35D;
    private static final double RING_LIFT = 0.04D;
    private static final Rgb[] FAMILY = {
            new Rgb(214, 70, 64), new Rgb(70, 118, 220), new Rgb(238, 140, 52), new Rgb(240, 240, 244), new Rgb(70, 206, 220),
            new Rgb(84, 190, 90), new Rgb(238, 200, 70), new Rgb(150, 70, 200), new Rgb(120, 96, 150)};
    private static final Id VEIL = Shells.texture("veil");
    private static final Id EDGE = Shells.texture("edge_ring");
    private static final Rgb GREY = new Rgb(150, 154, 160);

    private KineticsPairCuesEnchanting() {
    }

    static void register(CueSet cues) {
        cues.timed("torn_folio", FOLIO_TICKS, KineticsPairCuesEnchanting::tornFolio);
        cues.cue("spell_splash", SPLASH_TICKS, KineticsPairCuesEnchanting::spellSplash);
        cues.cue("borrowed_weight", WEIGHT_TICKS, KineticsPairCuesEnchanting::borrowedWeight);
    }

    /**
     * Torn Folio, on the ground at the impact: a flat ring of glyphs fades in over 3 ticks at the circle's edge, tinted
     * by the book's family, and holds for the circle's life. Loose glyphs rise from the edge every few ticks. A burst of
     * glyphs and the table sound mark the tear; a page turn marks the fade, which takes 8 ticks.
     */
    static void tornFolio(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Rgb tint = FAMILY[Math.clamp(k.integer("family", 0), 0, FAMILY.length - 1)];
        Vec3 ground = k.ground().add(0.0D, RING_LIFT, 0.0D);
        double in = Math.min(1.0D, (k.age() + 1.0D) / FADE_IN);
        double out = Math.min(1.0D, (k.lifetime() - k.age()) / (double) FADE_OUT);
        double alpha = Math.min(in, out);
        k.mesh(0, WorldMeshes.disc(VEIL, ground, 0.0D, radius).axis(Vec3.UP).segments(32).tint(tint.packed()).alpha(alpha * 0.18D));
        k.mesh(1, WorldMeshes.disc(EDGE, ground.add(0.0D, 0.01D, 0.0D), radius - RING_WIDTH, radius).axis(Vec3.UP).segments(32)
                .tint(tint.packed()).alpha(alpha * 0.85D));
        if (k.at(0)) {
            k.scatter(k.brush("rune_line"), k.anchor(), 12, 0.5D, 0.3D);
            k.sound("minecraft:block.enchantment_table.use", 0.8D, 0.9D);
        }
        if (k.every(GLYPH_PERIOD) && alpha > 0.5D) {
            k.ring(k.dust(tint, 0.6F), ground, radius - RING_WIDTH * 0.5D, GLYPHS, 0.0D, 0.05D);
        }
        if (k.age() == k.lifetime() - PAGE_TURN_LEAD) {
            k.sound("minecraft:item.book.page_turn", 0.7D, 1.0D);
        }
    }

    /** Spell Splash, at the struck mob: an ink wave rolls out along the ground to the splash's radius with glyph sparks. */
    static void spellSplash(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Vec3 ground = k.ground().add(0.0D, RING_LIFT, 0.0D);
        Looks.wave(k, 0, ground, 0.4D, radius, 0, 6, 4, SkillMaterial.ENCHANTING_INK.packed());
        if (k.at(0)) {
            k.ring(k.dust(SkillMaterial.ENCHANTING_INK, 0.8F), ground, radius * 0.6D, 16, 0.1D, 0.05D);
            k.scatter(k.brush("rune_line"), k.anchor(), 10, 0.6D, 0.3D);
            k.sound("minecraft:block.enchantment_table.use", 0.5D, 1.4D);
        }
    }

    /** Borrowed Weight, at the struck mob: a grey dust ring and chips thrown along the run, under a pitched-up mace thud. */
    static void borrowedWeight(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            double width = Math.max(0.4D, k.number("width", 0.6D));
            k.ring(k.dust(GREY, 0.8F), k.anchor(), width + 0.6D, 16, 0.12D, 0.05D);
            k.cone(k.brush("rock_chip"), k.anchor(), heading.add(0.0D, 0.4D, 0.0D), 40.0D, 5, 0.15D, 0.35D);
            k.sound("minecraft:item.mace.smash_ground", 0.7D, 1.4D);
        }
    }
}
