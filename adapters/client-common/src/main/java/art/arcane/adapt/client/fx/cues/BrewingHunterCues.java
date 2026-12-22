package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Brewing paired with Hunter: a bottle that bends onto its prey, a cloud that draws monsters in, and a surge in the brews. */
final class BrewingHunterCues {
    private static final int HOMING_LIFE = 14;
    private static final int HOMING_THREAD = 8;
    private static final int PULL_LIFE = 10;
    private static final int LURE_ARMS = 3;
    private static final int LURE_PERIOD = 40;
    private static final int ADRENAL_LIFE = 12;

    private BrewingHunterCues() {
    }

    static void register(CueSet cues) {
        cues.cue("homing_draught", HOMING_LIFE, BrewingHunterCues::homingDraught);
        cues.timed("lure_cloud", 600, BrewingHunterCues::lureCloud);
        cues.cue("adrenal_brew", ADRENAL_LIFE, BrewingHunterCues::adrenalBrew);
    }

    /** The bottle locks on: a short blood-red thread runs from it to the prey and a ring opens where it turned. */
    static void homingDraught(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        Vec3 bottle = k.anchor();
        Vec3 prey = k.vector("to", bottle.add(k.heading()));
        if (k.at(0)) {
            k.sound("minecraft:entity.fox.sniff", 0.25D, 1.2D);
            MeshArt.streak(k, MeshArt.BAND, bottle, prey, 0.03D, HOMING_THREAD, SkillMaterial.HUNTER_BLOOD.packed());
        }
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, BrewDrops.mix(color, SkillMaterial.HUNTER_BLOOD, 0.5D), bottle, 0.1D, 0.7D, 0, 8);
    }

    /**
     * The cloud draws monsters in: rings of the cloud's colour slide inward along its floor, turning as they go, and
     * hold until it fades. A pull ping marks each monster taken in, with a thread to the middle.
     */
    static void lureCloud(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        if (k.flag("pull")) {
            Vec3 middle = k.vector("to", k.anchor());
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.growl", 0.2D, 1.4D);
                MeshArt.streak(k, MeshArt.BAND, k.anchor().add(0.0D, 0.5D, 0.0D), middle, 0.025D, PULL_LIFE,
                        BrewDrops.mix(color, SkillMaterial.HUNTER_BLOOD, 0.4D));
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        double fade = Math.min(Math.min(1.0D, (k.age() + 1.0D) / 8.0D), Math.max(0.0D, Math.min(1.0D, (ticks - k.age()) / 12.0D)));
        if (k.at(0)) {
            k.sound("minecraft:entity.fox.sniff", 0.3D, 0.8D);
        }
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
        for (int arm = 0; arm < LURE_ARMS; arm++) {
            double phase = ((k.age() + (double) LURE_PERIOD * arm / LURE_ARMS) % LURE_PERIOD) / LURE_PERIOD;
            double reach = radius * (1.0D - phase);
            double alpha = 0.5D * fade * Math.sin(Math.PI * phase);
            GearMeshes.swirl(k, arm, GearMeshes.SWIRL, color.packed(), floor, new Vec3(0.0D, 1.0D, 0.0D), Math.max(0.2D, reach), 0.35D,
                    k.age() * 0.08D + arm, alpha);
        }
    }

    /** The surge: a ring in the potion colours and one in blood red open round the body and fade. */
    static void adrenalBrew(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        Vec3 body = k.anchor().add(0.0D, 0.9D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.5D, 0.6D);
        }
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, SkillMaterial.HUNTER_BLOOD.packed(), body, 0.4D, 1.6D, 0, 8);
        GearMeshes.shock(k, 1, GearMeshes.SHOCK, color.packed(), body, 0.3D, 1.3D, 2, 8);
    }
}
