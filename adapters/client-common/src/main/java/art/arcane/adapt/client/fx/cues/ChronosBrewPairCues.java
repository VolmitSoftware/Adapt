package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Chronos leads with Brewing: Aged Proof, Steeped Bomb's pulse and Ripened Venom. */
final class ChronosBrewPairCues {
    static final int AGED_PROOF_TICKS = 12;
    static final int STEEPED_PULSE_TICKS = 12;
    static final int RIPENED_VENOM_TICKS = 16;
    private static final int SPIRAL_POINTS = 12;

    private ChronosBrewPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("aged_proof", AGED_PROOF_TICKS, ChronosBrewPairCues::agedProof);
        cues.cue("steeped_bomb_pulse", STEEPED_PULSE_TICKS, ChronosBrewPairCues::steepedPulse);
        cues.cue("ripened_venom", RIPENED_VENOM_TICKS, ChronosBrewPairCues::ripenedVenom);
    }

    /**
     * Aged Proof: the off-hand potion swirls darker. A tight spiral of the potion's colour, deepened, winds up round the
     * bottle while a small brass dial closes on it and a few brass glints drop; the stand's brew and a chime mark the cork.
     */
    static void agedProof(CueKit k) {
        Vec3 bottle = k.anchor();
        Rgb potion = darker(k.color("color", SkillMaterial.BREWING_GLASS), 0.55D);
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.4D);
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.2D);
            ChronosArt.closing(k, bottle.add(0.0D, -0.05D, 0.0D), 0.3D, 12, 0.02D);
        }
        double t = Math.min(1.0D, (k.age() + 0.5D) / AGED_PROOF_TICKS);
        double fade = t < 0.6D ? 0.85D : 0.85D * (1.0D - t) / 0.4D;
        k.mesh(0, spiral(bottle.add(0.0D, -0.12D, 0.0D), 0.09D, 0.26D, 1.5D, k.age() * 0.5D, 0.025D)
                .tint(potion.packed()).alpha(Math.max(0.0D, fade)));
        if (k.at(3) || k.at(6)) {
            ChronosArt.grain(k, SkillMaterial.CHRONOS_BRASS, bottle.add(0.0D, 0.18D, 0.0D), new Vec3(0.0D, 0.01D, 0.0D));
        }
    }

    /**
     * Steeped Bomb's pulse: a thin ring of a steeped potion's colour runs in from the field's rim to its middle and thins
     * away. The first ring of a pulse carries a soft splash.
     */
    static void steepedPulse(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 4.0D));
        Rgb potion = k.color("color", SkillMaterial.BREWING_GLASS);
        if (k.at(0) && k.flag("sound")) {
            k.sound("minecraft:entity.splash_potion.break", 0.25D, 1.3D);
        }
        double t = Math.min(1.0D, (k.age() + 0.5D) / STEEPED_PULSE_TICKS);
        double r = Math.max(0.2D, radius * (1.0D - t));
        double fade = t < 0.2D ? t / 0.2D : (1.0D - t) / 0.8D;
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, k.anchor(), Math.max(0.05D, r - 0.08D), r).segments(48)
                .tint(potion.packed()).alpha(0.7D * Math.max(0.0D, fade)));
    }

    /**
     * Ripened Venom: the whole course bursts. A short spiral rises off the mob, turning from the venom's colour to rot
     * as it climbs, with sand grains shed from it and a dry crackle.
     */
    static void ripenedVenom(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        Rgb venom = k.color("from", SkillMaterial.BREWING_VAPOUR);
        Rgb rot = k.color("to", SkillMaterial.CHRONOS_SAND);
        if (k.at(0)) {
            k.sound("minecraft:block.sculk.break", 0.6D, 0.7D);
        }
        double t = Math.min(1.0D, (k.age() + 0.5D) / RIPENED_VENOM_TICKS);
        Rgb tone = mix(venom, rot, k.flag("wither") ? Math.min(1.0D, 0.5D + t) : t);
        Vec3 base = k.anchor().add(0.0D, height * (0.15D + 0.35D * t), 0.0D);
        double fade = t < 0.25D ? t / 0.25D : (1.0D - t) / 0.75D;
        k.mesh(0, spiral(base, 0.35D, height * 0.5D, 1.25D, k.age() * 0.4D, 0.04D)
                .tint(tone.packed()).alpha(0.8D * Math.max(0.0D, fade)));
        if (k.at(4) || k.at(8)) {
            ChronosArt.grain(k, SkillMaterial.CHRONOS_SAND, base.add(0.0D, height * 0.4D, 0.0D), Vec3.ZERO);
        }
    }

    /** A rising helix of {@code turns} round {@code base}, {@code radius} wide and {@code rise} tall. */
    private static WorldMeshes.Mesh spiral(Vec3 base, double radius, double rise, double turns, double phase, double width) {
        Vec3[] path = new Vec3[SPIRAL_POINTS];
        double[] widths = new double[SPIRAL_POINTS];
        for (int i = 0; i < SPIRAL_POINTS; i++) {
            double u = i / (double) (SPIRAL_POINTS - 1);
            double angle = phase + u * turns * Math.PI * 2.0D;
            double r = radius * (1.0D - 0.4D * u);
            path[i] = new Vec3(Math.cos(angle) * r, rise * u, Math.sin(angle) * r);
            widths[i] = width * (0.4D + 0.6D * Math.sin(Math.PI * u));
        }
        return WorldMeshes.ribbon(MeshArt.BAND, base, path, widths);
    }

    private static Rgb darker(Rgb colour, double keep) {
        return new Rgb((int) (colour.red() * keep), (int) (colour.green() * keep), (int) (colour.blue() * keep));
    }

    private static Rgb mix(Rgb from, Rgb to, double t) {
        double s = Math.max(0.0D, Math.min(1.0D, t));
        return new Rgb((int) Math.round(from.red() + (to.red() - from.red()) * s),
                (int) Math.round(from.green() + (to.green() - from.green()) * s),
                (int) Math.round(from.blue() + (to.blue() - from.blue()) * s));
    }
}
