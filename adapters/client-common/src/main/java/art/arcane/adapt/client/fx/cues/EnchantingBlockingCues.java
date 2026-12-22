package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** Enchanting's shield marks: the rune pane of a parry, the charges and burst of a spell ward, and the sigil circle. */
final class EnchantingBlockingCues {
    static final int RUNES_LIFE = 9;
    static final int WARD_LIFE = 14;
    static final int CIRCLE_LIFE = 14;
    static final int BURST_TICKS = 8;
    static final int MAX_GLYPHS = 3;
    static final double SHIELD_OUT = 0.12D;
    static final double ORBIT = 0.36D;
    static final double CIRCLE_RADIUS = 1.4D;
    private static final Rgb[] KIND = {SkillMaterial.BLOCKING_GLASS, SkillMaterial.ENCHANTING_EXPERIENCE,
        SkillMaterial.HUNTER_BLOOD, SkillMaterial.KINETICS_IMPACT, SkillMaterial.AGILITY_AIR, SkillMaterial.ENCHANTING_INK};
    private static final int VIOLET = SkillMaterial.ENCHANTING_INK.packed();

    private EnchantingBlockingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("shield_runes", RUNES_LIFE, EnchantingBlockingCues::shieldRunes);
        cues.cue("spell_ward", WARD_LIFE, EnchantingBlockingCues::spellWard);
        cues.cue("sigil_circle", CIRCLE_LIFE, EnchantingBlockingCues::sigilCircle);
    }

    static int tint(int kind) {
        return kind >= 0 && kind < KIND.length ? KIND[kind].packed() : VIOLET;
    }

    /** A pane of runes in the main enchantment's colour on the shield face, with a lick of flame for Fire Aspect. */
    static void shieldRunes(CueKit k) {
        Vec3 out = EnchantingPairCues.level(k.vector("dir", null), k.heading());
        int tint = tint(k.integer("kind", KIND.length));
        Vec3 face = k.anchor().add(out.multiply(SHIELD_OUT));
        double fade = GearMeshes.life(k, 3, 5) * k.nearCamera(face);
        if (fade > 0.0D) {
            double swell = 1.0D + 0.1D * Shells.ease((k.age() + 1.0D) / RUNES_LIFE);
            GearMeshes.face(k, 0, GearMeshes.WARD, SkillMaterial.BLOCKING_SLATE.packed(), face, out, 0.24D * swell, 0.3D * swell, 0.0D,
                    0.6D * fade);
            Vec3 across = CueKit.side(out);
            for (int glyph = 0; glyph < 2; glyph++) {
                double sign = glyph == 0 ? -1.0D : 1.0D;
                k.mesh(1 + glyph, WorldMeshes.card(GolemArt.GLYPH, face.add(out.multiply(0.01D)).add(across.multiply(sign * 0.09D)),
                        new double[]{0.08D * swell, 0.08D * swell}, new double[]{0.08D * swell, -0.08D * swell}).axis(Vec3.UP)
                        .across(across).tint(tint).alpha(0.9D * fade));
            }
            if (k.flag("flame")) {
                GearMeshes.face(k, 3, GearMeshes.FLAME, SkillMaterial.KINETICS_IMPACT.packed(), face.add(out.multiply(0.02D)), out, 0.0D,
                        0.2D * swell, 0.0D, 0.7D * fade);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.6D, 1.3D);
            if (k.flag("flame")) {
                k.cone(k.brush("minecraft:flame"), face, out, 30.0D, 4, 0.05D, 0.12D);
            }
        }
        if (k.at(1)) {
            k.sound("minecraft:block.anvil.land", 0.1D, 1.8D);
        }
    }

    /** A blocked spell flashes a rune pane and leaves its charges circling the rim; a release throws a ring of runes outward. */
    static void spellWard(CueKit k) {
        if (k.flag("release")) {
            burst(k);
            return;
        }
        Vec3 out = EnchantingPairCues.level(k.vector("dir", null), k.heading());
        Vec3 face = k.anchor().add(out.multiply(SHIELD_OUT));
        double fade = GearMeshes.life(k, 3, 5) * k.nearCamera(face);
        Vec3 across = CueKit.side(out);
        if (fade > 0.0D && k.age() < 8) {
            k.mesh(0, WorldMeshes.box(face, new Transform(Vec3.ZERO, EnchantingPairCues.facing(out),
                    new Vec3(0.5D, 0.5D, 0.01D), Quat.IDENTITY))
                    .tint(SkillMaterial.BLOCKING_GLASS.packed()).alpha(0.3D * fade));
            k.mesh(1, WorldMeshes.card(GolemArt.GLYPH, face.add(out.multiply(0.01D)), new double[]{0.17D, 0.17D},
                    new double[]{0.17D, -0.17D}).axis(Vec3.UP).across(across).tint(VIOLET).alpha(0.9D * fade));
        }
        int charges = Math.min(MAX_GLYPHS, Math.max(0, k.integer("charges", 0)));
        double hold = GearMeshes.life(k, 3, 5);
        for (int glyph = 0; glyph < charges && hold > 0.0D; glyph++) {
            double angle = k.age() * 0.35D + glyph * (Math.PI * 2.0D / MAX_GLYPHS);
            Vec3 at = k.anchor().add(0.0D, 0.05D + Math.sin(angle) * ORBIT, 0.0D).add(across.multiply(Math.cos(angle) * ORBIT));
            k.mesh(2 + glyph, WorldMeshes.card(GolemArt.GLYPH, at, new double[]{0.06D, 0.06D}, new double[]{0.06D, -0.06D})
                    .axis(Vec3.UP).across(across).tint(VIOLET).alpha(0.9D * hold));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.7D, 1.4D);
        }
    }

    private static void burst(CueKit k) {
        double reach = Math.max(1.0D, k.number("radius", 4.0D));
        Vec3 ground = k.ground();
        GearMeshes.shock(k, 0, GearMeshes.RIPPLE, VIOLET, ground, 0.4D, reach, 0, BURST_TICKS);
        GearMeshes.shock(k, 1, GolemArt.GLYPH, SkillMaterial.ENCHANTING_EXPERIENCE.packed(), ground.add(0.0D, 0.01D, 0.0D), 0.2D,
                reach * 0.7D, 1, BURST_TICKS);
        if (k.at(0)) {
            k.sound("minecraft:entity.evoker.cast_spell", 0.7D, 0.6D);
            k.ring(k.brush("minecraft:enchant"), k.anchor(), 0.8D, 12, 0.6D, 0.2D);
        }
    }

    /** A faint rune circle on the ground round the shield bearer, and the segment of it a flank hit struck flashing brighter. */
    static void sigilCircle(CueKit k) {
        Vec3 ground = k.ground();
        double fade = GearMeshes.life(k, 3, 6) * k.nearCamera(ground, 6.0D);
        Vec3 out = EnchantingPairCues.level(k.vector("dir", null), k.heading());
        if (fade > 0.0D) {
            double strength = Math.max(0.2D, Math.min(1.0D, k.number("cut", 0.3D) * 2.0D));
            k.mesh(0, GolemArt.runeDisc(ground.add(0.0D, 0.02D, 0.0D), Vec3.UP, CIRCLE_RADIUS - 0.18D, CIRCLE_RADIUS, k.age() * 0.04D,
                    VIOLET, 0.35D * fade));
            k.mesh(1, GolemArt.runeDisc(ground.add(out.multiply(CIRCLE_RADIUS * 0.5D)).add(0.0D, 0.03D, 0.0D), Vec3.UP, 0.0D, 0.45D,
                    -k.age() * 0.1D, SkillMaterial.ENCHANTING_EXPERIENCE.packed(), 0.6D * strength * fade));
        }
        if (k.at(0)) {
            k.arc(k.brush("minecraft:enchant"), ground, out, CIRCLE_RADIUS, 1.2D, 10, 0.0D, 0.15D);
            k.sound("minecraft:block.amethyst_block.hit", 0.5D, 1.2D);
        }
    }
}
