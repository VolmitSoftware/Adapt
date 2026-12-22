package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Golemancy: Storm Charge's arcs, Riptide Muster's surge and Bosun's Heave's throw. */
final class SeaborneGolemancyCues {
    static final int CHARGE_TICKS = 10;
    static final int MUSTER_TICKS = 16;
    static final int HEAVE_TICKS = 14;
    private static final int WIND_UP = 0;
    private static final int THROW = 1;

    private SeaborneGolemancyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("storm_charge", CHARGE_TICKS, SeaborneGolemancyCues::stormCharge);
        cues.cue("riptide_muster", MUSTER_TICKS, SeaborneGolemancyCues::riptideMuster);
        cues.cue("bosuns_heave", HEAVE_TICKS, SeaborneGolemancyCues::bosunsHeave);
    }

    /**
     * Storm Charge. A blue bolt cracks from the golem's chest to the mob it struck; a copper golem's patina lights in a
     * turquoise ring round its chest that fades with the arc.
     */
    static void stormCharge(CueKit k) {
        double height = k.number("height", 2.7D);
        Vec3 chest = k.at(0.0D, height * 0.65D, 0.0D);
        Vec3 to = k.vector("to", chest.add(0.0D, 0.0D, 2.0D));
        ElementLooks.bolt(k, 0, chest, to, 0.04D, ElementLooks.strike(k, 2) * k.firstPersonFade(chest),
                SkillMaterial.SEABORNE_WATER.packed());
        if (k.flag("copper")) {
            double glow = k.envelope(1, 6);
            ElementLooks.ring(k, ElementLooks.BOLT_SLOTS, chest.subtract(new Vec3(0.0D, 0.15D, 0.0D)), Vec3.UP,
                    0.45D + 0.1D * Shells.ease((k.age() + 1.0D) / 4.0D), 0.07D, glow, SkillMaterial.GOLEMANCY_RUNE.packed());
        }
        if (k.at(0)) {
            k.scatter(k.brush("adapt:shock_arc", "minecraft:electric_spark"), to, k.count(5), 0.3D, 0.06D);
            k.sound("minecraft:block.copper.place", 0.5D, 1.3D);
        }
        if (k.at(2) && k.flag("copper")) {
            k.scatter(k.dust(SkillMaterial.GOLEMANCY_RUNE, 0.8F), chest, k.count(4), 0.35D, 0.02D);
        }
    }

    /**
     * Riptide Muster. At launch a foam ring opens at the golem's feet and a water cord streaks from it toward the landing
     * spot; at the landing a splash ring kicks out across the shove radius with a copper dust accent.
     */
    static void riptideMuster(CueKit k) {
        if (k.flag("land")) {
            double radius = k.number("radius", 3.0D);
            Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
            double run = Shells.ease((k.age() + 1.0D) / 6.0D);
            ElementLooks.ring(k, 0, floor, Vec3.UP, 0.3D + (radius - 0.3D) * run, 0.14D, k.envelope(1, 8) * k.firstPersonFade(floor),
                    SkillMaterial.SEABORNE_WATER.packed());
            ElementLooks.ring(k, 1, floor.add(0.0D, 0.03D, 0.0D), Vec3.UP, 0.2D + (radius * 0.6D - 0.2D) * run, 0.08D,
                    k.envelope(1, 6), SkillMaterial.SEABORNE_FOAM.packed());
            if (k.at(0)) {
                k.scatter(k.brush("minecraft:splash"), floor, k.count(10), radius * 0.4D, 0.2D);
                k.scatter(k.dust(SkillMaterial.GOLEMANCY_COPPER, 0.8F), floor.add(0.0D, 0.3D, 0.0D), k.count(3), 0.4D, 0.02D);
                k.sound("minecraft:entity.player.splash", 0.6D, 0.9D);
            }
            return;
        }
        double height = k.number("height", 2.7D);
        Vec3 body = k.at(0.0D, height * 0.5D, 0.0D);
        Vec3 to = k.vector("to", body.add(0.0D, 0.0D, 4.0D));
        Vec3 along = to.subtract(body);
        Vec3 heading = along.lengthSquared() > 1.0E-6D ? along.normalize() : Vec3.UP;
        double fade = k.envelope(1, 8) * k.firstPersonFade(body);
        Looks.tether(k, 0, body.subtract(heading.multiply(2.2D)), body, 0.09D, fade, SkillMaterial.SEABORNE_WATER.packed());
        ElementLooks.ring(k, 1, k.ground().add(0.0D, 0.05D, 0.0D), Vec3.UP, 0.4D + 0.8D * Shells.ease((k.age() + 1.0D) / 5.0D),
                0.1D, k.envelope(1, 5), SkillMaterial.SEABORNE_FOAM.packed());
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:splash"), body, k.count(8), 0.5D, 0.12D);
            k.scatter(k.brush("minecraft:bubble_pop"), body, k.count(4), 0.4D, 0.02D);
            k.sound("minecraft:item.trident.riptide_1", 0.5D, 1.2D);
        }
    }

    /**
     * Bosun's Heave. The wind-up draws a copper-rimmed water band round the golem's chest as its arms go up; the throw
     * runs a water cord from the golem to the player; the landing lays a shock ring on the ground with the cracked
     * ground block thrown up.
     */
    static void bosunsHeave(CueKit k) {
        int phase = k.integer("phase", WIND_UP);
        if (phase == WIND_UP) {
            double height = k.number("height", 2.7D);
            Vec3 chest = k.at(0.0D, height * 0.65D, 0.0D);
            double rise = Shells.ease((k.age() + 1.0D) / 6.0D);
            ElementLooks.ring(k, 0, chest, Vec3.UP, 0.7D - 0.25D * rise, 0.08D, k.envelope(2, 5), SkillMaterial.GOLEMANCY_COPPER.packed());
            ElementLooks.ring(k, 1, chest.add(0.0D, 0.12D, 0.0D), Vec3.UP, 0.7D - 0.25D * rise, 0.05D, k.envelope(2, 5),
                    SkillMaterial.SEABORNE_WATER.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.iron_golem.attack", 0.8D, 0.8D);
            }
            return;
        }
        if (phase == THROW) {
            double height = k.number("height", 2.7D);
            Vec3 chest = k.at(0.0D, height * 0.65D, 0.0D);
            Vec3 to = k.vector("to", chest.add(0.0D, 0.0D, 2.0D));
            double fade = k.envelope(1, 6) * k.firstPersonFade(to);
            Looks.tether(k, 2, chest, to, 0.08D, fade, SkillMaterial.SEABORNE_WATER.packed());
            if (k.at(0)) {
                k.scatter(k.brush("minecraft:splash"), chest, k.count(8), 0.5D, 0.12D);
                k.sound("minecraft:item.trident.riptide_1", 0.9D, 1.0D);
            }
            return;
        }
        double radius = k.number("radius", 2.5D);
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
        double run = Shells.ease((k.age() + 1.0D) / 5.0D);
        ElementLooks.ring(k, 0, floor, Vec3.UP, 0.3D + (radius - 0.3D) * run, 0.14D, k.envelope(1, 6) * k.firstPersonFade(floor),
                SkillMaterial.GOLEMANCY_COPPER.packed());
        if (k.at(0)) {
            Id block = k.id("block", Id.minecraft("stone"));
            k.scatter(k.block(block), floor.add(0.0D, 0.1D, 0.0D), k.count(14), radius * 0.5D, 0.18D);
            k.sound("minecraft:item.trident.hit_ground", 0.9D, 0.8D);
        }
    }
}
