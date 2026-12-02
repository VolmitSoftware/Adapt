package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Taming's smaller coded cues: hits, procs, pickups and the pair abilities' secondary beats. */
final class TamingHitCues {
    private static final Rgb WARD = new Rgb(143, 211, 255);
    private static final Rgb BARDING = new Rgb(143, 163, 176);
    private static final Rgb AMBER = new Rgb(242, 193, 78);
    private static final Rgb TOXIN = new Rgb(140, 70, 170);
    private static final Rgb FROST = new Rgb(190, 230, 255);
    private static final Rgb LEATHER = new Rgb(150, 98, 58);
    private static final Rgb GOLD = new Rgb(250, 214, 92);
    private static final Rgb SHIELD_WOOD = new Rgb(162, 130, 78);
    private static final Rgb CRIMSON = new Rgb(190, 40, 60);

    private TamingHitCues() {
    }

    static void register(CueSet cues) {
        adaptations(cues);
        guards(cues);
        bites(cues);
        care(cues);
    }

    private static void adaptations(CueSet cues) {
        cues.cue("battle_bond", 1, (CueKit k) -> {
        });
        cues.cue("fetch_pickup", 1, (CueKit k) -> {
        });
        cues.cue("guard_brace", 6, (CueKit k) -> {
            Vec3 front = k.heading();
            if (k.at(0)) {
                k.arc(k.brush("steel_spark").tint(WARD), k.anchor(), front, 0.55D, 140.0D, 9, 0.0D, 0.0D);
                k.sound("minecraft:item.shield.block", 0.7D, 1.1D);
                k.sound("minecraft:entity.wolf.hurt", 0.4D, 1.3D);
            }
        });
        cues.cue("strider_ember", 1, (CueKit k) -> {
        });
        cues.cue("mounted_strike", 4, (CueKit k) -> {
            Vec3 drive = k.heading();
            Vec3 across = CueKit.side(drive);
            double power = Math.max(4.0D, k.number("power", 5.0D));
            if (k.during(0, 2)) {
                double t = k.age() / 2.0D;
                Vec3 high = k.anchor().add(across.multiply(0.5D - t * 0.5D)).add(0.0D, 0.7D - t * 0.5D, 0.0D);
                Vec3 low = k.anchor().add(across.multiply(-t * 0.5D)).add(0.0D, 0.2D - t * 0.5D, 0.0D);
                k.line(k.brush("steel_spark").tint(TamingCues.STEEL), high, low, 4, drive.multiply(0.06D));
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.horse.breathe", 0.4D, 0.9D);
                k.sound("minecraft:item.trident.return", 0.35D, 1.3D);
            }
            if (k.at(2)) {
                k.cone(k.brush("steel_spark").tint(TamingCues.BOND), k.anchor(), drive, 35.0D, (int) Math.min(8.0D, power), 0.15D, 0.3D);
            }
        });
        cues.cue("mount_guard", 2, (CueKit k) -> {
            Vec3 front = k.heading();
            if (k.at(0)) {
                k.disc(k.brush("steel_spark").tint(BARDING), k.anchor(), front, 0.3D, 8, 0.0D, 0.0D);
                k.sound("minecraft:item.shield.block", 0.3D, 1.4D);
            }
        });
        cues.cue("pain_split", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("blood_mote").tint(AMBER), k.anchor(), 0.15D, 5, -0.04D, false);
                k.sound("minecraft:block.amethyst_cluster.hit", 0.55D, 0.8D);
            }
            if (k.at(2)) {
                for (int spoke = 0; spoke < 3; spoke++) {
                    Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), spoke * 120.0D + k.random().nextDouble() * 40.0D);
                    k.line(k.brush("bond").tint(AMBER), k.anchor(), k.anchor().add(out.multiply(0.8D)).add(0.0D, -0.3D, 0.0D), 3, out.multiply(0.05D));
                }
            }
        });
        cues.cue("empathy", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("paw").tint(TamingCues.GROWTH), k.at(0.0D, 0.05D, 0.0D), 0.6D, 8, 0.0D, 0.0D);
                k.sound("minecraft:entity.wolf.pant", 0.7D, 1.2D);
            }
            if (k.at(4)) {
                k.spiral(k.brush("bond").tint(TamingCues.WARM), k.at(0.0D, 0.3D, 0.0D), Vec3.UP, 0.45D, 0.8D, 1.5D, 6, 0.0D, 0.03D, -0.02D);
                k.sound("minecraft:block.note_block.bell", 0.5D, 1.6D);
            }
        });
        cues.cue("alpha_boost", 1, (CueKit k) -> {
        });
    }

    private static void guards(CueSet cues) {
        cues.cue("armor_glance", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("impact_ring").tint(TamingCues.STEEL), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:block.anvil.land", 0.2D, 1.8D);
            }
            if (k.at(1)) {
                Vec3 off = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), k.random().nextDouble() * 360.0D);
                k.cone(k.brush("steel_spark").tint(TamingCues.STEEL), k.anchor().add(off.multiply(0.3D)), off.add(0.0D, 0.6D, 0.0D), 30.0D, 6, 0.15D, 0.28D);
            }
        });
        cues.cue("bark_shed", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("bark"), k.anchor(), 0.35D, 6, 0.08D, 0.06D);
                k.sound("minecraft:block.wood.break", 0.5D, 1.2D);
            }
            if (k.at(3)) {
                k.cone(k.brush("woodchip"), k.at(0.0D, 0.3D, 0.0D), Vec3.UP, 60.0D, 3, 0.06D, 0.12D);
            }
        });
        cues.cue("pack_bounce", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.slime_block.fall", 0.6D, 1.1D);
            }
        });
        cues.cue("pack_smash", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("impact_ring").tint(TamingCues.BOND), k.at(0.0D, 0.05D, 0.0D), Vec3.ZERO);
                k.ring(k.brush("rock_chip").tint(TamingCues.STONE), k.at(0.0D, 0.1D, 0.0D), 0.4D, 10, 0.22D, 0.1D);
                k.sound("minecraft:item.mace.smash_ground", 0.6D, 1.1D);
            }
        });
        cues.cue("disarm_snap", 8, (CueKit k) -> {
            Vec3 face = k.heading();
            Vec3 hand = k.anchor().add(CueKit.side(face).multiply(0.35D)).add(face.multiply(0.2D));
            if (k.at(0)) {
                k.point(k.brush("knuckle_spark").tint(TamingCues.BOND), hand, Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.knockback", 0.5D, 1.4D);
            }
            if (k.at(1)) {
                k.cone(k.brush("steel_spark").tint(TamingCues.STEEL), hand, face.add(0.0D, 0.8D, 0.0D), 35.0D, 5, 0.12D, 0.22D);
            }
        });
        cues.cue("catapult_burst", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("gust"), k.anchor(), 0.6D, 8, 0.3D, 0.02D);
                k.sound("minecraft:entity.breeze.wind_burst", 0.6D, 1.2D);
            }
        });
        cues.cue("smoke_cover", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("smoke_volume", "minecraft:campfire_cosy_smoke"), k.anchor(), 0.3D, 10, 0.12D, false);
                k.sound("minecraft:block.fire.extinguish", 0.5D, 0.7D);
            }
            if (k.at(3)) {
                k.ring(k.brush("smoke_volume", "minecraft:campfire_cosy_smoke"), k.at(0.0D, -0.7D, 0.0D), 0.6D, 10, 0.1D, 0.0D);
            }
            if (k.at(8)) {
                k.scatter(k.brush("smoke_volume", "minecraft:campfire_cosy_smoke"), k.at(0.0D, 0.6D, 0.0D), 5, 0.5D, 0.02D);
            }
        });
        cues.cue("sidestep", 2, (CueKit k) -> {
            Vec3 slip = k.heading();
            if (k.at(0)) {
                k.line(k.brush("afterimage").tint(TamingCues.BOND), k.anchor().add(slip.multiply(-0.5D)), k.anchor(), 4, Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.nodamage", 0.4D, 1.6D);
            }
        });
        cues.cue("shield_mend", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.use", 0.25D, 1.8D);
            }
        });
        cues.cue("hound_brace", 4, (CueKit k) -> {
            Vec3 front = k.heading();
            Vec3 face = k.anchor().add(front.multiply(0.4D));
            if (k.at(0)) {
                k.disc(k.brush("bond").tint(TamingCues.STONE), face, front, 0.25D, 6, 0.0D, 0.0D);
                k.sound("minecraft:item.shield.block", 0.35D, 1.6D);
            }
            if (k.at(1)) {
                k.cone(k.brush("steel_spark").tint(TamingCues.STEEL), face, front.add(0.0D, 0.4D, 0.0D), 50.0D, 4, 0.1D, 0.2D);
            }
        });
        cues.cue("splash_guard", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("minecraft:splash"), k.anchor(), 0.4D, 10, 0.2D, 0.25D);
                k.sound("minecraft:entity.generic.splash", 0.5D, 1.3D);
            }
        });
        cues.cue("shield_sunder", 10, (CueKit k) -> {
            Vec3 front = k.heading();
            Vec3 shield = k.anchor().add(front.multiply(0.45D));
            if (k.at(0)) {
                k.line(k.brush("steel_spark").tint(TamingCues.STEEL), shield.add(0.0D, 0.35D, 0.0D), shield.add(0.0D, -0.35D, 0.0D), 4, Vec3.ZERO);
                k.sound("minecraft:item.shield.break", 0.4D, 1.2D);
            }
            if (k.at(1)) {
                k.cone(k.brush("woodchip").tint(SHIELD_WOOD), shield, front, 50.0D, 8, 0.12D, 0.25D);
            }
        });
    }

    private static void bites(CueSet cues) {
        cues.cue("avenge_strike", 10, (CueKit k) -> {
            Vec3 face = k.heading();
            Vec3 across = CueKit.side(face);
            if (k.during(0, 2)) {
                for (int claw = -1; claw <= 1; claw++) {
                    Vec3 lane = across.multiply(claw * 0.18D);
                    Vec3 top = k.anchor().add(lane).add(face.multiply(-0.3D)).add(0.0D, 0.45D, 0.0D);
                    Vec3 bottom = k.anchor().add(lane).add(face.multiply(-0.3D)).add(0.0D, -0.45D, 0.0D);
                    double t = (k.age() + 1) / 3.0D;
                    k.line(k.brush("blood_mote").tint(TamingCues.BLOOD), top, top.add(bottom.subtract(top).multiply(t)), 3, Vec3.ZERO);
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.growl", 0.5D, 1.2D);
                k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.9D);
            }
            if (k.at(3)) {
                k.cone(k.brush("blood_drop"), k.anchor(), face.add(0.0D, 0.5D, 0.0D), 40.0D, 5, 0.08D, 0.16D);
            }
        });
        cues.cue("cutpurse", 12, (CueKit k) -> {
            Vec3 to = k.vector("to", k.anchor());
            if (k.at(0)) {
                k.cone(k.brush("xp_glint").tint(GOLD), k.anchor(), Vec3.UP, 40.0D, 3, 0.06D, 0.1D);
                k.sound("minecraft:entity.fox.bite", 0.5D, 1.3D);
            }
            if (k.during(1, 7)) {
                double t = k.age() / 7.0D;
                Vec3 at = k.anchor().add(to.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.7D, 0.0D);
                k.point(k.brush("xp_glint").tint(GOLD), at, Vec3.ZERO);
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.item.pickup", 0.5D, 1.6D);
            }
        });
        cues.cue("dosed_bite", 4, (CueKit k) -> {
            boolean harmful = k.flag("harmful");
            Vec3 jaw = k.anchor().add(k.look().multiply(0.4D)).add(0.0D, -0.2D, 0.0D);
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.empty", 0.5D, harmful ? 0.9D : 1.3D);
                if (harmful) {
                    k.scatter(k.brush("plague").tint(TOXIN), jaw, 4, 0.1D, 0.01D);
                } else {
                    k.cone(k.brush("bond").tint(TamingCues.BOND), jaw, Vec3.UP, 20.0D, 3, 0.04D, 0.08D);
                }
            }
        });
        cues.cue("flank_mark", 5, (CueKit k) -> {
            Vec3 across = CueKit.side(k.heading());
            if (k.during(0, 4)) {
                double t = k.age() / 4.0D;
                double reach = 0.8D - t * 0.65D;
                k.point(k.brush("instinct").tint(TamingCues.BLOOD), k.anchor().add(across.multiply(reach)), Vec3.ZERO);
                k.point(k.brush("instinct").tint(TamingCues.BLOOD), k.anchor().add(across.multiply(-reach)), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.growl", 0.3D, 1.3D);
            }
        });
        cues.cue("frozen_quarry", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("chrono_ring").tint(FROST), k.at(0.0D, 0.02D, 0.0D), Vec3.ZERO);
                k.ring(k.brush("clock_tick").tint(FROST), k.anchor(), 0.55D, 8, 0.0D, 0.0D);
                k.sound("minecraft:entity.player.hurt_freeze", 0.5D, 1.2D);
            }
            if (k.during(2, 10) && k.every(4)) {
                k.spiral(k.brush("clock_tick").tint(FROST), k.anchor(), Vec3.UP, 0.5D, 1.2D, 1.0D, 5, k.age() * 15.0D, 0.0D, 0.0D);
            }
            if (k.at(12)) {
                k.sound("minecraft:block.glass.hit", 0.3D, 1.8D);
            }
        });
        cues.cue("carrion_feast", 2, (CueKit k) -> {
            double radius = Math.max(0.6D, k.number("radius", 2.0D) * 0.5D);
            if (k.at(0)) {
                k.ring(k.brush("blood_mote").tint(TamingCues.BLOOD), k.at(0.0D, -0.4D, 0.0D), radius, 10, -radius / 8.0D, 0.0D);
                k.sound("minecraft:entity.generic.eat", 0.6D, 0.8D);
            }
        });
        cues.cue("pack_cleave", 6, (CueKit k) -> {
            Vec3 face = k.heading();
            if (k.during(0, 2)) {
                double t = k.age() / 2.0D;
                k.arc(k.brush("steel_spark").tint(TamingCues.BOND), k.anchor().add(face.multiply(-0.5D)), CueKit.turn(face, 50.0D - t * 100.0D),
                        0.7D, 40.0D, 3, 0.04D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.4D, 1.4D);
            }
        });
        cues.cue("hoglin_refuse", 12, (CueKit k) -> {
            Vec3 snout = k.anchor().add(k.look().multiply(0.7D)).add(0.0D, -0.3D, 0.0D);
            Vec3 across = CueKit.side(k.look());
            if (k.at(0) || k.at(4)) {
                k.cone(k.brush("minecraft:smoke"), snout.add(across.multiply(0.12D)), k.look().add(0.0D, -0.3D, 0.0D), 15.0D, 2, 0.08D, 0.12D);
                k.cone(k.brush("minecraft:smoke"), snout.add(across.multiply(-0.12D)), k.look().add(0.0D, -0.3D, 0.0D), 15.0D, 2, 0.08D, 0.12D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.hoglin.angry", 0.5D, 1.0D);
            }
            if (k.at(6)) {
                k.cone(k.brush("dirt_clod"), k.at(0.0D, -0.95D, 0.0D), k.look().multiply(-1.0D), 40.0D, 3, 0.08D, 0.12D);
            }
        });
        cues.cue("hoglin_bond", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("bond").tint(CRIMSON), k.at(0.0D, -0.7D, 0.0D), 0.8D, 10, -0.04D, 0.06D);
                k.sound("minecraft:entity.hoglin.ambient", 0.5D, 1.3D);
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.wolf.ambient", 0.3D, 0.7D);
            }
        });
        cues.cue("quarry_trophy", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("xp_glint").tint(GOLD), k.at(0.0D, 0.2D, 0.0D), 0.3D, 6, 0.06D, 0.0D);
                k.sound("minecraft:block.note_block.chime", 0.4D, 1.6D);
            }
        });
        cues.cue("kill_rush", 8, (CueKit k) -> {
            Vec3 dash = k.heading();
            if (k.at(0)) {
                k.point(k.brush("dustwave"), k.at(0.0D, 0.03D, 0.0D), Vec3.ZERO);
                k.cone(k.brush("dirt_clod"), k.at(0.0D, 0.1D, 0.0D), dash.multiply(-1.0D).add(0.0D, 0.5D, 0.0D), 30.0D, 5, 0.12D, 0.22D);
                k.sound("minecraft:entity.goat.long_jump", 0.5D, 1.2D);
            }
            if (k.during(1, 4)) {
                k.point(k.brush("speedline").tint(TamingCues.BOND), k.at(k.gauss(0.25D), 0.9D + k.gauss(0.3D), k.gauss(0.25D)), dash.multiply(-0.3D));
            }
        });
        cues.cue("lava_fetch", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.lava.pop", 0.6D, 1.0D);
            }
        });
    }

    private static void care(CueSet cues) {
        cues.cue("mule_stow", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("xp_glint").tint(GOLD), k.at(0.0D, 0.5D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D), 10.0D, 2, 0.08D, 0.1D);
            }
            if (k.at(3)) {
                k.ring(k.brush("paw").tint(LEATHER), k.at(0.0D, 0.15D, 0.0D), 0.35D, 5, 0.0D, 0.0D);
                k.sound("minecraft:entity.donkey.chest", 0.5D, 1.2D);
            }
        });
        cues.cue("volley_ready", 14, (CueKit k) -> {
            int arrows = Math.max(1, Math.min(8, k.integer("arrows", 3)));
            if (k.at(0)) {
                k.sound("minecraft:item.crossbow.loading_middle", 0.4D, 1.3D);
            }
            if (k.during(0, 8) && k.every(2)) {
                for (int arrow = 0; arrow < arrows; arrow++) {
                    Vec3 spoke = CueKit.turn(new Vec3(0.55D, 0.0D, 0.0D), k.age() * 25.0D + arrow * 360.0D / arrows);
                    k.point(k.brush("fletch"), k.anchor().add(spoke), Vec3.ZERO);
                }
            }
            if (k.at(10)) {
                k.sound("minecraft:item.crossbow.loading_end", 0.4D, 1.4D);
            }
        });
        cues.cue("pasture_bloom", 16, (CueKit k) -> {
            double radius = Math.max(1.0D, k.number("radius", 3.0D));
            if (k.at(0) || k.at(4) || k.at(8)) {
                Vec3 tuft = k.at(k.gauss(radius * 0.4D), -0.4D, k.gauss(radius * 0.4D));
                k.cone(k.brush("sprout").tint(TamingCues.GROWTH), tuft, Vec3.UP, 20.0D, 3, 0.04D, 0.08D);
                k.point(k.brush("pollen").tint(TamingCues.GROWTH), tuft.add(0.0D, 0.3D, 0.0D), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.grass.place", 0.4D, 1.3D);
            }
        });
        cues.cue("pedigree", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.chime", 0.4D, 1.8D);
            }
        });
        cues.cue("ration_heal", 6, (CueKit k) -> {
            Vec3 mouth = k.anchor().add(k.look().multiply(0.4D)).add(0.0D, -0.2D, 0.0D);
            if (k.at(0) || k.at(3)) {
                k.cone(k.brush("sawdust").tint(TamingCues.WARM), mouth, new Vec3(0.0D, -1.0D, 0.0D), 50.0D, 3, 0.03D, 0.06D);
                k.sound("minecraft:entity.generic.eat", 0.5D, 1.3D);
            }
        });
        cues.cue("saddlebag_strap", 12, (CueKit k) -> {
            Vec3 across = CueKit.side(k.look());
            if (k.during(0, 4)) {
                double t = k.age() / 4.0D;
                k.disc(k.brush("bond").tint(LEATHER), k.at(0.0D, -0.3D, 0.0D), CueKit.flat(k.look()), 0.3D + t * 0.15D, 4, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.horse.saddle", 0.5D, 1.2D);
            }
            if (k.at(5)) {
                k.point(k.brush("xp_glint").tint(GOLD), k.anchor().add(across.multiply(0.4D)).add(0.0D, -0.3D, 0.0D), Vec3.ZERO);
                k.point(k.brush("xp_glint").tint(GOLD), k.anchor().add(across.multiply(-0.4D)).add(0.0D, -0.3D, 0.0D), Vec3.ZERO);
            }
        });
        cues.cue("stillness", 1, (CueKit k) -> {
        });
        cues.cue("tide_refuse", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("bubble_stream"), k.anchor(), 0.25D, 6, 0.12D, 0.0D);
                k.sound("minecraft:block.bubble_column.bubble_pop", 0.5D, 1.0D);
            }
            if (k.at(4)) {
                k.scatter(k.brush("minecraft:bubble_pop"), k.anchor(), 4, 0.35D, 0.0D);
            }
        });
        cues.cue("tide_bond", 10, (CueKit k) -> {
            if (k.at(0) || k.at(4)) {
                k.spiral(k.brush("bubble_stream"), k.at(0.0D, -0.2D, 0.0D), Vec3.UP, 0.4D, 0.8D, 1.0D, 4, k.age() * 45.0D, 0.06D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.dolphin.play", 0.5D, 1.2D);
            }
        });
        cues.cue("hoof_vault", 2, (CueKit k) -> {
            Vec3 step = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("rock_chip").tint(TamingCues.STONE), k.at(0.0D, 0.1D, 0.0D), step.multiply(-1.0D).add(0.0D, 0.6D, 0.0D), 25.0D, 4, 0.1D, 0.18D);
                k.sound("minecraft:entity.horse.jump", 0.4D, 1.2D);
            }
        });
    }
}
