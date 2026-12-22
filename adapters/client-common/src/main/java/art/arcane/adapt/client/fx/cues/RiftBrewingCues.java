package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Rift's coded cues for True Pour, Slow Drip and Left Behind. */
final class RiftBrewingCues {
    private static final int POUR_LIFE = 16;
    private static final int POUR_IN = 3;
    private static final int POUR_OUT = 5;
    private static final int DRIP_LIFE = 12;
    private static final int LEFT_LIFE = 14;
    private static final double SEAM_HEIGHT = 1.6D;
    private static final double SEAM_WIDTH = 0.6D;
    private static final double MAX_RING = 8.0D;

    private RiftBrewingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("true_pour", POUR_LIFE, RiftBrewingCues::truePour);
        cues.cue("slow_drip", DRIP_LIFE, RiftBrewingCues::slowDrip);
        cues.cue("left_behind", LEFT_LIFE, RiftBrewingCues::leftBehind);
    }

    /**
     * A bottle thrown through a rift. At the hand ({@code hand}) a small violet tear opens. Where a player stands in
     * the splash ({@code warn}) a violet ring of {@code radius} swells on the ground for the length of the warning.
     * Where the bottle breaks a tear opens and the potion's {@code color} swirls out of it.
     */
    static void truePour(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        int violet = SkillMaterial.RIFT_VIOLET.packed();
        if (k.flag("hand")) {
            Vec3 facing = RiftArt.unit(CueKit.flat(k.look()), k.heading());
            if (k.at(0)) {
                RiftArt.tear(k, k.anchor(), facing, SEAM_HEIGHT * 0.5D, SEAM_WIDTH * 0.6D, 1.0D, violet);
            }
            return;
        }
        if (k.flag("warn")) {
            double radius = Math.max(1.0D, Math.min(MAX_RING, k.number("radius", 4.0D)));
            double open = k.envelope(POUR_IN, POUR_OUT);
            if (open > 0.0D) {
                Vec3 floor = k.at(0.0D, 0.05D, 0.0D);
                RiftArt.floorTear(k, floor, k.heading(), radius * 2.0D, radius * 2.0D, open * 0.9D);
            }
            if (k.every(4)) {
                k.ring(k.dust(SkillMaterial.RIFT_VIOLET, 0.8F), k.at(0.0D, 0.1D, 0.0D), radius, 14, 0.0D, 0.02D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.resonate", 0.6D, 0.6D);
            }
            return;
        }
        Vec3 facing = RiftArt.unit(CueKit.flat(k.look()), k.heading());
        if (k.at(0)) {
            RiftArt.tear(k, k.at(0.0D, SEAM_HEIGHT * 0.5D, 0.0D), facing, SEAM_HEIGHT, SEAM_WIDTH, 1.0D, violet);
        }
        if (k.at(1)) {
            k.scatter(k.dust(color, 1.0F), k.at(0.0D, 0.6D, 0.0D), 10, 0.5D, 0.05D);
        }
    }

    /**
     * A bottle is drawn: a small violet tear opens above the head and one drop in the bottle's {@code color} falls
     * from it past the face.
     */
    static void slowDrip(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        Vec3 facing = RiftArt.unit(CueKit.flat(k.look()), k.heading());
        Vec3 top = k.at(0.0D, 2.5D, 0.0D);
        if (k.at(0)) {
            RiftArt.tear(k, top, facing, 0.4D, 0.25D, 1.0D, SkillMaterial.RIFT_VIOLET.packed());
            k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.6D);
        }
        if (k.during(1, 6)) {
            k.point(k.dust(color, 0.7F), top.add(0.0D, -0.3D * (k.age() - 1), 0.0D), new Vec3(0.0D, -0.05D, 0.0D));
        }
    }

    /**
     * The blink peels the effects off the player: swirls in their {@code color} rise at the departure and hang
     * ({@code count} of them bigger), then at each creature that takes them ({@code land}) they sink in.
     */
    static void leftBehind(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        if (k.flag("land")) {
            if (k.at(0)) {
                k.scatter(k.dust(color, 1.0F), k.anchor(), 6, 0.3D, 0.01D);
                k.sound("minecraft:entity.splash_potion.break", 0.5D, 0.9D);
            }
            if (k.during(1, 5)) {
                k.point(k.dust(color, 0.8F), k.anchor().add(0.0D, 0.4D - 0.1D * k.age(), 0.0D), new Vec3(0.0D, -0.03D, 0.0D));
            }
            return;
        }
        int clouds = Math.max(1, Math.min(6, k.integer("count", 1))) + 2;
        if (k.at(0)) {
            Vec3 facing = RiftArt.unit(CueKit.flat(k.look()), k.heading());
            RiftArt.tear(k, k.anchor(), facing, 1.4D, 0.5D, 1.0D, SkillMaterial.RIFT_VIOLET.packed());
            k.sound("minecraft:entity.splash_potion.break", 0.7D, 0.7D);
        }
        if (k.during(0, 10)) {
            k.scatter(k.dust(color, 1.1F), k.anchor(), clouds, 0.45D, 0.0D);
        }
    }
}
