package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Trag'Oul and Brewing pair cues: Witch's Blood and Bloodwine. */
final class TragOulBrewingCues {
    private static final Rgb POTION = new Rgb(78, 120, 40);
    private static final Vec3 CHIP = new Vec3(0.05D, 0.05D, 0.05D);
    private static final int DRIP_STEP = 4;

    private TragOulBrewingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("witchs_blood", 12, TragOulBrewingCues::witchsBlood);
        cues.cue("bloodwine", 14, TragOulBrewingCues::bloodwine);
    }

    // Witch's Blood: while the blood carries a brew the hands let potion coloured drops fall, a few at a time. Each dose
    // is a ring in the brew's colour at the struck mob with a few glass-bright chips thrown off it.
    static void witchsBlood(CueKit k) {
        Rgb tint = k.color("tint", POTION);
        if (k.integer("phase", 0) == 0) {
            double floor = k.ground().y();
            for (int hand = 0; hand < 2; hand++) {
                Vec3 from = k.handPoint(hand == 0).add(0.0D, -0.1D, 0.0D);
                for (int drop = 0; drop < 2; drop++) {
                    int start = drop * DRIP_STEP + hand * 2;
                    TragOulArt.drop(k, hand * 2 + drop, from, floor, start, start + 8, 0.08D, tint.packed());
                }
            }
            if (k.at(0)) {
                k.scatter(k.dust(tint, 0.7F), k.handPoint(true), 2, 0.12D, 0.0D);
            }
            return;
        }
        double near = k.firstPersonFade(k.anchor());
        double rise = Shells.ease((k.age() + 1.0D) / 4.0D);
        ElementLooks.ring(k, 0, k.anchor(), Vec3.UP, 0.12D + 0.3D * rise, 0.08D, Shells.ease((k.lifetime() - k.age()) / 5.0D) * near,
                tint.packed());
        TragOulArt.pieces(k, 1, k.anchor(), null, 3, FxPiece.FRAGMENT, CHIP, SkillMaterial.BREWING_GLASS.packed(), 0.05D, 0.06D,
                80.0D, 0, 6, 11, near);
        if (k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.12D, 1.5D);
        }
    }

    // Bloodwine: a dark red swirl rises round the drinker for as long as the reservoir pays; the first one also lets a
    // brewing stand bubble once, and the second pass is the same swirl without a sound.
    static void bloodwine(CueKit k) {
        double held = Math.min(1.0D, 0.5D + 0.1D * k.integer("held", 1));
        double strength = 0.7D * held * Looks.strength(k, 4.0D, 6.0D) * k.firstPersonFade(k.anchor());
        Looks.swirl(k, 0, k.anchor(), 0.7D, 1.7D, k.age() * 0.08D, strength, TragOulArt.DARK_BLOOD);
        if (k.age() < 5) {
            k.scatter(k.dust(SkillMaterial.TRAGOUL_BLOOD, 0.8F), k.anchor().add(0.0D, 1.0D, 0.0D), 2, 0.45D, 0.0D);
        }
        if (k.integer("phase", 1) == 0 && k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.25D, 1.2D);
        }
    }
}
