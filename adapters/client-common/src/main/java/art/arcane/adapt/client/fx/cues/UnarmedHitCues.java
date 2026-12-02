package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Unarmed's secondary cues: hit accents, charge telegraphs, fizzles and small impacts. */
final class UnarmedHitCues {
    private static final Rgb COPPER = new Rgb(196, 112, 72);

    private UnarmedHitCues() {
    }

    static void register(CueSet cues) {
        charge(cues);
        hits(cues);
        pairs(cues);
    }

    private static void charge(CueSet cues) {
        cues.cue("battering_impact", 1, (CueKit k) -> {
            Vec3 shove = k.heading();
            if (k.at(0)) {
                k.point(k.brush("impact_ring"), k.anchor(), Vec3.ZERO);
                k.cone(k.brush("knuckle_spark"), k.anchor(), shove, 30.0D, k.count(8), 0.25D, 0.45D);
                k.cone(k.brush("dustwave"), k.anchor(), shove, 45.0D, k.count(6), 0.08D, 0.16D);
                k.sound("minecraft:entity.zoglin.attack", 0.5D, 0.8D);
                k.sound("minecraft:entity.player.attack.knockback", 0.6D, 0.7D);
            }
        });
        cues.cue("battering_ring", 9, (CueKit k) -> {
            Vec3 origin = k.vector("origin", k.anchor()).add(0.0D, 0.1D, 0.0D);
            Vec3 shove = k.heading();
            double reach = 0.2D + k.number("r", 1.9D) * Math.min(1.0D, (k.age() + 1) / 5.0D);
            MotionArt.sweep(k, 0, origin, shove, reach, 150.0D, 0, 9, 0xE0D4BC);
            if (k.at(4)) {
                k.sound("minecraft:block.gravel.step", 0.5D, 0.7D);
            }
        });
        cues.cue("battering_prime", 8, (CueKit k) -> {
            Vec3 feet = k.at(0.0D, 0.15D, 0.0D);
            MotionArt.gust(k, 0, feet, Vec3.UP, 1.4D, 0.45D, 0, 8, UnarmedCues.STAR.packed());
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.basedrum", 0.55D, 1.15D);
            }
            if (k.at(5)) {
                k.point(k.brush("impact_ring"), feet, Vec3.ZERO);
                k.cone(k.brush("dustwave"), feet, k.heading().multiply(-1.0D), 30.0D, k.count(3), 0.06D, 0.12D);
                k.sound("minecraft:block.note_block.basedrum", 0.4D, 1.4D);
            }
        });
        cues.cue("battering_fizzle", 6, (CueKit k) -> {
            MotionArt.gust(k, 0, k.anchor(), Vec3.UP, 0.2D, 0.7D, 0, 6, 0xC8C0B4);
            if (k.at(0)) {
                k.scatter(k.brush("smoke_volume"), k.at(0.0D, 0.3D, 0.0D), k.count(2), 0.1D, 0.01D);
                k.sound("minecraft:block.note_block.basedrum", 0.3D, 0.85D);
            }
        });
        cues.cue("battering_trail", 1, (CueKit k) -> {
        });
        cues.cue("disarm_spin", 6, (CueKit k) -> {
            Vec3 center = k.at(0.0D, 0.2D, 0.0D);
            double spin = k.age() * 70.0D;
            for (int blade = 0; blade < 2; blade++) {
                Vec3 spoke = CueKit.turn(new Vec3(0.25D, 0.0D, 0.0D), spin + blade * 180.0D);
                Vec3 tangent = CueKit.turn(spoke, 90.0D).multiply(0.15D);
                k.point(k.brush("knuckle_spark").tint(UnarmedCues.STAR), center.add(spoke), tangent);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.3D, 1.9D);
            }
        });
        cues.cue("disarm", 6, (CueKit k) -> {
            Vec3 away = k.heading();
            Vec3 hand = k.at(0.0D, -0.3D, 0.0D).add(CueKit.side(away).multiply(0.3D));
            MotionArt.sweep(k, 0, hand, away, 0.5D, 100.0D, 0, 6, 0xDCE4EE);
            if (k.at(0)) {
                k.cone(k.brush("knuckle_spark"), hand, away.add(0.0D, 0.5D, 0.0D), 35.0D, k.count(6), 0.2D, 0.35D);
                k.sound("minecraft:entity.player.attack.knockback", 0.8D, 1.35D);
                k.sound("minecraft:item.lead.break", 0.9D, 0.8D);
                if (k.flag("shield")) {
                    k.cone(k.brush("woodchip"), hand, away, 50.0D, k.count(5), 0.1D, 0.2D);
                    k.sound("minecraft:item.shield.break", 0.4D, 1.4D);
                }
                if (k.flag("armor")) {
                    k.sound("minecraft:item.armor.equip_iron", 0.6D, 0.7D);
                }
            }
            if (k.at(2) && k.flag("armor")) {
                k.scatter(k.brush("steel_spark"), k.at(0.0D, -0.5D, 0.0D), k.count(4), 0.25D, 0.08D);
            }
        });
    }

    private static void hits(CueSet cues) {
        cues.cue("armored_glance", 6, (CueKit k) -> {
            if (k.at(0)) {
                Vec3 face = k.at(0.0D, 1.0D, 0.0D);
                Vec3 into = k.heading();
                Vec3 skid = CueKit.side(into).multiply(k.random().nextBoolean() ? 1.0D : -1.0D);
                k.cone(k.brush("steel_spark"), face, skid.add(0.0D, 0.3D, 0.0D), 20.0D, k.count(3), 0.15D, 0.25D);
                k.sound("minecraft:item.armor.equip_chain", 0.3D, 1.7D);
            }
        });
        cues.cue("meditation_settle", 18, (CueKit k) -> {
            MotionArt.chi(k, 0, k.anchor(), 1.3D - 0.6D * Shells.ease(MotionArt.through(k, 0, 12)), MotionArt.strength(k, 0, 18, 0.5D),
                    UnarmedCues.CHI.packed());
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.resonate", 0.4D, 1.2D);
            }
        });
        cues.cue("power_hit", 1, (CueKit k) -> {
            Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
            Vec3 drive = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("knuckle_spark"), chest, drive, 25.0D, k.count(4), 0.2D, 0.3D);
                k.sound("minecraft:entity.player.attack.strong", 0.35D, k.number("pitch", 1.0D));
            }
        });
        cues.cue("power_kill", 8, (CueKit k) -> {
            Looks.swirl(k, 0, k.at(0.0D, 0.3D, 0.0D), 0.35D, 1.0D, k.age() * 0.08D, MotionArt.strength(k, 0, 8, 0.6D), 0x7FE0E8);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.4D, 1.3D);
            }
            if (k.at(7)) {
                k.sound("minecraft:particle.soul_escape", 0.5D, 1.1D);
            }
        });
        cues.cue("pressure_strike", 6, (CueKit k) -> {
            Vec3 point = k.anchor();
            Vec3 in = k.heading();
            MotionArt.thrust(k, 0, point.subtract(in.multiply(0.7D)), point, 0.06D, 0, 6, UnarmedCues.GUARD.packed());
            MotionArt.impact(k, 1, point, 0.5D, 1, 4, UnarmedCues.GUARD.packed());
            if (k.at(0)) {
                k.point(k.brush("knuckle_spark"), point, Vec3.ZERO);
                k.sound("minecraft:block.pointed_dripstone.land", 0.6D, 1.6D);
                k.sound("minecraft:entity.player.hurt", 0.2D, 1.8D);
            }
        });
        cues.cue("pressure_weaken", 10, (CueKit k) -> {
            MotionArt.halo(k, 0, k.anchor(), 0.5D, MotionArt.strength(k, 0, 10, 0.6D), UnarmedCues.INK.packed());
            if (k.at(0)) {
                k.sound("minecraft:block.sculk_sensor.clicking", 0.4D, 0.7D);
            }
        });
        cues.cue("clap_impact", 1, (CueKit k) -> {
            Vec3 push = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("gust"), k.anchor(), push, 25.0D, k.count(3), 0.15D, 0.25D);
                k.sound("minecraft:entity.phantom.flap", 0.4D, 1.4D);
            }
        });
        cues.cue("clap_fizzle", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.hat", 0.25D, 0.5D);
            }
        });
        cues.cue("titan_burst", 6, (CueKit k) -> {
            Vec3 shove = k.heading();
            MotionArt.gust(k, 0, k.anchor().add(shove.multiply(0.3D)), shove, 0.2D, 1.1D, 0, 6, 0xC8C0B4);
            if (k.at(0)) {
                k.point(k.brush("impact_ring"), k.anchor(), Vec3.ZERO);
                k.cone(k.brush("rock_chip"), k.anchor().add(shove.multiply(0.3D)), shove, 45.0D, k.count(8), 0.15D, 0.3D);
                k.sound("minecraft:entity.iron_golem.attack", 0.7D, 0.7D);
                k.sound("minecraft:block.anvil.land", 0.25D, 0.5D);
            }
            if (k.at(5)) {
                k.sound("minecraft:block.gravel.break", 0.6D, 0.6D);
            }
        });
    }

    private static void pairs(CueSet cues) {
        cues.cue("execute_edge", 7, (CueKit k) -> {
            Vec3 swing = k.heading();
            MotionArt.sweep(k, 0, k.anchor().subtract(swing.multiply(0.3D)), swing, 0.8D, 130.0D, 0, 7, UnarmedCues.SWORDS.packed());
            if (k.at(0)) {
                k.cone(k.brush("knuckle_spark"), k.anchor(), swing, 30.0D, k.count(6), 0.2D, 0.35D);
                k.sound("minecraft:entity.player.attack.sweep", 0.7D, 1.4D);
                k.sound("minecraft:entity.player.attack.crit", 0.8D, 0.7D);
            }
        });
        cues.cue("golem_impact", 8, (CueKit k) -> {
            boolean copper = "COPPER".equals(k.args().text("body", ""));
            MotionArt.impact(k, 0, k.anchor(), 1.0D, 0, 6, copper ? COPPER.packed() : 0xCFEFFF);
            if (!copper) {
                MotionArt.gust(k, 1, k.at(0.0D, -0.9D, 0.0D), Vec3.UP, 0.3D, 1.1D, 0, 8, 0xCFEFFF);
            }
            if (!k.at(0)) {
                return;
            }
            if (copper) {
                k.scatter(k.brush("rock_chip").tint(COPPER), k.anchor(), k.count(5), 0.2D, 0.14D);
                k.sound("minecraft:block.copper.hit", 0.9D, 0.8D);
                k.sound("minecraft:block.anvil.land", 0.2D, 1.6D);
            } else {
                k.scatter(k.brush("adapt:frost_splinter", "minecraft:snowflake"), k.anchor(), k.count(5), 0.2D, 0.16D);
                k.sound("minecraft:block.glass.break", 0.4D, 1.6D);
                k.sound("minecraft:block.powder_snow.break", 0.8D, 1.0D);
                k.sound("minecraft:entity.player.hurt_freeze", 0.4D, 1.2D);
            }
        });
        cues.cue("vault_push", 1, (CueKit k) -> {
            Vec3 away = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("gust"), k.at(0.0D, 0.2D, 0.0D), away.multiply(-1.0D).add(0.0D, -0.3D, 0.0D), 30.0D, k.count(4),
                        0.15D, 0.3D);
                k.sound("minecraft:entity.goat.long_jump", 0.6D, 1.2D);
            }
        });
        cues.cue("wall_crack", 6, (CueKit k) -> {
            Vec3 toward = k.heading().multiply(-1.0D);
            Id block = k.id("block", null);
            Vec3 face = k.anchor().add(toward.multiply(0.5D));
            if (k.at(0)) {
                k.point(k.brush("impact_ring"), face, Vec3.ZERO);
                k.cone(k.block(block), face, toward.add(0.0D, 0.3D, 0.0D), 40.0D, k.count(12), 0.1D, 0.25D);
                k.sound("minecraft:block.stone.break", 1.0D, 0.6D);
            }
            if (k.at(5)) {
                k.sound("minecraft:block.gravel.fall", 0.5D, 0.7D);
            }
        });
    }
}
