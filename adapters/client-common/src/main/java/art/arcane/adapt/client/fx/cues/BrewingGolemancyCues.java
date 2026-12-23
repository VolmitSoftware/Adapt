package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Brewing led by golemancy: potions that quicken a golem, flasks a golem carries and throws, and a mark the army converges on. */
final class BrewingGolemancyCues {
    private static final int FRAMES_LIFE = 20;
    private static final int FLASK_LIFE = 14;
    private static final double FLIGHT_TICKS = 10.0D;
    private static final double FLIGHT_ARC = 0.8D;
    private static final int SIEGE_LIFE = 30;
    private static final double[] JOINTS = {0.78D, 0.5D, 0.2D};

    private BrewingGolemancyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("quickened_frames", FRAMES_LIFE, BrewingGolemancyCues::quickenedFrames);
        cues.cue("flask_bearer", FLASK_LIFE, BrewingGolemancyCues::flaskBearer);
        cues.cue("siege_flask", SIEGE_LIFE, BrewingGolemancyCues::siegeFlask);
    }

    /**
     * A faint swirl of the boost's colour lifts off the golem's shoulders, waist and knees, one band a joint, each a
     * little behind the one above. Work boosts chime higher than strength or resistance.
     */
    static void quickenedFrames(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        String kind = k.args().text("kind", "work");
        double height = Math.max(0.8D, k.number("height", 2.7D));
        Vec3 at = k.anchor();
        double fade = k.firstPersonFade(at);
        if (k.at(0)) {
            k.sound("minecraft:block.copper_bulb.turn_on", 0.15D, "work".equals(kind) ? 1.7D : "resist".equals(kind) ? 1.2D : 0.9D);
        }
        double lift = Math.min(1.0D, k.age() / (double) FRAMES_LIFE);
        for (int joint = 0; joint < JOINTS.length; joint++) {
            double low = at.y() - height * 0.5D + height * JOINTS[joint];
            double turn = lift * 0.3D + joint * 0.1D;
            k.mesh(joint, WorldMeshes.band(MeshArt.BAND, new Vec3(at.x(), low + lift * 0.25D, at.z()), 0.4D + turn, -0.02D, 0.02D)
                    .segments(24).tint(BrewDrops.mix(potion, SkillMaterial.GOLEMANCY_COPPER, 0.25D))
                    .alpha(0.4D * k.envelope(3, 8) * fade));
        }
    }

    /**
     * Every loaded golem wears a thin ring of the flask's colour at the waist. Loading lowers a bottle into the golem's
     * chest; a throw lifts one over its arm, or lobs it along {@code flight} where the server draws no flying item.
     */
    static void flaskBearer(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        String kind = k.args().text("kind", "ring");
        Vec3 at = k.anchor();
        double fade = k.firstPersonFade(at);
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, at, 0.55D, -0.015D, 0.015D).segments(24)
                .tint(BrewDrops.mix(potion, SkillMaterial.GOLEMANCY_COPPER, 0.2D)).alpha(0.35D * k.envelope(3, 6) * fade));
        if ("ring".equals(kind)) {
            return;
        }
        boolean load = "load".equals(kind);
        if (k.at(0)) {
            k.sound(load ? "minecraft:item.bottle.fill" : "minecraft:entity.witch.throw", 0.5D, load ? 1.0D : 1.1D);
        }
        Vec3 flight = load ? null : k.vector("flight", null);
        if (flight != null) {
            double way = Math.min(1.0D, (k.age() + 1.0D) / FLIGHT_TICKS);
            Vec3 bottle = at.add(flight.multiply(way)).add(0.0D, FLIGHT_ARC * 4.0D * way * (1.0D - way), 0.0D);
            if (way < 1.0D) {
                k.mesh(1, WorldMeshes.lathe(MeshArt.BAND, bottle, new double[]{0.0D, 0.13D, 0.13D, 0.05D, 0.05D},
                                new double[]{0.0D, 0.0D, 0.2D, 0.27D, 0.36D})
                        .tint(BrewDrops.mix(potion, SkillMaterial.BREWING_GLASS, 0.2D)).alpha(0.9D));
            }
            return;
        }
        double travel = Math.min(1.0D, (k.age() + 1.0D) / 8.0D);
        double rise = load ? 0.9D * (1.0D - travel) : 0.9D * travel;
        Vec3 neck = at.add(load ? 0.0D : 0.2D * travel, rise, 0.0D);
        k.mesh(1, WorldMeshes.lathe(MeshArt.BAND, neck, new double[]{0.0D, 0.07D, 0.07D, 0.03D, 0.03D},
                        new double[]{0.0D, 0.0D, 0.12D, 0.16D, 0.22D}).tint(BrewDrops.mix(potion, SkillMaterial.BREWING_GLASS, 0.4D))
                .alpha(0.7D * k.envelope(2, 5) * fade));
    }

    /**
     * A marked creature wears a slow ring of the brew's colour at its feet that breathes outward, a held mark redrawn without the chime. A golem that takes the
     * order flashes two eyes in the potion colour and growls once.
     */
    static void siegeFlask(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        double width = Math.max(0.4D, k.number("width", 0.6D));
        double height = Math.max(0.5D, k.number("height", 1.8D));
        Vec3 at = k.anchor();
        double fade = k.firstPersonFade(at);
        String kind = k.args().text("kind", "mark");
        if ("eyes".equals(kind)) {
            if (k.at(0)) {
                k.sound("minecraft:entity.iron_golem.attack", 0.5D, 0.8D);
            }
            Vec3 forward = k.heading();
            Vec3 side = CueKit.side(forward);
            for (int eye = 0; eye < 2; eye++) {
                Vec3 centre = at.add(forward.multiply(width * 0.45D)).add(side.multiply((eye == 0 ? -1 : 1) * width * 0.18D));
                k.mesh(eye, WorldMeshes.sphere(MeshArt.BAND, centre, 0.07D, 6, 0.0D, 1.0D).segments(8)
                        .tint(BrewDrops.mix(potion, SkillMaterial.GOLEMANCY_RUNE, 0.5D)).alpha(0.9D * k.envelope(3, 6) * fade));
            }
            return;
        }
        double breathe = 0.5D + 0.5D * Math.sin(Math.PI * Math.min(1.0D, k.age() / (double) SIEGE_LIFE));
        Vec3 feet = new Vec3(at.x(), at.y() - height * 0.5D + 0.05D, at.z());
        k.mesh(2, WorldMeshes.band(MeshArt.BAND, feet, width * (0.9D + 0.2D * breathe), 0.0D, 0.05D).segments(28)
                .tint(potion.packed()).alpha(0.6D * k.envelope(3, 8) * fade));
        k.mesh(3, WorldMeshes.band(MeshArt.BAND, feet.add(0.0D, height * 0.9D, 0.0D), width * 0.6D, 0.0D, 0.04D).segments(20)
                .tint(potion.packed()).alpha(0.35D * k.envelope(3, 8) * fade));
        if (k.at(0) && "mark".equals(kind)) {
            k.sound("minecraft:block.beacon.power_select", 0.2D, 1.7D);
        }
    }
}
