package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The coded cues of the pair abilities Chronos leads with Axes. */
final class ChronosAxesPairCues {
    private static final int STROKE_TICKS = 10;
    private static final int ECHO_TICKS = 12;
    private static final int ECHO_LAND = 5;
    private static final double ECHO_FALL = 3.0D;
    private static final Id OAK_PLANKS = Id.minecraft("oak_planks");

    private ChronosAxesPairCues() {
    }

    static void register(CueSet cues) {
        cues.timed("return_stroke", STROKE_TICKS, ChronosAxesPairCues::returnStroke);
        cues.cue("echo_throw", ECHO_TICKS, ChronosAxesPairCues::echoThrow);
        cues.timed("petrified_bark_hold", 20, ChronosAxesPairCues::petrifiedBarkHold);
    }

    /**
     * Return Stroke: the axe's flight plays backward in a sepia streak from the struck creature to the thrower, and the
     * creature trails wood chips and amethyst dust as it slides in.
     */
    static void returnStroke(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 way = ChronosArt.path(k);
        Vec3 now = from.add(way.multiply(Math.min(1.0D, k.progress())));
        if (k.at(0)) {
            MeshArt.streak(k, ChronosArt.BLADE_BAND, from, from.add(way), 0.08D, 8, SkillMaterial.CHRONOS_SAND.packed());
            if (k.flag("lead")) {
                k.sound("minecraft:item.trident.return", 0.6D, 0.8D);
                k.sound("minecraft:block.wood.break", 0.5D, 0.6D);
            }
        }
        k.scatter(k.block(OAK_PLANKS), now, 1, 0.2D, 0.02D);
        k.scatter(k.dust(SkillMaterial.CHRONOS_AMETHYST, 0.7F), now, 1, 0.2D, 0.01D);
    }

    /**
     * Echo Throw: a pale amethyst axe falls onto the spot and the smash ring repeats in paler dust where it lands.
     */
    static void echoThrow(CueKit k) {
        Vec3 spot = k.anchor();
        int tint = SkillMaterial.CHRONOS_AMETHYST.packed();
        if (k.during(0, ECHO_LAND)) {
            double share = Math.min(1.0D, k.age() / (double) ECHO_LAND);
            Vec3 high = spot.add(0.0D, ECHO_FALL * (1.0D - share), 0.0D);
            Vec3 tail = high.add(0.0D, 0.8D, 0.0D);
            MeshArt.streak(k, ChronosArt.BLADE_BAND, tail, high, 0.07D, 2, tint);
        }
        if (k.at(ECHO_LAND)) {
            double radius = Math.max(0.5D, k.number("radius", 2.5D));
            MeshArt.ring(k, MeshArt.RIPPLE, spot, 0.3D, radius / 6.0D, 0.12D, 7, tint);
            k.ring(k.dust(SkillMaterial.CHRONOS_AMETHYST, 0.9F), spot.add(0.0D, 0.1D, 0.0D), radius * 0.5D, 14, 0.12D, 0.02D);
            k.sound("minecraft:item.trident.hit_ground", 0.4D, 1.4D);
            k.sound("minecraft:block.amethyst_block.hit", 0.7D, 1.2D);
        }
    }

    /** A cleaved creature held by Petrified Bark: a brief gray band round its middle that fades in and out. */
    static void petrifiedBarkHold(CueKit k) {
        Vec3 middle = k.anchor();
        double strength = k.envelope(3, 5);
        if (k.at(0)) {
            MeshArt.ring(k, MeshArt.BAND, middle, 0.45D, 0.0D, 0.06D, Math.max(4, k.lifetime()), SkillMaterial.AXES_STEEL.packed());
            k.scatter(k.dust(SkillMaterial.AXES_STEEL, 0.7F), middle, Math.max(1, (int) Math.round(4 * strength)), 0.3D, 0.01D);
            k.sound("minecraft:block.deepslate.hit", 0.4D, 0.7D);
        }
    }
}
