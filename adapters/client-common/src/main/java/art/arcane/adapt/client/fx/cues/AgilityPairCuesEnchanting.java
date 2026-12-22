package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility pair cues with Enchanting: Rune Glide's glyph tail and its fizzle, Gathered Runes' glyphs on the weapon and
 * their release ring, and Warded Reflexes' rune on the armor a blow slid past. Air streaks carry the motion, ink and
 * experience glyphs the result.
 */
final class AgilityPairCuesEnchanting {
    static final int GLIDE_TICKS = 20;
    static final int FADE_TICKS = 10;
    static final int GATHER_TICKS = 20;
    static final int RELEASE_TICKS = 10;
    static final int WARD_TICKS = 8;
    private static final Id GLYPH = Shells.texture("glyph");
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();
    private static final int EXPERIENCE = SkillMaterial.ENCHANTING_EXPERIENCE.packed();
    private static final int AIR = SkillMaterial.AGILITY_AIR.packed();
    private static final int TAIL_GLYPHS = 6;
    private static final double TAIL_SPACING = 0.35D;
    private static final double BACK_HEIGHT = 1.25D;
    private static final double GLYPH_HALF = 0.07D;
    private static final int MOST_RELEASE_GLYPHS = 10;

    private AgilityPairCuesEnchanting() {
    }

    static void register(CueSet cues) {
        cues.cue("rune_glide", GLIDE_TICKS, AgilityPairCuesEnchanting::runeGlide);
        cues.cue("rune_glide_fade", FADE_TICKS, AgilityPairCuesEnchanting::runeGlideFade);
        cues.cue("gathered_runes", GATHER_TICKS, AgilityPairCuesEnchanting::gatheredRunes);
        cues.cue("gathered_release", RELEASE_TICKS, AgilityPairCuesEnchanting::gatheredRelease);
        cues.cue("warded_reflexes", WARD_TICKS, AgilityPairCuesEnchanting::wardedReflexes);
    }

