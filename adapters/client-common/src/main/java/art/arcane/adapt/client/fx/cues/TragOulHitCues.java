package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** TragOul's smaller moments: challenge flares, pickups, hits taken, the death drain and the pair procs. */
final class TragOulHitCues {
    private static final Rgb BLOOD = new Rgb(150, 8, 16);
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
            double strength = Looks.strength(k, 2.0D, 5.0D);
            k.mesh(0, WorldMeshes.disc(Shells.texture("rune_band"), feet.add(0.0D, 0.05D, 0.0D), 0.85D, 1.15D).segments(48).repeat(4.0D)
                    .turn(k.age() * 0.03D).tint(BLOOD.packed()).alpha(strength));
            for (int star = 0; star < 5; star++) {
                Vec3 a = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), star * 144.0D);
                Vec3 b = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), (star + 1) * 144.0D);
                Looks.tether(k, 1 + star, feet.add(a).add(0.0D, 0.06D, 0.0D), feet.add(b).add(0.0D, 0.06D, 0.0D), 0.04D, strength, BLOOD.packed());
            }
            if (k.during(2, 11)) {
                Looks.gather(k, 6, feet, 0.6D, 1.9D, 0xC0202C);
            }
            if (k.age() >= 10) {
                double after = (k.age() - 9.0D) / 4.0D;
                ElementLooks.ring(k, 10, k.at(0.0D, 0.9D, 0.0D), Vec3.UP, 0.2D + 0.3D * Shells.ease(after), 0.12D, Shells.ease(1.0D - after) + 0.1D,
                        0x8A0A14);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.charge", 0.5D, 1.5D);
            }
            if (k.at(10)) {
                k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.at(0.0D, 0.9D, 0.0D), Vec3.UP, 35.0D, 5, 0.12D, 0.25D);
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
            if (k.age() < 17) {
                double radius = 2.5D * (1.0D - Shells.ease((k.age() + 1.0D) / 17.0D)) + 0.2D;
                Looks.swirl(k, 0, feet, radius, 0.4D + 1.4D * (1.0D - k.progress()), -k.age() * 0.06D, strength * 0.9D, 0x2FA0A8);
            }
            Looks.wave(k, 2, feet, 0.2D, 0.95D, 14, 17, 2, 0x8A0A14);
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
            if (k.age() < 6) {
                double close = Shells.ease((k.age() + 1.0D) / 6.0D);
                ElementLooks.ring(k, 0, center, Vec3.UP, 0.7D - 0.3D * close, 0.1D, Shells.ease((6.0D - k.age()) / 4.0D), 0xE8F0FF);
            }
            Looks.wave(k, 1, center, 0.2D, 0.7D, 4, 9, 4, 0x8A0A14);
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.deplete", 0.35D, 1.6D);
            }
            if (k.during(0, 10) && k.every(4)) {
                for (int side = -1; side <= 1; side += 2) {
                    Vec3 shoulder = center.add(side * 0.3D + k.gauss(0.05D), height * 0.25D, k.gauss(0.15D));
                    k.point(k.dust(FRAILTY, 0.9F), shoulder, new Vec3(0.0D, -0.06D, 0.0D));
                }
            }
            if (k.at(4)) {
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
}
