package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Enchanting leading Kinetics: Weighted Books sinking heavy glyphs into the mace head, Gravity Well's inward spiral and
 * the dim ring that holds the pack, and Joust's rune streak and strikes. Ink violet carries the enchanted action, the
 * smash's impact orange and pale air the kinetic result.
 */
final class EnchantingPairCuesF {
    static final int WEIGHT_LIFE = 10;
    static final int WELL_LIFE = 48;
    static final int JOUST_LIFE = 48;
    static final int JOUST_HIT_LIFE = 8;
    static final int WELL_PULL_TICKS = 8;
    static final int WEIGHT_GLYPHS = 3;
    static final int WELL_GLYPHS = 6;
    static final double WELL_MAX_RADIUS = 12.0D;
    static final double WELL_HOLD_RADIUS = 1.4D;
    static final double STREAK_STEP = 0.35D;
    static final double STREAK_MAX = 14.0D;
    static final int STREAK_FADE = 8;
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Id STREAK = Shells.texture("streak");
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();
    private static final int DARK = SkillMaterial.ENCHANTING_DARK_INK.packed();
    private static final int IMPACT = SkillMaterial.KINETICS_IMPACT.packed();
    private static final int AIR = SkillMaterial.KINETICS_AIR.packed();

    private EnchantingPairCuesF() {
    }

    static void register(CueSet cues) {
        cues.cue("mace_weight", WEIGHT_LIFE, EnchantingPairCuesF::maceWeight);
        cues.cue("gravity_well", WELL_LIFE, EnchantingPairCuesF::gravityWell);
        cues.cue("joust", JOUST_LIFE, EnchantingPairCuesF::joust);
        cues.cue("joust_hit", JOUST_HIT_LIFE, EnchantingPairCuesF::joustHit);
    }

