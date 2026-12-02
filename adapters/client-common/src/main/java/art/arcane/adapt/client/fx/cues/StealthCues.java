package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;

/**
 * Stealth's coded cues. Shade swaps and steps draw from where the player was toward where it lands; drawn-in cues play
 * on the receiver with {@code dx}, {@code dy}, {@code dz} pointing at the source, and their motes travel the gap.
 */
public final class StealthCues {
    private static final Rgb SHADE = new Rgb(72, 58, 112);
    private static final Rgb BLOOD = new Rgb(150, 24, 30);
    private static final Rgb EMBER = new Rgb(236, 120, 40);
    private static final Rgb CHI = new Rgb(120, 200, 190);
    private static final Rgb BOND = new Rgb(232, 140, 160);
    private static final Rgb CRUMB = new Rgb(150, 128, 96);
    private static final Rgb LEAF = new Rgb(96, 168, 72);
    private static final Rgb BUBBLE = new Rgb(150, 200, 240);
    private static final double FEET = -0.95D;

    private StealthCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("swap", 14, StealthCues::swap);
        cues.cue("swap_land", 16, StealthCues::swapLand);
        cues.cue("shadow_step", 12, StealthCues::shadowStep);
        cues.cue("veil_enter", 14, StealthCues::veilEnter);
        cues.cue("veil_break", 12, StealthCues::veilBreak);
        cues.cue("decoy_split", 16, StealthCues::decoySplit);
        cues.cue("decoy_dissolve", 20, StealthCues::decoyDissolve);
        cues.cue("assassinate", 8, StealthCues::assassinate);
        cues.cue("pellet_burst", 16, StealthCues::pelletBurst);
        cues.cue("smoke_cloud", 1200, StealthCues::smokeCloud);
        cues.cue("smoke_trail", 20, StealthCues::smokeTrail);
        cues.cue("umbral_recovery", 14, (CueKit k) -> drawIn(k, k.brush("adapt:umbra_wisp"), k.brush("adapt:shade"), SHADE, "minecraft:particle.soul_escape"));
        cues.cue("umbral_blood", 14, (CueKit k) -> drawIn(k, k.brush("adapt:blood_mote"), k.brush("adapt:blood_drop"), BLOOD, "minecraft:entity.generic.drink"));
        cues.cue("crouched_ember", 14, (CueKit k) -> drawIn(k, k.brush("adapt:shade"), k.brush("adapt:ember"), EMBER, "minecraft:block.fire.extinguish"));
        cues.cue("den_meal", 14, (CueKit k) -> drawIn(k, k.brush("adapt:shade"), k.brush("adapt:bond", "minecraft:heart"), BOND, "minecraft:entity.generic.eat"));
        cues.cue("quiet_recovery", 14, (CueKit k) -> drawIn(k, k.brush("adapt:umbra_wisp"), k.brush("adapt:chi"), CHI, "minecraft:entity.player.breath"));
        cues.cue("sneak_rations", 14, (CueKit k) -> drawIn(k, k.brush("adapt:shade"), k.brush("adapt:rock_chip"), CRUMB, "minecraft:entity.generic.eat"));
        cues.cue("umbral_refill", 14, (CueKit k) -> drawIn(k, k.brush("adapt:shade"), k.brush("adapt:umbra_wisp"), SHADE, "minecraft:block.brewing_stand.brew"));
        cues.cue("growth", 14, (CueKit k) -> drawIn(k, k.brush("adapt:leaf_fall"), k.brush("adapt:sprout"), LEAF, "minecraft:block.azalea_leaves.place"));
        cues.cue("held_breath", 16, StealthCues::heldBreath);
        StealthDetailCues.register(cues);
    }

    /** Where the cue reaches: the anchor plus the {@code dx}, {@code dy}, {@code dz} offset. */
    private static Vec3 reach(CueKit k) {
        return k.anchor().add(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
    }

    private static Vec3 feet(CueKit k, Vec3 chest) {
        return chest.add(0.0D, FEET, 0.0D);
    }

    /** A shade ribbon unrolled from the origin to the landing, an ink ring breaking outward under the origin. */
    private static void swap(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = reach(k);
        Vec3 path = to.subtract(from);
        double length = path.length();
        Vec3 along = length < 1.0E-4D ? Vec3.UP : path.multiply(1.0D / length);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.7D, 1.5D);
            k.ring(k.brush("adapt:ink"), feet(k, from), 0.3D, 12, 0.12D, 0.0D);
            k.cone(k.brush("adapt:umbra_wisp"), from, along, 25.0D, 6, 0.15D, 0.35D);
        }
        if (k.during(0, 5)) {
            double head = Math.min(1.0D, (k.age() + 1) / 6.0D);
            double tail = Math.max(0.0D, head - 0.45D);
            Vec3 start = from.add(path.multiply(tail));
            Vec3 end = from.add(path.multiply(head));
            k.line(k.brush("adapt:shade_ribbon"), start, end, 8, along.multiply(0.05D));
        }
        if (k.during(4, 13) && k.every(2)) {
            double fade = k.envelope(1, 8);
            int motes = k.count(6, fade);
            for (int i = 0; i < motes; i++) {
                Vec3 on = from.add(path.multiply(k.random().nextDouble()));
                k.point(k.brush("adapt:shade"), on.add(k.gauss(0.12D), k.gauss(0.12D), k.gauss(0.12D)),
                        new Vec3(k.gauss(0.01D), 0.02D, k.gauss(0.01D)));
            }
        }
    }

    /** An ink ring closing in on the landing spot, then shade wisps winding up out of it. */
    private static void swapLand(CueKit k) {
        Vec3 ground = feet(k, k.anchor());
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.mirror_move", 0.5D, 1.1D);
            k.ring(k.brush("adapt:ink"), ground.add(0.0D, 0.05D, 0.0D), 1.1D, 16, -0.09D, 0.0D);
        }
        if (k.at(4)) {
            k.ring(k.brush("adapt:shade"), ground.add(0.0D, 0.05D, 0.0D), 0.35D, 8, 0.0D, 0.0D);
        }
        if (k.during(3, 13) && k.every(2)) {
            k.spiral(k.brush("adapt:umbra_wisp"), ground, Vec3.UP, 0.65D, 1.6D, 0.5D, 3, k.age() * 37.0D, 0.04D, 0.0D);
        }
    }

    /** An ink smear from the landing back along the path, flicking sideways, with an ink stain where the step ended. */
    private static void shadowStep(CueKit k) {
        Vec3 landing = k.anchor();
        Vec3 origin = reach(k);
        Vec3 path = origin.subtract(landing);
        Vec3 sideways = CueKit.side(path.lengthSquared() < 1.0E-4D ? Vec3.UP : path);
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.mirror_move", 0.8D, 1.0D);
            k.ring(k.brush("adapt:ink"), feet(k, landing).add(0.0D, 0.05D, 0.0D), 0.5D, 12, 0.08D, 0.0D);
            int smear = k.count(18);
            for (int i = 0; i < smear; i++) {
                double t = i / (double) Math.max(1, smear - 1);
                double flick = (k.random().nextBoolean() ? 1.0D : -1.0D) * (0.02D + 0.05D * t);
                k.point(k.brush("adapt:ink"), landing.add(path.multiply(t)), sideways.multiply(flick).add(0.0D, -0.01D, 0.0D));
            }
        }
        if (k.during(2, 9) && k.every(2)) {
            k.line(k.brush("adapt:shade"), landing.add(path.multiply(0.15D)), origin, k.count(5, k.envelope(1, 6)),
                    new Vec3(0.0D, 0.015D, 0.0D));
        }
    }

    /** Shade pulls in from a shell around the player while an ink ring closes on its feet: the model goes to shade. */
    private static void veilEnter(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 ground = feet(k, chest).add(0.0D, 0.05D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.mirror_move", 0.8D, 0.8D);
            k.ring(k.brush("adapt:ink"), ground, k.number("radius", 1.3D), 18, -0.1D, 0.0D);
            k.sphere(k.brush("adapt:shade"), chest, 1.4D, 16, -0.1D, false);
        }
        if (k.at(3)) {
            k.ring(k.brush("adapt:ink"), ground, 0.8D, 12, -0.06D, 0.0D);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.sculk_sensor.clicking_stop", 0.4D, 0.6D);
            k.ring(k.brush("adapt:shade"), ground, 0.35D, 8, 0.0D, 0.03D);
        }
    }

    /** The shade cracks off the player: shards thrown out, an ink ring spreading from the feet. */
    private static void veilBreak(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 ground = feet(k, chest).add(0.0D, 0.05D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.mirror_move", 0.7D, 1.5D);
            k.sphere(k.brush("adapt:shade"), chest, 0.5D, 16, 0.18D, false);
            k.scatter(k.brush("adapt:umbra_wisp"), chest, 6, 0.4D, 0.08D);
            k.ring(k.brush("adapt:ink"), ground, 0.4D, 12, 0.14D, 0.0D);
        }
        if (k.at(3)) {
            k.ring(k.brush("adapt:shade"), ground, 0.9D, 14, 0.08D, 0.02D);
        }
    }

    /** The decoy peels off the player: an afterimage, an ink ring spreading out and shade winding up the figure. */
    private static void decoySplit(CueKit k) {
        Vec3 ground = k.anchor().add(0.0D, 0.05D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.mirror_move", 0.6D, 1.0D);
            k.ring(k.brush("adapt:ink"), ground, 0.3D, 14, 0.12D, 0.0D);
            k.scatter(k.brush("adapt:afterimage"), ground.add(0.0D, 1.0D, 0.0D), 4, 0.2D, 0.01D);
        }
        if (k.during(1, 9) && k.every(2)) {
            k.spiral(k.brush("adapt:shade"), ground, Vec3.UP, 0.55D, 1.8D, 0.6D, 4, k.age() * 45.0D, 0.03D, 0.02D);
        }
        if (k.at(10)) {
            k.sound("minecraft:block.sculk_sensor.clicking_stop", 0.4D, 0.7D);
            k.scatter(k.brush("adapt:umbra_wisp"), ground.add(0.0D, 1.2D, 0.0D), 5, 0.4D, 0.04D);
        }
    }

    /** The decoy comes apart from the feet up: shade lifting off the figure, the ink stain under it shrinking away. */
    private static void decoyDissolve(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 ground = feet(k, chest).add(0.0D, 0.05D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.mirror_move", 0.5D, 1.4D);
            k.ring(k.brush("adapt:ink"), ground, 0.7D, 12, -0.03D, 0.0D);
        }
        if (k.during(0, 15) && k.every(2)) {
            double height = 1.8D * k.progress();
            int motes = k.count(5, 1.0D - k.progress() * 0.6D);
            for (int i = 0; i < motes; i++) {
                double angle = k.random().nextDouble() * Math.PI * 2.0D;
                Vec3 at = ground.add(Math.cos(angle) * 0.3D, height + k.gauss(0.15D), Math.sin(angle) * 0.3D);
                k.point(k.brush("adapt:shade"), at, new Vec3(Math.cos(angle) * 0.02D, 0.05D, Math.sin(angle) * 0.02D));
            }
        }
        if (k.at(10)) {
            k.scatter(k.brush("adapt:umbra_wisp"), chest.add(0.0D, 0.6D, 0.0D), 6, 0.3D, 0.05D);
        }
    }

    /** A backstab flash: an ink slash drawn across the target's back and shade knocked forward through it. */
    private static void assassinate(CueKit k) {
        Vec3 center = k.anchor();
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.8D, 0.7D);
            Vec3 side = CueKit.side(heading);
            int points = k.count(14);
            for (int i = 0; i < points; i++) {
                double t = i / (double) Math.max(1, points - 1) - 0.5D;
                Vec3 at = center.add(side.multiply(t * 1.2D)).add(0.0D, -t * 0.7D, 0.0D);
                k.point(k.brush("adapt:ink"), at, side.multiply(0.06D));
            }
            k.cone(k.brush("adapt:shade"), center, heading, 30.0D, 8, 0.1D, 0.25D);
        }
        if (k.at(2)) {
            k.scatter(k.brush("adapt:afterimage"), center, 2, 0.1D, 0.0D);
        }
    }

    /** A pellet bursting: a dark core pops, then a grey billow rolls out along the ground and up to the cloud's size. */
    private static void pelletBurst(CueKit k) {
        Vec3 center = k.anchor();
        double radius = k.number("radius", 3.5D);
        CueKit.Brush puff = k.brush("adapt:smoke_volume", "minecraft:campfire_cosy_smoke");
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.extinguish_fire", 0.7D, 0.55D);
            k.sound("minecraft:block.wool.break", 0.6D, 0.6D);
            k.sphere(k.brush("adapt:shade", "minecraft:smoke"), center, 0.4D, k.count(14), 0.05D * radius, false);
        }
        if (k.during(1, 6)) {
            double reach = radius * (0.35D + k.age() * 0.1D);
            k.ring(puff, center.add(0.0D, -0.3D, 0.0D), reach, k.count(10), 0.03D * radius, 0.01D);
            k.ring(puff, center.add(0.0D, 0.4D + k.age() * 0.15D, 0.0D), reach * 0.7D, k.count(6), 0.02D * radius, 0.02D);
        }
        if (k.during(6, 15) && k.every(3)) {
            k.scatter(puff, center.add(0.0D, radius * 0.3D, 0.0D), 6, radius * 0.4D, 0.01D);
        }
    }

    /**
     * A sustained smoke screen filling a cloud of {@code radius} (a cylinder of {@code height} when given) for
     * {@code ticks}: layered grey and dark puffs that billow and turn slowly, fading in and out. {@code tint} laces some
     * puffs with a colour and {@code block} mixes in dust of that block; {@code overlay} draws only the laced layer.
     */
    private static void smokeCloud(CueKit k) {
        int ticks = Math.max(20, k.integer("ticks", 100));
        if (k.age() >= ticks) {
            return;
        }
        double radius = Math.max(0.8D, k.number("radius", 3.5D));
        double height = k.number("height", 0.0D);
        boolean overlay = k.flag("overlay");
        double fadeIn = Math.min(1.0D, (k.age() + 1.0D) / 12.0D);
        double fadeOut = Math.min(1.0D, (ticks - k.age()) / 30.0D);
        double strength = Math.min(fadeIn, fadeOut);
        Random random = k.random();
        Vec3 center = k.anchor();
        CueKit.Brush grey = k.brush("adapt:smoke_volume", "minecraft:campfire_cosy_smoke");
        CueKit.Brush dark = k.brush("adapt:shade", "minecraft:smoke");
        CueKit.Brush tinted = k.args().has("tint") ? k.brush("adapt:smoke_volume", "minecraft:campfire_cosy_smoke")
                .tint(k.color("tint", SHADE)) : null;
        CueKit.Brush dust = k.args().has("block") ? k.block(k.id("block", null)) : null;
        int puffs = k.count((int) Math.round(radius * radius * (overlay ? 0.25D : 0.55D)) + 1, strength);
        for (int n = 0; n < puffs; n++) {
            double yaw = random.nextDouble() * Math.PI * 2.0D;
            double spread = radius * Math.cbrt(random.nextDouble());
            double y;
            if (height > 0.0D) {
                y = random.nextDouble() * height;
            } else {
                y = (random.nextDouble() * 1.4D - 0.5D) * radius * 0.75D;
            }
            Vec3 offset = new Vec3(Math.cos(yaw) * spread, y, Math.sin(yaw) * spread);
            Vec3 swirl = new Vec3(-Math.sin(yaw), 0.0D, Math.cos(yaw)).multiply(0.012D);
            Vec3 drift = new Vec3(Math.cos(yaw), 0.0D, Math.sin(yaw)).multiply(0.006D)
                    .add(k.gauss(0.004D), 0.003D + k.gauss(0.002D), k.gauss(0.004D));
            Vec3 at = center.add(offset);
            Vec3 velocity = swirl.add(drift);
            if (overlay) {
                k.point(tinted == null ? grey : tinted, at, velocity);
            } else if (tinted != null && n % 3 == 0) {
                k.point(tinted, at, velocity);
            } else if (dust != null && n % 3 == 1) {
                k.point(dust, at, velocity);
            } else if (n % 4 == 3) {
                k.point(dark, at, velocity.multiply(0.5D));
            } else {
                k.point(grey, at, velocity);
            }
        }
        if (!overlay && k.at(0)) {
            k.sound("minecraft:block.fire.extinguish", 0.5D, 0.5D);
        }
        if (!overlay && k.every(30) && k.age() > 0 && strength > 0.5D) {
            k.sound("minecraft:block.fire.extinguish", 0.15D, 0.45D);
        }
    }

    /** A thin grey wisp behind a smoke-tipped arrow: small puffs that hang and spread a little. */
    private static void smokeTrail(CueKit k) {
        Vec3 at = k.anchor();
        k.point(k.dust(new Rgb(96, 96, 104), 1.4F), at, new Vec3(k.gauss(0.01D), 0.01D, k.gauss(0.01D)));
        if (k.every(2)) {
            k.point(k.brush("minecraft:smoke"), at.add(k.gauss(0.05D), k.gauss(0.05D), k.gauss(0.05D)), Vec3.ZERO);
        }
    }

    /**
     * Motes leave the source and fly into the receiver at the anchor, arriving over about ten ticks, then a short
     * {@code arrival} flare where they land.
     */
    private static void drawIn(CueKit k, CueKit.Brush mote, CueKit.Brush arrival, Rgb tint, String sound) {
        Vec3 receiver = k.anchor();
        Vec3 source = reach(k);
        Rgb color = k.color("tint", tint);
        if (source.distanceSquared(receiver) < 0.04D) {
            source = receiver.add(0.0D, -0.8D, 0.0D);
        }
        if (k.during(0, 6) && k.every(2)) {
            int motes = k.count(4);
            for (int i = 0; i < motes; i++) {
                Vec3 start = source.add(k.gauss(0.2D), 0.2D + Math.abs(k.gauss(0.15D)), k.gauss(0.2D));
                Vec3 flight = receiver.subtract(start).multiply(0.1D).add(0.0D, 0.03D, 0.0D);
                k.point(mote.tint(color), start, flight);
            }
        }
        if (k.at(10)) {
            k.sound(sound, 0.4D, 1.2D);
            k.scatter(arrival.tint(color), receiver, 5, 0.25D, 0.03D);
        }
    }

    /** Bubbles rise off the kill and drift to the player, popping one by one. */
    private static void heldBreath(CueKit k) {
        Vec3 eye = k.anchor();
        Vec3 kill = reach(k);
        if (k.during(0, 8) && k.every(2)) {
            int bubbles = k.count(3);
            for (int i = 0; i < bubbles; i++) {
                Vec3 start = kill.add(k.gauss(0.2D), 0.3D + k.random().nextDouble() * 0.4D, k.gauss(0.2D));
                k.point(k.brush("adapt:bubble_stream", "minecraft:bubble").tint(BUBBLE), start,
                        eye.subtract(start).multiply(0.07D).add(0.0D, 0.04D, 0.0D));
            }
        }
        if (k.during(6, 14) && k.every(2)) {
            k.sound("minecraft:entity.bubble.pop", 0.4D, 1.0D + k.age() * 0.04D);
        }
    }
}
