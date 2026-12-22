package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Seaborne leading Brewing: Rain Dilution washing or lifting a brew, Tipped Trident's dripping tines and splash, and
 * Cloudburst's raincloud. Water is the lead's material on the action, the potion's colour on the result.
 */
final class SeaborneBrewingCues {
    static final int WASH_TICKS = 14;
    static final int SPLASH_TICKS = 12;
    static final int TRIDENT_TICKS = 100;
    static final int CLOUD_TICKS = 64;
    private static final int WATER = SkillMaterial.SEABORNE_WATER.packed();
    private static final Rgb GLASS = SkillMaterial.BREWING_GLASS;
    private static final int CLOUD_GREY = 0xA9B2BC;
    private static final int CLOUD_LIGHT = 0xC8CFD6;
    private static final int BODY_SLOT = 0;
    private static final int RISE_SLOT = 1;
    private static final int RING_SLOT = 2;
    private static final int CROWN_SLOT = 4;
    private static final int CLOUD_SLOT = 0;
    private static final int GROUND_SLOT = 2;
    private static final int STREAK_SLOT = 3;
    private static final int STREAKS = 6;
    private static final double CLOUD_HEIGHT = 3.2D;
    private static final double GOLDEN_ANGLE = Math.PI * (3.0D - Math.sqrt(5.0D));

    private SeaborneBrewingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("rain_dilution", WASH_TICKS, SeaborneBrewingCues::rainDilution);
        cues.cue("tipped_trident", TRIDENT_TICKS, SeaborneBrewingCues::tippedTrident);
        cues.cue("tipped_splash", SPLASH_TICKS, SeaborneBrewingCues::tippedSplash);
        cues.cue("cloudburst", CLOUD_TICKS, SeaborneBrewingCues::cloudburst);
    }

    /**
     * Rain Dilution. A wash running down the body in water, with the washed effect's colour shed as drops, or a ring in
     * the brew's colour climbing the body as a buff rises a level.
     */
    static void rainDilution(CueKit k) {
        Rgb color = k.color("color", GLASS);
        Vec3 feet = k.anchor();
        double run = Shells.ease((k.age() + 1.0D) / 8.0D);
        double fade = k.envelope(3, 5) * k.firstPersonFade(feet.add(0.0D, 1.0D, 0.0D));
        if (k.flag("wash")) {
            ElementLooks.ring(k, BODY_SLOT, feet.add(0.0D, 1.9D * (1.0D - run), 0.0D), Vec3.UP, 0.55D, 0.1D, fade, WATER);
            if (k.at(0)) {
                k.scatter(k.dust(color, 0.9F), feet.add(0.0D, 1.2D, 0.0D), k.count(8), 0.35D, 0.02D);
                k.sound("minecraft:entity.player.splash", 0.3D, 1.6D);
            }
        }
        if (k.flag("rise")) {
            ElementLooks.ring(k, RISE_SLOT, feet.add(0.0D, 1.9D * run, 0.0D), Vec3.UP, 0.5D, 0.09D, fade, color.packed());
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.3D, 1.6D);
            }
        }
    }

    /** Tipped Trident in flight. A cord of the potion's colour trails the tines, and drops of it fall from them. */
    static void tippedTrident(CueKit k) {
        Rgb color = k.color("color", GLASS);
        Vec3 tip = k.anchor();
        Vec3 moving = k.motion();
        Vec3 along = moving.lengthSquared() > 1.0E-4D ? moving.normalize() : k.heading();
        double fade = k.envelope(3, 6) * k.firstPersonFade(tip);
        Looks.tether(k, 0, tip.subtract(along.multiply(0.9D)), tip, 0.035D, fade, color.packed());
        if (k.every(2)) {
            k.point(k.dust(color, 0.8F), tip.add(k.gauss(0.08D), 0.0D, k.gauss(0.08D)), new Vec3(0.0D, -0.05D, 0.0D));
        }
    }

    /**
     * Tipped Trident's splash. A crown of water throws up where the trident struck and the potion's colour spreads
     * over the ground out to the splash radius, with the glass breaking once.
     */
    static void tippedSplash(CueKit k) {
        Rgb color = k.color("color", GLASS);
        double radius = Math.max(0.5D, k.number("radius", 2.0D));
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
        double run = Shells.ease((k.age() + 1.0D) / 6.0D);
        ElementLooks.splash(k, CROWN_SLOT, floor, radius * 0.3D * run, 0.6D * run, k.envelope(1, 5));
        ElementLooks.ring(k, RING_SLOT, floor, Vec3.UP, 0.2D + (radius - 0.2D) * run, 0.12D, k.envelope(1, 5), color.packed());
        if (k.at(0)) {
            k.scatter(k.dust(color, 1.1F), k.anchor(), k.count(10), radius * 0.4D, 0.1D);
            k.sound("minecraft:block.glass.break", 0.5D, 1.4D);
        }
    }

    /**
     * Cloudburst. A low grey cloud hangs over the impact with rain falling from it in the potion's colour, the edge of
     * the rain marked on the ground; the server sends it again each round, so it stays while the cloud does.
     */
    static void cloudburst(CueKit k) {
        Rgb color = k.color("color", GLASS);
        double radius = Math.max(1.0D, k.number("radius", 5.0D));
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
        Vec3 top = floor.add(0.0D, CLOUD_HEIGHT, 0.0D);
        double fade = k.envelope(3, 6);
        ElementLooks.ring(k, CLOUD_SLOT, top, Vec3.UP, radius * 0.75D, radius * 0.5D, fade * 0.7D, CLOUD_GREY);
        ElementLooks.ring(k, CLOUD_SLOT + 1, top.add(0.0D, 0.15D, 0.0D), Vec3.UP, radius * 0.4D, radius * 0.3D, fade * 0.8D, CLOUD_LIGHT);
        Looks.wave(k, GROUND_SLOT, floor, radius, 0.35D, fade * 0.7D, color.packed());
        for (int streak = 0; streak < STREAKS; streak++) {
            double angle = streak * GOLDEN_ANGLE + k.seed() * 0.001D;
            double reach = radius * 0.85D * Math.sqrt((streak + 0.5D) / STREAKS);
            Vec3 at = new Vec3(Math.cos(angle) * reach, 0.0D, Math.sin(angle) * reach);
            Vec3 from = top.add(at);
            Vec3 to = floor.add(at);
            Looks.tether(k, STREAK_SLOT + streak, from, to, 0.02D, fade * 0.6D * k.firstPersonFade(to), color.packed());
        }
        if (k.every(2)) {
            double angle = k.random().nextDouble() * Math.PI * 2.0D;
            double reach = radius * Math.sqrt(k.random().nextDouble());
            Vec3 drop = top.add(Math.cos(angle) * reach, -0.2D, Math.sin(angle) * reach);
            k.point(k.dust(color, 0.8F), drop, new Vec3(0.0D, -0.5D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:weather.rain", 0.5D, 1.0D);
        }
    }
}
