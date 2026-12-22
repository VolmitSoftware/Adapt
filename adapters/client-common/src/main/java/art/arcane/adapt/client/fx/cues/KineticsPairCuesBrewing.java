package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Brewing mutation: Shattered Flask and Battle Brew. */
final class KineticsPairCuesBrewing {
    static final int FLASK_TICKS = 14;
    static final int BREW_TICKS = 12;
    private static final int FLASK_ROLL = 10;
    private static final int FLASK_FADE = 4;
    private static final int BREW_MOTES_MAX = 6;
    private static final Id GLASS = Id.minecraft("glass");
    private static final Id EDGE_RING = Shells.texture("edge_ring");

    private KineticsPairCuesBrewing() {
    }

    static void register(CueSet cues) {
        cues.cue("shattered_flask", FLASK_TICKS, KineticsPairCuesBrewing::shatteredFlask);
        cues.cue("battle_brew", BREW_TICKS, KineticsPairCuesBrewing::battleBrew);
    }

    /**
     * Shattered Flask, at the smashed creature's feet: the flask's color rolls out across the crater as a ground ring that
     * reaches the full radius in ten ticks and fades over four more, glass shards fly up from the break, and a lingering
     * potion leaves a thin edge ring at the full radius while the ring fades.
     */
    static void shatteredFlask(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        Rgb tint = k.color("tint", SkillMaterial.BREWING_GLASS);
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
        Looks.wave(k, 0, floor, 0.3D, radius, 0, FLASK_ROLL, FLASK_FADE, tint.packed());
        Looks.wave(k, 1, floor, 0.2D, radius * 0.6D, 1, FLASK_ROLL, FLASK_FADE, SkillMaterial.KINETICS_IMPACT.packed());
        if (k.flag("lingering") && k.age() >= FLASK_ROLL - 2) {
            double fade = Looks.strength(k, 1.0D, FLASK_FADE);
            k.mesh(2, Shells.ring(EDGE_RING, floor, radius).tint(tint.packed()).alpha(0.8D * fade));
        }
        if (k.at(0)) {
            Vec3 lift = k.at(0.0D, 0.4D, 0.0D);
            k.scatter(k.block(GLASS), lift, 8, 0.4D, 0.12D);
            k.cone(k.dust(tint, 1.1F), lift, Vec3.UP, 70.0D, 16, 0.08D, 0.25D);
            k.sound("minecraft:entity.splash_potion.break", 0.7D, 1.0D);
            k.sound("minecraft:block.glass.break", 0.4D, 1.4D);
        }
    }

    /**
     * Battle Brew, on the killer: the raised effect's color winds up the body as a swirl of light and one mote more for each level the effect now stands at, fading
     * in over three ticks and out over five, with a glass clink and a low brewing stand bubble.
     */
    static void battleBrew(CueKit k) {
        Rgb tint = k.color("tint", SkillMaterial.BREWING_GLASS);
        int motes = Math.clamp(k.integer("amplifier", 2) + 1, 2, BREW_MOTES_MAX);
        double strength = Looks.strength(k, 3.0D, 5.0D);
        Looks.swirl(k, 0, k.anchor(), 0.7D, 2.0D, k.age() * 0.4D, strength, tint.packed());
        double t = (k.age() + 1.0D) / k.lifetime();
        for (int mote = 0; mote < motes; mote++) {
            double angle = k.age() * 0.5D + mote * (Math.PI * 2.0D / motes);
            k.point(k.dust(tint, 0.8F), k.at(Math.cos(angle) * 0.55D, 0.2D + 1.6D * t, Math.sin(angle) * 0.55D),
                    Vec3.UP.multiply(0.02D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.glass.hit", 0.6D, 1.5D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.4D, 0.6D);
        }
    }
}