    /** Heavy dark glyphs drop one after another into the mace head and the head settles with a low note. */
    static void maceWeight(CueKit k) {
        Vec3 direction = EnchantingPairCues.level(k.vector("direction", null), k.heading());
        Vec3 head = k.anchor().add(direction.multiply(0.55D)).add(0.0D, -0.45D, 0.0D);
        Vec3 side = CueKit.side(direction);
        for (int glyph = 0; glyph < WEIGHT_GLYPHS; glyph++) {
            int start = glyph * 2;
            double strength = MotionArt.strength(k, start, 5, 0.6D) * k.firstPersonFade(head);
            if (strength <= 0.0D) {
                continue;
            }
            double sink = Shells.ease(MotionArt.through(k, start, 5));
            Vec3 centre = head.add(side.multiply((glyph - 1) * 0.12D)).add(0.0D, 0.45D * (1.0D - sink), 0.0D);
            k.mesh(glyph, WorldMeshes.card(GLYPH, centre, new double[]{0.07D, 0.07D}, new double[]{0.07D, -0.07D})
                    .axis(Vec3.UP).across(side).tint(DARK).alpha(0.9D * strength));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.4D, 0.6D);
        }
        if (k.at(2)) {
            k.sound("minecraft:item.mace.smash_air", 0.3D, 1.2D);
        }
    }

    /**
     * Rune glyphs spiral in from the pull radius to the crater while the dust gathers, then a dim violet ring lies over
     * the crater for as long as the hold lasts and fades out in its last ticks.
     */
    static void gravityWell(CueKit k) {
        double radius = Math.min(WELL_MAX_RADIUS, Math.max(WELL_HOLD_RADIUS, k.number("radius", 6.0D)));
        int hold = Math.max(1, k.integer("hold", 20));
        Vec3 ground = k.ground();
        if (k.age() < WELL_PULL_TICKS) {
            double t = Shells.ease(MotionArt.through(k, 0, WELL_PULL_TICKS));
            double strength = MotionArt.strength(k, 0, WELL_PULL_TICKS, 0.5D);
            for (int glyph = 0; glyph < WELL_GLYPHS; glyph++) {
                double angle = glyph * (Math.PI * 2.0D / WELL_GLYPHS) + t * 2.4D;
                double reach = WELL_HOLD_RADIUS + (radius - WELL_HOLD_RADIUS) * (1.0D - t);
                Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
                Vec3 centre = ground.add(out.multiply(reach)).add(0.0D, 0.12D, 0.0D);
                k.mesh(glyph, WorldMeshes.card(GLYPH, centre, new double[]{0.1D, 0.1D}, new double[]{0.1D, -0.1D})
                        .axis(Vec3.UP).across(CueKit.side(out)).tint(INK).alpha(0.85D * strength));
            }
        }
        if (k.age() >= WELL_PULL_TICKS - 4 && k.age() < WELL_PULL_TICKS - 4 + hold) {
            double held = k.age() - (WELL_PULL_TICKS - 4);
            double fadeIn = Math.min(1.0D, (held + 1.0D) / 3.0D);
            double fadeOut = Math.min(1.0D, (hold - held) / 5.0D);
            double alpha = 0.4D * Shells.ease(Math.min(fadeIn, fadeOut));
            double pulse = WELL_HOLD_RADIUS + 0.08D * Math.sin(k.age() * 0.4D);
            k.mesh(WELL_GLYPHS, WorldMeshes.disc(MeshArt.RIPPLE, ground.add(0.0D, 0.02D, 0.0D), pulse - 0.18D, pulse)
                    .segments(40).tint(DARK).alpha(alpha));
        }
        if (k.at(0)) {
            k.scatter(k.brush("adapt:glyph", "minecraft:enchant").tint(SkillMaterial.ENCHANTING_INK), ground.add(0.0D, 0.3D, 0.0D),
                    k.count(8), radius * 0.4D, 0.04D);
            k.sound("minecraft:entity.warden.sonic_charge", 0.5D, 0.6D);
        }
        if (k.at(WELL_PULL_TICKS - 4)) {
            k.sound("minecraft:block.heavy_core.place", 0.5D, 0.8D);
        }
    }

    /** A rune-coloured streak with a pale air edge grows along the charge and fades once the joust is over. */
    static void joust(CueKit k) {
        Vec3 direction = EnchantingPairCues.level(k.vector("direction", null), k.heading());
        Rgb rune = k.color("rune", SkillMaterial.ENCHANTING_INK);
        int ticks = Math.max(1, k.integer("ticks", 20));
        double reach = Math.min(STREAK_MAX, STREAK_STEP * Math.min(k.age() + 1, ticks));
        double alpha = EnchantingPairCues.hold(k.age(), ticks, ticks + STREAK_FADE);
        Vec3 start = k.anchor().add(0.0D, EnchantingPairCues.HIP, 0.0D);
        if (alpha > 0.0D) {
            double fade = alpha * k.firstPersonFade(start.add(direction.multiply(reach)));
            Vec3[] path = {Vec3.ZERO, direction.multiply(reach * 0.5D), direction.multiply(reach)};
            k.mesh(0, WorldMeshes.ribbon(STREAK, start, path, new double[]{0.001D, 0.06D, 0.001D}).tint(rune.packed())
                    .alpha(0.9D * fade));
            k.mesh(1, WorldMeshes.ribbon(STREAK, start.add(0.0D, 0.14D, 0.0D), path, new double[]{0.001D, 0.03D, 0.001D})
                    .tint(AIR).alpha(0.7D * fade));
        }
        if (k.at(0) && k.flag("mounted")) {
            k.sound("minecraft:entity.horse.gallop", 0.4D, 1.0D);
        }
    }

    /** A crit spark and a rune-coloured thrust line cross the struck body and two glyphs flick up off it. */
    static void joustHit(CueKit k) {
        Vec3 direction = EnchantingPairCues.level(k.vector("direction", null), k.heading());
        Rgb rune = k.color("rune", SkillMaterial.ENCHANTING_INK);
        Vec3 at = k.anchor();
        Vec3 side = CueKit.side(direction);
        if (k.at(0)) {
            k.cone(k.brush("minecraft:crit"), at, direction, 40.0D, 3, 0.15D, 0.3D);
            if (k.flag("voice")) {
                k.sound("minecraft:entity.player.attack.knockback", 0.5D, 1.1D);
            }
        }
        double thrust = MotionArt.strength(k, 0, 6, 0.6D);
        if (thrust > 0.0D) {
            Vec3[] line = {direction.multiply(-0.5D), Vec3.ZERO, direction.multiply(0.5D)};
            k.mesh(0, WorldMeshes.ribbon(STREAK, at, line, new double[]{0.001D, 0.045D, 0.001D}).tint(rune.packed())
                    .alpha(0.85D * thrust));
        }
        for (int glyph = 0; glyph < 2; glyph++) {
            double flick = MotionArt.strength(k, glyph, 6, 0.5D);
            if (flick <= 0.0D) {
                continue;
            }
            Vec3 centre = at.add(side.multiply(glyph == 0 ? 0.15D : -0.15D)).add(0.0D, 0.1D + 0.25D * MotionArt.through(k, glyph, 6), 0.0D);
            k.mesh(1 + glyph, WorldMeshes.card(GLYPH, centre, new double[]{0.08D, 0.08D}, new double[]{0.08D, -0.08D})
                    .axis(Vec3.UP).across(side).tint(IMPACT).alpha(0.9D * flick));
        }
    }
}
