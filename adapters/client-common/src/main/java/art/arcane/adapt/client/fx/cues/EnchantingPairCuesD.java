package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Enchanting leading Axes: the Sunder Rune detonation, Runic Hurl's cut, shred sigil and detonation, and the wood
 * flakes of a Ring Count swing. Rune ink carries the enchanted action, bark and steel the axe's result.
 */
final class EnchantingPairCuesD {
    static final int SUNDER_LIFE = 10;
    static final int HURL_LIFE = 8;
    static final int RING_LIFE = 8;
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Id STREAK = Shells.texture("streak");
    private static final Id CRACK = Shells.texture("crack");
    private static final Id OAK_LOG = Id.minecraft("oak_log");
    private static final int STEEL = SkillMaterial.AXES_STEEL.packed();
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();

    private EnchantingPairCuesD() {
    }

    static void register(CueSet cues) {
        cues.cue("sunder_rune", SUNDER_LIFE, EnchantingPairCuesD::sunderRune);
        cues.cue("runic_hurl", HURL_LIFE, EnchantingPairCuesD::runicHurl);
        cues.cue("ring_count", RING_LIFE, EnchantingPairCuesD::ringCount);
    }

    /**
     * A ring of rune glyphs in the axe's enchantment colour bursts out of the struck body and bark chips fly off it;
     * a splashed creature shows a smaller ring and no chips.
     */
    static void sunderRune(CueKit k) {
        Vec3 direction = EnchantingPairCues.level(k.vector("direction", null), k.heading());
        Rgb rune = k.color("rune", SkillMaterial.ENCHANTING_INK);
        boolean primary = k.flag("primary");
        Vec3 at = k.anchor();
        int glyphs = primary ? 6 : 3;
        double reach = (primary ? 0.8D : 0.45D) * Shells.ease(MotionArt.through(k, 0, 6));
        double strength = MotionArt.strength(k, 0, SUNDER_LIFE, 0.6D) * k.nearCamera(at);
        if (strength > 0.0D) {
            for (int glyph = 0; glyph < glyphs; glyph++) {
                double angle = glyph * (Math.PI * 2.0D / glyphs) + k.age() * 0.15D;
                Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
                Vec3 centre = at.add(out.multiply(0.2D + reach)).add(0.0D, (glyph % 2) * 0.05D, 0.0D);
                k.mesh(glyph, WorldMeshes.card(GLYPH, centre, new double[]{0.08D, 0.08D}, new double[]{0.08D, -0.08D})
                        .axis(Vec3.UP).across(CueKit.side(out)).tint(rune.packed()).alpha(0.9D * strength));
            }
        }
        if (primary) {
            Vec3 landing = k.groundAt(at);
            double floor = landing == null ? at.y() - 0.6D : landing.y();
            TradeArt.chipsOut(k, 8, at, direction.add(0.0D, 0.4D, 0.0D).normalize(), OAK_LOG,
                    TradeArt.Chips.settle(4, 0.16D, 0.06D, floor).size(0.06D, 0.1D), k.age(), SUNDER_LIFE - 1);
            if (k.at(0)) {
                k.cone(k.brush("adapt:glyph", "minecraft:enchant").tint(rune), at, direction, 60.0D, 3, 0.2D, 0.3D);
                k.sound("minecraft:item.axe.strip", 0.8D, 0.6D);
                k.sound("minecraft:entity.generic.explode", 0.15D, 1.4D);
            }
        }
    }

    /**
     * A rune-coloured streak cuts through the body along the axe's flight. A filled shred leaves a steel cracked-armor
     * sigil on the body; a detonation bursts the sigil open in rune light.
     */
    static void runicHurl(CueKit k) {
        Vec3 direction = EnchantingPairCues.level(k.vector("direction", null), k.heading());
        Rgb rune = k.color("rune", SkillMaterial.ENCHANTING_INK);
        boolean filled = k.flag("filled");
        boolean burst = k.flag("burst");
        Vec3 at = k.anchor();
        double fade = k.nearCamera(at);
        double cut = MotionArt.strength(k, 0, 6, 0.6D) * fade;
        if (cut > 0.0D) {
            double reach = 0.6D * Shells.ease(MotionArt.through(k, 0, 3));
            Vec3[] path = {direction.multiply(-reach), Vec3.ZERO, direction.multiply(reach)};
            k.mesh(0, WorldMeshes.ribbon(STREAK, at, path, new double[]{0.001D, 0.05D, 0.001D}).tint(rune.packed())
                    .alpha(0.9D * cut));
        }
        if (filled || burst) {
            double grow = burst ? 1.0D + 0.6D * Shells.ease(MotionArt.through(k, 1, 4)) : 1.0D;
            double sigil = MotionArt.strength(k, 1, HURL_LIFE - 1, burst ? 0.4D : 0.6D) * fade;
            if (sigil > 0.0D) {
                double half = 0.12D * grow;
                Vec3 face = at.add(direction.multiply(-0.3D));
                k.mesh(1, WorldMeshes.card(CRACK, face, new double[]{half, half}, new double[]{half, -half})
                        .axis(Vec3.UP).across(CueKit.side(direction)).tint(burst ? rune.packed() : STEEL).alpha(0.85D * sigil));
            }
        }
        if (k.at(0)) {
            if (burst) {
                k.scatter(k.brush("adapt:glyph", "minecraft:enchant").tint(rune), at, k.count(4), 0.3D, 0.05D);
                k.sound("minecraft:block.amethyst_cluster.break", 0.6D, 1.1D);
            } else {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.2D);
            }
        }
    }

    /** Flakes of the last felled wood shed along the swing with a thin ink line through them. */
    static void ringCount(CueKit k) {
        Vec3 direction = EnchantingPairCues.level(k.vector("direction", null), k.heading());
        Id wood = k.id("block", OAK_LOG);
        Vec3 at = k.anchor();
        Vec3 side = CueKit.side(direction);
        double fade = k.nearCamera(at);
        double line = MotionArt.strength(k, 0, 5, 0.6D) * fade;
        if (line > 0.0D) {
            double sweep = Shells.ease(MotionArt.through(k, 0, 3));
            Vec3[] arc = {side.multiply(0.5D).add(0.0D, 0.15D, 0.0D), direction.multiply(0.15D),
                    side.multiply(-0.5D * sweep).add(0.0D, -0.15D * sweep, 0.0D)};
            k.mesh(0, WorldMeshes.ribbon(STREAK, at, arc, new double[]{0.001D, 0.03D, 0.001D}).tint(INK).alpha(0.7D * line));
        }
        Vec3 landing = k.groundAt(at);
        double floor = landing == null ? at.y() - 0.6D : landing.y();
        TradeArt.chipsOut(k, 1, at, side.multiply(-1.0D).add(0.0D, 0.3D, 0.0D).normalize(), wood,
                TradeArt.Chips.settle(4, 0.12D, 0.05D, floor).size(0.05D, 0.08D), k.age(), RING_LIFE - 1);
        if (k.at(0)) {
            k.sound("minecraft:block.wood.hit", 0.35D, 0.9D);
        }
    }
}