    /**
     * Held while the glide lasts: a long tail of ink and experience glyphs streams off the back against the motion,
     * sinking a little as it goes, over a thin air streak; a low enchant hum loops under it.
     */
    static void runeGlide(CueKit k) {
        Vec3 back = AgilityArt.flatUnit(k.motion(), k.heading()).multiply(-1.0D);
        Vec3 shoulders = k.anchor().add(0.0D, BACK_HEIGHT, 0.0D);
        double rise = k.envelope(3, 5);
        double flow = (k.age() % 4) / 4.0D;
        for (int i = 0; i < TAIL_GLYPHS; i++) {
            double along = (i + flow) * TAIL_SPACING + 0.3D;
            Vec3 at = shoulders.add(back.multiply(along)).add(0.0D, -0.06D * (i + flow), 0.0D);
            double fade = rise * (1.0D - (i + flow) / (TAIL_GLYPHS + 1.0D)) * k.firstPersonFade(at);
            double half = GLYPH_HALF * (1.0D - 0.08D * i);
            k.mesh(i, WorldMeshes.card(GLYPH, at, new double[]{half, half}, new double[]{half, -half})
                    .axis(Vec3.UP).across(CueKit.side(back)).tint(i % 2 == 0 ? INK : EXPERIENCE).alpha(0.85D * fade));
        }
        Vec3 streakAt = shoulders.add(back.multiply(0.9D));
        k.mesh(TAIL_GLYPHS, AgilityArt.card(AgilityArt.STREAK, streakAt, back, Vec3.UP, 1.6D, 0.12D)
                .tint(AIR).alpha(0.3D * rise * k.firstPersonFade(streakAt)));
        k.loop("minecraft:block.beacon.ambient", 0.25D, 1.6D);
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.3D);
        }
    }

    /** The glide ends: the last glyphs drop off the back and fade with a soft fizzle. */
    static void runeGlideFade(CueKit k) {
        Vec3 shoulders = k.anchor().add(0.0D, BACK_HEIGHT, 0.0D);
        Vec3 back = AgilityArt.flatUnit(k.motion(), k.heading()).multiply(-1.0D);
        double strength = MotionArt.strength(k, 0, FADE_TICKS, 0.6D);
        double drop = MotionArt.through(k, 0, FADE_TICKS);
        for (int i = 0; i < 3; i++) {
            Vec3 at = shoulders.add(back.multiply(0.3D + i * TAIL_SPACING)).add(0.0D, -0.5D * drop * drop - 0.05D * i, 0.0D);
            k.mesh(i, WorldMeshes.card(GLYPH, at, new double[]{GLYPH_HALF, GLYPH_HALF}, new double[]{GLYPH_HALF, -GLYPH_HALF})
                    .axis(Vec3.UP).across(CueKit.side(back)).tint(INK).alpha(0.8D * strength * k.firstPersonFade(at)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fire.extinguish", 0.3D, 1.8D);
        }
    }

    /**
     * Held while the runes gather: glyphs drift in from around the body toward the weapon hand over the charge time,
     * then circle the weapon once the charge is full.
     */
    static void gatheredRunes(CueKit k) {
        Vec3 hand = k.toolHead();
        boolean charged = k.flag("charged");
        int build = Math.max(1, k.integer("build", GATHER_TICKS));
        double rise = k.envelope(3, 5) * k.firstPersonFade(hand);
        int glyphs = 4;
        for (int i = 0; i < glyphs; i++) {
            double angle = i * (Math.PI * 2.0D / glyphs) + k.age() * (charged ? 0.3D : 0.08D);
            double radius = charged ? 0.18D : 0.15D + 0.75D * (1.0D - Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / build)));
            Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 at = hand.add(spoke.multiply(radius)).add(0.0D, charged ? 0.04D * Math.sin(angle * 2.0D) : 0.0D, 0.0D);
            double half = charged ? 0.05D : 0.04D;
            k.mesh(i, WorldMeshes.card(GLYPH, at, new double[]{half, half}, new double[]{half, -half})
                    .axis(Vec3.UP).across(CueKit.side(spoke)).tint(charged ? EXPERIENCE : INK).alpha(0.85D * rise));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.4D, 1.4D);
        }
    }

    /** The released hit throws a short ring of glyphs out of the struck point, more for a richer blade, behind an air cut. */
    static void gatheredRelease(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 swing = AgilityArt.flatUnit(k.vector("direction", k.heading()), k.heading());
        int glyphs = Math.min(MOST_RELEASE_GLYPHS, 4 + k.integer("levels", 0) / 3);
        double strength = MotionArt.strength(k, 0, RELEASE_TICKS, 0.6D) * k.nearCamera(at);
        double reach = 0.2D + 0.7D * Shells.ease(MotionArt.through(k, 0, RELEASE_TICKS));
        Vec3 side = CueKit.side(swing);
        for (int i = 0; i < glyphs; i++) {
            double angle = i * (Math.PI * 2.0D / glyphs);
            Vec3 out = side.multiply(Math.cos(angle)).add(0.0D, Math.sin(angle), 0.0D);
            Vec3 glyph = at.add(out.multiply(reach));
            k.mesh(i, WorldMeshes.card(GLYPH, glyph, new double[]{GLYPH_HALF, GLYPH_HALF}, new double[]{GLYPH_HALF, -GLYPH_HALF})
                    .axis(swing).across(out).tint(i % 2 == 0 ? INK : EXPERIENCE).alpha(0.9D * strength));
        }
        MotionArt.thrust(k, glyphs, at.subtract(swing.multiply(0.8D)), at.add(swing.multiply(0.3D)), 0.08D, 0, 5, AIR);
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.8D, 1.1D);
        }
    }

    /**
     * A rune lights on the most warded armor piece, on the side the blow came from, while an air streak shows the blow
     * whiffing past the body.
     */
    static void wardedReflexes(CueKit k) {
        double height = k.number("height", 1.25D);
        Vec3 from = AgilityArt.flatUnit(k.vector("from", k.heading()), k.heading());
        Vec3 piece = k.anchor().add(0.0D, height, 0.0D).add(from.multiply(0.32D));
        double strength = MotionArt.strength(k, 0, WARD_TICKS, 0.6D) * k.firstPersonFade(piece);
        double half = 0.08D + 0.02D * MotionArt.through(k, 0, WARD_TICKS);
        k.mesh(0, WorldMeshes.card(GLYPH, piece, new double[]{half, half}, new double[]{half, -half})
                .axis(from).across(CueKit.side(from)).tint(INK).alpha(0.9D * strength));
        Vec3 side = CueKit.side(from);
        Vec3 pass = k.anchor().add(0.0D, height, 0.0D).add(side.multiply(0.45D));
        MotionArt.thrust(k, 1, pass.add(from.multiply(0.9D)), pass.subtract(from.multiply(0.9D)), 0.06D, 0, 5, AIR);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.3D, 1.6D);
        }
    }
}
