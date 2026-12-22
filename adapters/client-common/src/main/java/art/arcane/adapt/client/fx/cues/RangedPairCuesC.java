package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Ranged's cues for the abilities of the Brewing pair that Vial Arrow does not draw. */
final class RangedPairCuesC {
    private static final int CONTAGION_TICKS = 18;
    private static final int RING_LENGTH = 12;
    private static final int RING_GAP = 2;
    private static final int MAX_RINGS = 4;
    private static final int TONIC_TICKS = 14;
    private static final int TONIC_RISE = 10;
    private static final int MAX_BANDS = 3;

    private RangedPairCuesC() {
    }

    static void register(CueSet cues) {
        cues.cue("contagion", CONTAGION_TICKS, RangedPairCuesC::contagion);
        cues.cue("battle_tonic", TONIC_TICKS, RangedPairCuesC::battleTonic);
    }

    /**
     * Contagion: the body pops in a crown of the effects' own colour with glass chips and swirl dust, and rings of that
     * colour run outward to the burst radius, one more ring behind the first for every link the chain has made.
     */
    static void contagion(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        int chain = Math.max(1, k.integer("chain", 1));
        int reached = Math.max(0, k.integer("reached", 0));
        Vec3 mid = k.anchor();
        if (k.at(0)) {
            k.scatter(k.dust(color, 1.0F), mid, 10 + Math.min(14, reached * 2), 0.3D, 0.15D);
            k.scatter(k.brush("adapt:ranged/glass_crack", "minecraft:crit"), mid, 6, 0.1D, 0.3D);
            k.sound("minecraft:entity.splash_potion.break", 0.8D, Math.min(1.5D, 0.9D + 0.1D * chain));
        }
        Vec3 floor = k.groundAt(mid);
        Vec3 ground = (floor == null ? mid.add(0.0D, -0.5D, 0.0D) : floor).add(0.0D, 0.05D, 0.0D);
        GearMeshes.crown(k, 0, GearMeshes.VEIL, color.packed(), ground, 0.15D, radius * 0.25D, 1.4D, 0, RING_LENGTH);
        int rings = Math.min(MAX_RINGS, chain);
        for (int ring = 0; ring < rings; ring++) {
            GearMeshes.shock(k, 1 + ring, GearMeshes.RIPPLE, color.packed(), ground, radius * 0.1D, radius * (1.0D - 0.15D * ring),
                    ring * RING_GAP, RING_LENGTH);
        }
    }

    /**
     * Battle Tonic: a faint band of the topped potion's colour rises round the archer from the knees to the head, one
     * band for each effect topped up, up to three, with a few motes drifting up after it.
     */
    static void battleTonic(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        double height = k.number("height", 1.8D);
        int bands = Math.min(MAX_BANDS, Math.max(1, k.integer("count", 1)));
        if (k.at(0)) {
            k.scatter(k.dust(color, 0.7F), k.at(0.0D, height * 0.4D, 0.0D), 4, 0.25D, 0.03D);
            k.sound("minecraft:item.bottle.fill", 0.3D, 1.4D);
        }
        for (int band = 0; band < bands; band++) {
            int into = k.age() - band * 2;
            if (into < 0 || into > TONIC_RISE) {
                continue;
            }
            double share = into / (double) TONIC_RISE;
            double lift = 0.3D + (height - 0.3D) * share;
            double alpha = 0.3D * Math.min(1.0D, (into + 1.0D) / 3.0D) * (1.0D - share * 0.6D);
            k.mesh(band, WorldMeshes.band(MeshArt.BAND, k.at(0.0D, lift, 0.0D), 0.45D, -0.1D, 0.1D).segments(18)
                    .tint(color.packed()).alpha(alpha));
        }
    }
}
