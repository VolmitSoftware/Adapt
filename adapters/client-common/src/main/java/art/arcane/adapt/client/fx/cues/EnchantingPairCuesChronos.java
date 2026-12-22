package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Enchanting leading Chronos: Stasis Script's turning glyph ring on the field floor and the spark on each held mob,
 * Replayed Runes' clock hand at the weapon, its stacked replay slashes and the brass refund tick, and Quickened Edge's
 * dial glint at each full recharge. Ink violet carries the enchanted action, brass and sand the time result.
 */
final class EnchantingPairCuesChronos {
    static final int SCRIPT_LIFE = 240;
    static final int PULSE_LIFE = 6;
    static final int WINDOW_LIFE = 160;
    static final int REPLAY_LIFE = 8;
    static final int REFUND_LIFE = 10;
    static final int DIAL_LIFE = 6;
    static final int RING_GLYPHS = 12;
    static final int SLASHES = 3;
    static final double MAX_RADIUS = 24.0D;
    static final double GLYPH_HALF = 0.14D;
    static final double TURN_PER_TICK = 0.01D;
    static final double FADE_IN = 3.0D;
    static final double FADE_OUT = 5.0D;
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Id STREAK = Shells.texture("streak");
    private static final Id SWEEP = Shells.texture("sweep");
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();
    private static final int DARK = SkillMaterial.ENCHANTING_DARK_INK.packed();
    private static final int BRASS = SkillMaterial.CHRONOS_BRASS.packed();
    private static final int SAND = SkillMaterial.CHRONOS_SAND.packed();

    private EnchantingPairCuesChronos() {
    }

    static void register(CueSet cues) {
        cues.timed("stasis_script", SCRIPT_LIFE, EnchantingPairCuesChronos::stasisScript);
        cues.cue("stasis_script_pulse", PULSE_LIFE, EnchantingPairCuesChronos::stasisPulse);
        cues.timed("replayed_runes", WINDOW_LIFE, EnchantingPairCuesChronos::replayedRunes);
        cues.cue("replayed_runes_hit", REPLAY_LIFE, EnchantingPairCuesChronos::replayHit);
        cues.cue("replayed_runes_refund", REFUND_LIFE, EnchantingPairCuesChronos::refund);
        cues.cue("quickened_edge", DIAL_LIFE, EnchantingPairCuesChronos::dial);
    }

    /** Fades in over 3 ticks and out over the last 5 of {@code life}. */
    static double held(int age, int life) {
        return Shells.ease(Math.max(0.0D, Math.min(Math.min(1.0D, (age + 1.0D) / FADE_IN), (life - age) / FADE_OUT)));
    }

