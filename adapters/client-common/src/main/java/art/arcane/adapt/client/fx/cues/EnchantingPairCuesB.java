package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Enchanting leading Agility: the Windcut dash streak and its strikes, Updraft Edge's airborne hit and refund, and the
 * Blur Ward dodge. Ink and rune colour carry the enchanted action, pale air the agility result.
 */
final class EnchantingPairCuesB {
    static final int WINDCUT_LIFE = 10;
    static final int WINDCUT_HIT_LIFE = 8;
    static final int UPDRAFT_LIFE = 8;
    static final int REFUND_LIFE = 8;
    static final int BLUR_LIFE = 10;
    static final double STREAK_LENGTH = 3.0D;
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Id STREAK = Shells.texture("streak");
    private static final Id STAR = Shells.texture("star");
    private static final int AIR = SkillMaterial.AGILITY_AIR.packed();

    private EnchantingPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.cue("windcut", WINDCUT_LIFE, EnchantingPairCuesB::windcut);
        cues.cue("windcut_hit", WINDCUT_HIT_LIFE, EnchantingPairCuesB::windcutHit);
        cues.cue("updraft_edge", UPDRAFT_LIFE, EnchantingPairCuesB::updraftEdge);
        cues.cue("updraft_refund", REFUND_LIFE, EnchantingPairCuesB::updraftRefund);
        cues.cue("blur_ward", BLUR_LIFE, EnchantingPairCuesB::blurWard);
    }

    /** A thin rune-coloured streak with a pale air edge draws itself along the dash at hip height, then fades in place. */
    static void windcut(CueKit k) {
        Vec3 direction = EnchantingPairCues.level(k.vector("direction", null), k.heading());
        Rgb rune = k.color("rune", SkillMaterial.ENCHANTING_INK);
        double reach = STREAK_LENGTH * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 6.0D));
        double alpha = EnchantingPairCues.hold(k.age(), 6, WINDCUT_LIFE - 1);
        Vec3 start = k.anchor().add(0.0D, EnchantingPairCues.HIP, 0.0D);
        if (alpha > 0.0D) {
            double fade = alpha * k.firstPersonFade(start.add(direction.multiply(reach)));
            Vec3[] path = {Vec3.ZERO, direction.multiply(reach * 0.5D), direction.multiply(reach)};
            k.mesh(0, WorldMeshes.ribbon(STREAK, start, path, new double[]{0.001D, 0.05D, 0.001D}).tint(rune.packed())
                    .alpha(0.9D * fade));
            k.mesh(1, WorldMeshes.ribbon(STREAK, start.add(0.0D, 0.12D, 0.0D), path, new double[]{0.001D, 0.025D, 0.001D})
                    .tint(AIR).alpha(0.7D * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.3D, 1.2D);
        }
    }

    /** A crit spark and a pale air cut at the struck body, and two rune glyphs flick up off it like turned pages. */
    static void windcutHit(CueKit k) {
        Vec3 direction = EnchantingPairCues.level(k.vector("direction", null), k.heading());
        Rgb rune = k.color("rune", SkillMaterial.ENCHANTING_INK);
        Vec3 at = k.anchor();
        Vec3 side = CueKit.side(direction);
        if (k.at(0)) {
            k.cone(k.brush("minecraft:crit"), at, direction, 40.0D, 3, 0.15D, 0.3D);
            if (k.flag("voice")) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.4D);
            }
        }
        double cut = MotionArt.strength(k, 0, 6, 0.6D);
        if (cut > 0.0D) {
            Vec3[] slash = {direction.multiply(-0.45D).add(side.multiply(0.1D)).add(0.0D, 0.2D, 0.0D), Vec3.ZERO,
                    direction.multiply(0.45D).add(side.multiply(-0.1D)).add(0.0D, -0.2D, 0.0D)};
            k.mesh(0, WorldMeshes.ribbon(STREAK, at, slash, new double[]{0.001D, 0.04D, 0.001D}).tint(AIR).alpha(0.8D * cut));
        }
        for (int page = 0; page < 2; page++) {
            double flick = MotionArt.strength(k, page, 6, 0.5D);
            if (flick <= 0.0D) {
                continue;
            }
            double turn = Shells.ease(MotionArt.through(k, page, 4)) * Math.PI * 0.5D;
            Vec3 axis = Vec3.UP.multiply(Math.cos(turn)).add(direction.multiply(Math.sin(turn)));
            Vec3 centre = at.add(side.multiply(page == 0 ? 0.15D : -0.15D)).add(0.0D, 0.1D + 0.25D * MotionArt.through(k, page, 6), 0.0D);
            k.mesh(1 + page, WorldMeshes.card(GLYPH, centre, new double[]{0.08D, 0.08D}, new double[]{0.08D, -0.08D})
                    .axis(axis).across(side).tint(rune.packed()).alpha(0.9D * flick));
        }
    }

    /** Three rune glyphs swirl up off the struck body and a pale air ring opens under the hit. */
    static void updraftEdge(CueKit k) {
        Rgb rune = k.color("rune", SkillMaterial.ENCHANTING_INK);
        Vec3 at = k.anchor();
        double strength = MotionArt.strength(k, 0, UPDRAFT_LIFE, 0.5D);
        if (strength > 0.0D) {
            double rise = 0.6D * Shells.ease(MotionArt.through(k, 0, UPDRAFT_LIFE));
            for (int glyph = 0; glyph < 3; glyph++) {
                double angle = glyph * (Math.PI * 2.0D / 3.0D) + k.age() * 0.5D;
                Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
                Vec3 centre = at.add(out.multiply(0.25D)).add(0.0D, rise - 0.1D + glyph * 0.08D, 0.0D);
                k.mesh(glyph, WorldMeshes.card(GLYPH, centre, new double[]{0.07D, 0.07D}, new double[]{0.07D, -0.07D})
                        .axis(Vec3.UP).across(CueKit.side(out)).tint(rune.packed()).alpha(0.9D * strength));
            }
        }
        MotionArt.gust(k, 3, at.add(0.0D, -0.3D, 0.0D), Vec3.UP, 0.15D, 0.45D, 0, 6, AIR);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.5D, 1.2D);
        }
    }

    /** A green experience glint sparks at the hand side inside a small ring of air as the mid-air charge comes back. */
    static void updraftRefund(CueKit k) {
        Vec3 at = k.anchor();
        double fade = k.firstPersonFade(at);
        double spark = MotionArt.strength(k, 0, 6, 0.6D) * fade;
        if (spark > 0.0D) {
            double size = 0.12D + 0.06D * Shells.ease(MotionArt.through(k, 0, 2));
            k.mesh(0, WorldMeshes.sprite(STAR, at, size, size).tint(SkillMaterial.ENCHANTING_EXPERIENCE.packed()).alpha(spark));
        }
        if (fade > 0.0D) {
            MotionArt.gust(k, 1, at.add(0.0D, -0.1D, 0.0D), Vec3.UP, 0.1D, 0.35D, 0, REFUND_LIFE, AIR);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.5D);
        }
    }

    /** A fading pale afterimage stays where the hit missed, ink glyph motes peel off it, and a short streak runs aside. */
    static void blurWard(CueKit k) {
        Vec3 side = EnchantingPairCues.level(k.vector("side", null), CueKit.side(k.heading()));
        Vec3 feet = k.anchor();
        Vec3 body = feet.add(0.0D, 0.95D, 0.0D);
        double fade = k.firstPersonFade(body);
        if (fade > 0.0D) {
            double ghost = MotionArt.strength(k, 0, BLUR_LIFE, 0.8D) * fade;
            if (ghost > 0.0D) {
                k.mesh(0, WorldMeshes.sprite(Shells.texture("afterimage"), body, 0.9D, 1.8D).upright().tint(AIR).alpha(0.55D * ghost));
            }
            double streak = MotionArt.strength(k, 0, 6, 0.6D) * fade;
            if (streak > 0.0D) {
                double reach = 0.9D * Shells.ease(MotionArt.through(k, 0, 3));
                Vec3[] path = {Vec3.ZERO, side.multiply(reach * 0.5D), side.multiply(reach)};
                k.mesh(1, WorldMeshes.ribbon(STREAK, feet.add(0.0D, 0.6D, 0.0D), path, new double[]{0.001D, 0.04D, 0.001D})
                        .tint(AIR).alpha(0.8D * streak));
            }
            if (k.at(1)) {
                k.scatter(k.brush("adapt:glyph", "minecraft:enchant").tint(SkillMaterial.ENCHANTING_INK), body, k.count(3), 0.3D, 0.02D);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.phantom.flap", 0.3D, 1.6D);
        }
    }
}
