package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Golemancy: chaff bursting off a golem as its granary pays a hit, a fed golem
 * eating at the chest with a green glint on its hands, and straw golems rising from hay and shedding chaff as they walk.
 */
final class HerbalismGolemancyCues {
    private static final Id WHEAT = Id.minecraft("wheat");
    private static final Id HAY = Id.minecraft("hay_block");
    private static final int GRANARY_TICKS = 10;
    private static final int FED_TICKS = 100;
    private static final int STRAW_TICKS = 14;
    private static final double CHEST = 1.4D;
    private static final double HAND = 1.0D;
    private static final double HAND_SIDE = 0.55D;
    private static final int MOST_CHAFF = 6;

    private HerbalismGolemancyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("iron_granary", GRANARY_TICKS, HerbalismGolemancyCues::ironGranary);
        cues.timed("granary_fed", FED_TICKS, HerbalismGolemancyCues::granaryFed);
        cues.cue("straw_frame", STRAW_TICKS, HerbalismGolemancyCues::strawFrame);
    }

    /** Chaff husks puff off the golem's chest, one per crop paid, and an iron-grey ring tightens round them. */
    private static void ironGranary(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, CHEST, 0.0D);
        int husks = Math.max(1, Math.min(MOST_CHAFF, k.integer("paid", 1)));
        double fade = k.envelope(1, 6) * k.firstPersonFade(chest);
        double spread = Shells.ease(k.progress());
        for (int husk = 0; husk < husks; husk++) {
            Vec3 out = HerbalismArt.round(360.0D * husk / husks + 30.0D * spread);
            Vec3 at = chest.add(out.multiply(0.3D + 0.35D * spread)).add(0.0D, -0.4D * spread * spread, 0.0D);
            k.mesh(husk, HerbalismArt.leaf(at, out, Vec3.UP, 0.12D, SkillMaterial.HERBALISM_POLLEN.packed(), 0.85D * fade));
        }
        k.mesh(MOST_CHAFF, HerbalismArt.bead(chest, 0.18D * (1.0D - spread) + 0.05D, SkillMaterial.GOLEMANCY_IRON.packed(),
                0.35D * fade));
        if (k.at(0)) {
            k.scatter(k.item(WHEAT), chest, Math.min(4, husks), 0.2D, 0.05D);
            k.sound("minecraft:block.crop.break", 0.35D, 0.9D);
        }
    }

    /** A few chaff flecks drop at the chest as the golem eats; a faint green glint rides its hands while fed. */
    private static void granaryFed(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, CHEST, 0.0D);
        Vec3 across = CueKit.side(CueKit.flat(k.heading()));
        double fade = k.envelope(3, 8);
        double pulse = 0.75D + 0.25D * Math.sin(k.age() * 0.2D);
        for (int side = 0; side < 2; side++) {
            Vec3 hand = k.anchor().add(0.0D, HAND, 0.0D).add(across.multiply(side == 0 ? HAND_SIDE : -HAND_SIDE));
            k.mesh(side, HerbalismArt.bead(hand, 0.08D, SkillMaterial.HERBALISM_LEAF.packed(), 0.3D * fade * pulse
                    * k.firstPersonFade(hand)));
        }
        if (k.age() < 8 && k.every(2)) {
            k.point(k.item(WHEAT), chest.add(0.0D, 0.1D, 0.0D), new Vec3(0.0D, -0.05D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.composter.fill", 0.35D, 1.1D);
        }
    }

    /** Built: hay husks spin up round the rising body. Walking: a short trail of chaff at its heels and a soft step. */
    private static void strawFrame(CueKit k) {
        boolean built = k.flag("built");
        Vec3 feet = k.anchor().add(0.0D, 0.1D, 0.0D);
        double fade = k.envelope(2, 6) * k.firstPersonFade(feet);
        double rise = Shells.ease(k.progress());
        int husks = built ? MOST_CHAFF : 2;
        for (int husk = 0; husk < husks; husk++) {
            Vec3 out = HerbalismArt.round(360.0D * husk / husks + (built ? 120.0D * rise : 0.0D));
            double lift = built ? 1.6D * rise : 0.05D;
            Vec3 at = feet.add(out.multiply(built ? 0.5D : 0.25D + 0.1D * husk)).add(0.0D, lift, 0.0D);
            k.mesh(husk, HerbalismArt.leaf(at, out, Vec3.UP, 0.1D, SkillMaterial.HERBALISM_POLLEN.packed(), 0.8D * fade));
        }
        if (k.at(0)) {
            k.scatter(k.item(HAY), feet, built ? 8 : 2, built ? 0.4D : 0.15D, 0.03D);
            k.sound("minecraft:block.grass.step", built ? 0.8D : 0.4D, built ? 0.8D : 1.0D);
        }
    }
}