    /** A ring of ink glyphs lies on the field floor just inside its edge and turns slowly for as long as the field holds. */
    static void stasisScript(CueKit k) {
        double radius = Math.min(MAX_RADIUS, Math.max(1.0D, k.number("radius", 8.0D)));
        double alpha = held(k.age(), Math.max(1, k.lifetime()));
        Vec3 floor = k.ground().add(0.0D, 0.03D, 0.0D);
        double reach = radius * 0.85D;
        for (int glyph = 0; glyph < RING_GLYPHS; glyph++) {
            double angle = glyph * (Math.PI * 2.0D / RING_GLYPHS) + k.age() * TURN_PER_TICK;
            Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 centre = floor.add(out.multiply(reach));
            k.mesh(glyph, WorldMeshes.card(GLYPH, centre, new double[]{GLYPH_HALF, GLYPH_HALF},
                    new double[]{GLYPH_HALF, -GLYPH_HALF}).axis(Vec3.UP).across(CueKit.side(out))
                    .tint(glyph % 2 == 0 ? INK : DARK).alpha(0.8D * alpha));
        }
        k.mesh(RING_GLYPHS, WorldMeshes.disc(MeshArt.RIPPLE, floor, reach - 0.06D, reach + 0.06D).segments(48)
                .tint(INK).alpha(0.35D * alpha));
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 0.9D);
        }
    }

    /** A small crit spark and a sand-tinted glyph flick up off a held mob; the first mob of a pulse rings the amethyst. */
    static void stasisPulse(CueKit k) {
        Vec3 at = k.anchor().add(0.0D, 0.9D, 0.0D);
        double flick = MotionArt.strength(k, 0, PULSE_LIFE, 0.5D);
        if (flick > 0.0D) {
            Vec3 centre = at.add(0.0D, 0.3D * MotionArt.through(k, 0, PULSE_LIFE), 0.0D);
            k.mesh(0, WorldMeshes.card(GLYPH, centre, new double[]{0.08D, 0.08D}, new double[]{0.08D, -0.08D})
                    .axis(Vec3.UP).across(CueKit.side(k.heading())).tint(SAND).alpha(0.9D * flick));
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:crit"), at, k.count(3), 0.2D, 0.05D);
            if (k.flag("voice")) {
                k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 1.2D);
            }
        }
    }

    /** A faint brass clock hand turns at the weapon hand for the window and fades out with it. */
    static void replayedRunes(CueKit k) {
        double alpha = held(k.age(), Math.max(1, k.lifetime()));
        Vec3 hand = k.handPoint(true);
        double fade = alpha * k.firstPersonFade(hand);
        if (fade > 0.0D) {
            double angle = k.age() * (Math.PI * 2.0D / 20.0D);
            Vec3 side = CueKit.side(k.heading());
            Vec3 tip = side.multiply(Math.cos(angle) * 0.22D).add(0.0D, Math.sin(angle) * 0.22D, 0.0D);
            Vec3[] path = {Vec3.ZERO, tip.multiply(0.5D), tip};
            k.mesh(0, WorldMeshes.ribbon(STREAK, hand, path, new double[]{0.03D, 0.02D, 0.001D}).tint(BRASS)
                    .alpha(0.6D * fade));
            k.mesh(1, WorldMeshes.card(GLYPH, hand, new double[]{0.05D, 0.05D}, new double[]{0.05D, -0.05D})
                    .axis(k.heading()).across(side).tint(INK).alpha(0.5D * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.bell.resonate", 0.35D, 1.4D);
        }
    }

    /** Three ink slashes stack behind the struck point, each one a step further back and fainter, as the replay lands. */
    static void replayHit(CueKit k) {
        Vec3 direction = EnchantingPairCues.level(k.vector("direction", null), k.heading());
        Vec3 side = CueKit.side(direction);
        Vec3 at = k.anchor();
        for (int slash = 0; slash < SLASHES; slash++) {
            double strength = MotionArt.strength(k, slash, REPLAY_LIFE - slash, 0.6D);
            if (strength <= 0.0D) {
                continue;
            }
            Vec3 centre = at.subtract(direction.multiply(0.18D * slash)).add(0.0D, 0.06D * slash, 0.0D);
            Vec3[] line = {side.multiply(-0.4D).add(0.0D, 0.2D, 0.0D), Vec3.ZERO, side.multiply(0.4D).add(0.0D, -0.2D, 0.0D)};
            k.mesh(slash, WorldMeshes.ribbon(SWEEP, centre, line, new double[]{0.001D, 0.07D, 0.001D})
                    .tint(slash == 0 ? INK : BRASS).alpha((0.9D - 0.25D * slash) * strength));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.trident.hit", 0.4D, 1.3D);
        }
    }

    /** A brass tick sweeps back a quarter turn at the hand as Second Chance's timer drops. */
    static void refund(CueKit k) {
        Vec3 hand = k.handPoint(true);
        double strength = MotionArt.strength(k, 0, REFUND_LIFE, 0.5D) * k.firstPersonFade(hand);
        if (strength > 0.0D) {
            double angle = Math.PI * 0.5D * (1.0D - MotionArt.through(k, 0, REFUND_LIFE));
            Vec3 side = CueKit.side(k.heading());
            Vec3 tip = side.multiply(Math.cos(angle) * 0.2D).add(0.0D, Math.sin(angle) * 0.2D, 0.0D);
            k.mesh(0, WorldMeshes.ribbon(STREAK, hand, new Vec3[]{Vec3.ZERO, tip}, new double[]{0.03D, 0.001D})
                    .tint(BRASS).alpha(0.85D * strength));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.trident.return", 0.4D, 1.3D);
        }
    }

    /** A thin brass dial ring with one sand hand flashes at the weapon when the swing is fully recharged. */
    static void dial(CueKit k) {
        Vec3 hand = k.handPoint(true);
        double strength = MotionArt.strength(k, 0, DIAL_LIFE, 0.6D) * k.firstPersonFade(hand);
        if (strength > 0.0D) {
            Vec3 facing = k.heading();
            k.mesh(0, WorldMeshes.disc(MeshArt.RIPPLE, hand, 0.1D, 0.12D).axis(facing).segments(24).tint(BRASS)
                    .alpha(0.8D * strength));
            k.mesh(1, WorldMeshes.ribbon(STREAK, hand, new Vec3[]{Vec3.ZERO, new Vec3(0.0D, 0.1D, 0.0D)},
                    new double[]{0.015D, 0.001D}).tint(SAND).alpha(0.8D * strength));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.25D, 1.6D);
        }
    }
}
