package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** TragOul's smaller moments: challenge flares, pickups, hits taken, the death drain and the pair procs. */
final class TragOulHitCues {
    private static final Rgb BLOOD = new Rgb(150, 8, 16);
    private static final Rgb DARK_BLOOD = new Rgb(70, 0, 8);
    private static final Rgb FRAILTY = new Rgb(90, 120, 40);

    private TragOulHitCues() {
    }

    static void register(CueSet cues) {
        flares(cues);
        body(cues);
        pairs(cues);
    }

    private static void flares(CueSet cues) {
        cues.cue("pact_all_in", 14, (CueKit k) -> {
            Vec3 feet = k.at(0.0D, -0.95D, 0.0D);
            if (k.at(0)) {
                k.disc(k.brush("adapt:rune_line", "minecraft:crimson_spore").tint(BLOOD), feet, Vec3.UP, 1.1D, 18, 0.0D, 0.0D);
                pentagram(k, k.dust(BLOOD, 1.1F), feet.add(0.0D, 0.02D, 0.0D), 1.05D);
                k.sound("minecraft:block.respawn_anchor.charge", 0.5D, 1.5D);
            }
            if (k.during(2, 10)) {
                double rise = 0.25D * (k.age() - 1);
                k.spiral(k.brush("adapt:blood_mote", "minecraft:damage_indicator"), feet.add(0.0D, rise - 0.25D, 0.0D), Vec3.UP,
                        0.55D - 0.03D * k.age(), 0.25D, 0.35D, 3, k.age() * 48.0D, 0.03D, 0.0D);
            }
            if (k.at(10)) {
                Vec3 crown = k.at(0.0D, 0.9D, 0.0D);
                k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), crown, Vec3.UP, 35.0D, 8, 0.12D, 0.25D);
                k.ring(k.dust(DARK_BLOOD, 1.3F), crown, 0.3D, 10, 0.14D, 0.0D);
                k.sound("minecraft:block.beacon.power_select", 0.4D, 1.6D);
            }
        });
        cues.cue("globe_crowd", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.sculk_catalyst.bloom", 0.6D, 1.2D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.sculk.spread", 0.6D, 1.2D);
            }
        });
    }

    private static void body(CueSet cues) {
        cues.cue("blood_pickup", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.fill", 0.6D, 0.8D);
            }
            if (k.at(6)) {
                k.sound("minecraft:entity.experience_orb.pickup", 0.5D, 1.2D);
                k.sound("minecraft:entity.player.levelup", 0.3D, 1.6D);
            }
        });
        cues.cue("hurt_soul", 1, (CueKit k) -> {
        });
        cues.cue("second_wind", 10, (CueKit k) -> {
            if (k.at(5)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.6D);
            }
        });
        cues.cue("death_drain", 20, (CueKit k) -> {
            Vec3 feet = k.anchor();
            double strength = k.envelope(3, 4);
            if (k.age() < 16) {
                double radius = 2.5D * (1.0D - k.progress()) + 0.2D;
                k.spiral(k.brush("adapt:soul_wisp", "minecraft:sculk_soul"), feet.add(0.0D, 1.6D * (1.0D - k.progress()), 0.0D),
                        new Vec3(0.0D, -1.0D, 0.0D), radius, 0.4D, 0.5D, (int) Math.max(1L, Math.round(4 * strength)), k.age() * 25.0D, -0.02D, -0.08D);
            }
            if (k.at(14)) {
                k.disc(k.dust(DARK_BLOOD, 1.4F), feet.add(0.0D, 0.05D, 0.0D), Vec3.UP, 0.9D, 14, 0.04D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.blaze.death", 1.0D, 1.0D);
            }
            if (k.at(10)) {
                k.sound("minecraft:block.respawn_anchor.deplete", 0.7D, 0.7D);
            }
        });
    }

    private static void pairs(CueSet cues) {
        cues.cue("bone_treat", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.pant", 0.6D, 1.2D);
            }
            if (k.at(3)) {
                k.sound("minecraft:entity.generic.eat", 0.4D, 1.3D);
            }
        });
        cues.cue("drag_curse", 14, (CueKit k) -> {
            Vec3 center = k.anchor();
            double height = k.number("height", 1.8D);
            if (k.at(0)) {
                k.ring(k.brush("adapt:chrono_ring", "minecraft:end_rod"), center, 0.7D, 10, 0.0D, 0.0D);
                k.sound("minecraft:block.respawn_anchor.deplete", 0.35D, 1.6D);
            }
            if (k.during(0, 10) && k.every(4)) {
                for (int side = -1; side <= 1; side += 2) {
                    Vec3 shoulder = center.add(side * 0.3D + k.gauss(0.05D), height * 0.25D, k.gauss(0.15D));
                    k.point(k.dust(FRAILTY, 0.9F), shoulder, new Vec3(0.0D, -0.06D, 0.0D));
                }
            }
            if (k.at(4)) {
                k.ring(k.dust(DARK_BLOOD, 1.0F), center, 0.5D, 8, 0.02D, -0.05D);
                k.sound("minecraft:block.honey_block.slide", 0.5D, 0.6D);
            }
        });
        cues.cue("field_pluck", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.crop.plant", 0.6D, 1.0D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.sweet_berry_bush.pick_berries", 0.4D, 1.2D);
            }
        });
    }

    /** A five-pointed star of {@code brush} inscribed in a circle of {@code radius}, flat on the ground. */
    private static void pentagram(CueKit k, CueKit.Brush brush, Vec3 center, double radius) {
        Vec3[] tips = new Vec3[5];
        for (int i = 0; i < 5; i++) {
            double angle = Math.PI * 2.0D * i / 5.0D;
            tips[i] = center.add(Math.cos(angle) * radius, 0.0D, Math.sin(angle) * radius);
        }
        for (int i = 0; i < 5; i++) {
            k.line(brush, tips[i], tips[(i + 2) % 5], 5, Vec3.ZERO);
        }
    }
}
