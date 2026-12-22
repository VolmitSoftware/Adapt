package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Seaborne leading Discovery: Sonar Trident's ripples spreading from the impact, Tide of Knowledge's shimmer on the
 * collector's ward, and Taught Tines' book glyph over a struck creature.
 */
final class SeaborneDiscoveryCues {
    static final int SONAR_TICKS = 30;
    static final int SHIMMER_TICKS = 14;
    static final int GLYPH_TICKS = 16;
    private static final int WATER = SkillMaterial.SEABORNE_WATER.packed();
    private static final int BRASS = SkillMaterial.DISCOVERY_BRASS.packed();
    private static final int RIPPLES = 3;
    private static final int RIPPLE_GAP = 5;
    private static final int RIPPLE_RUN = 16;
    private static final double RIPPLE_REACH = 6.0D;
    private static final double HEART_HEIGHT = 1.0D;
    private static final int SHIMMER_SLOT = 0;
    private static final int GLYPH_SLOT = 0;

    private SeaborneDiscoveryCues() {
    }

    static void register(CueSet cues) {
        cues.cue("sonar_trident", SONAR_TICKS, SeaborneDiscoveryCues::sonarTrident);
        cues.cue("tide_of_knowledge", SHIMMER_TICKS, SeaborneDiscoveryCues::tideOfKnowledge);
        cues.cue("taught_tines", GLYPH_TICKS, SeaborneDiscoveryCues::taughtTines);
    }

    /**
     * Three ripples of water light run out over the ground from the impact, one after another, ahead of a muffled
     * ping. The ripples reach a fixed few blocks whatever the scan radius, so the picture stays readable.
     */
    static void sonarTrident(CueKit k) {
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
        double reach = Math.min(RIPPLE_REACH, Math.max(2.0D, k.number("radius", RIPPLE_REACH) * 0.25D));
        double fade = k.envelope(3, 8);
        for (int ripple = 0; ripple < RIPPLES; ripple++) {
            int age = k.age() - ripple * RIPPLE_GAP;
            if (age < 0 || age > RIPPLE_RUN) {
                continue;
            }
            double run = Shells.ease((age + 1.0D) / RIPPLE_RUN);
            Looks.wave(k, ripple, floor, reach * run, 0.3D, fade * (1.0D - run * 0.6D) * 0.7D, WATER);
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:bubble"), k.anchor(), k.count(6), 0.4D, 0.04D);
            k.sound("minecraft:block.conduit.ambient.short", 0.7D, 0.7D);
        }
    }

    /** A ring of water light climbs the collector's body to the hearts while bright motes drift off it. */
    static void tideOfKnowledge(CueKit k) {
        Vec3 feet = k.anchor().add(0.0D, -HEART_HEIGHT, 0.0D);
        double run = Shells.ease((k.age() + 1.0D) / 8.0D);
        Vec3 at = feet.add(0.0D, 0.3D + 1.2D * run, 0.0D);
        double fade = k.envelope(3, 6) * k.firstPersonFade(at);
        ElementLooks.ring(k, SHIMMER_SLOT, at, Vec3.UP, 0.5D, 0.08D, fade * 0.8D, WATER);
        if (k.every(3)) {
            k.point(k.dust(SkillMaterial.SEABORNE_WATER, 0.7F), at.add(k.gauss(0.3D), 0.0D, k.gauss(0.3D)), new Vec3(0.0D, 0.04D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.7D);
        }
    }

    /** A band of brass rune light turns over the creature's head, with a page turn when the throw is critical. */
    static void taughtTines(CueKit k) {
        boolean critical = k.flag("critical");
        double rise = Shells.ease((k.age() + 1.0D) / k.lifetime());
        double fade = k.envelope(3, 6);
        k.mesh(GLYPH_SLOT, Shells.hoop(Shells.texture("rune_band"), k.at(0.0D, 0.25D * rise, 0.0D), critical ? 0.6D : 0.4D)
                .turn(k.age() * 0.06D).tint(BRASS).alpha(fade * (critical ? 0.9D : 0.5D)));
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:enchant"), k.anchor(), k.count(critical ? 10 : 4), 0.4D, 0.1D);
            if (critical) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 1.1D);
            }
        }
    }
}
