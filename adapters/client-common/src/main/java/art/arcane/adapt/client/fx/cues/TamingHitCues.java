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
        cues.cue("guard_brace", 8, (CueKit k) -> {
            Vec3 front = k.heading();
            NatureLooks.crescentWall(k, 0, k.at(0.0D, -0.25D, 0.0D), 0.55D, 0.0D, 0.5D, NatureLooks.angle(front) - Math.PI / 4.0D,
                    Looks.strength(k, 1.0D, 4.0D), WARD.packed());
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.7D, 1.1D);
                k.sound("minecraft:entity.wolf.hurt", 0.4D, 1.3D);
            }
        });
        cues.cue("strider_ember", 1, (CueKit k) -> {
        });
        cues.cue("mounted_strike", 6, (CueKit k) -> {
            Vec3 drive = k.heading();
            Vec3 across = CueKit.side(drive);
            double power = Math.max(4.0D, k.number("power", 5.0D));
            Vec3 high = k.anchor().add(across.multiply(0.5D)).add(0.0D, 0.7D, 0.0D);
            Vec3 low = k.anchor().add(across.multiply(-0.5D)).add(0.0D, -0.3D, 0.0D);
            double reach = Shells.ease((k.age() + 1.0D) / 2.0D);
            Looks.tether(k, 0, high, high.add(low.subtract(high).multiply(reach)), 0.03D, Looks.strength(k, 1.0D, 3.0D),
                    TamingCues.STEEL.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.horse.breathe", 0.4D, 0.9D);
                k.sound("minecraft:item.trident.return", 0.35D, 1.3D);
            }
            if (k.at(2)) {
                k.cone(k.brush("steel_spark").tint(TamingCues.BOND), k.anchor(), drive, 35.0D, (int) Math.min(8.0D, power), 0.15D, 0.3D);
            }
        });
        cues.cue("mount_guard", 6, (CueKit k) -> {
            Vec3 front = k.heading();
            NatureLooks.crescentWall(k, 0, k.at(0.0D, -0.2D, 0.0D), 0.45D, 0.0D, 0.4D, NatureLooks.angle(front) - Math.PI / 4.0D,
                    Looks.strength(k, 1.0D, 3.0D), BARDING.packed());
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.3D, 1.4D);
            }
        });
        cues.cue("pain_split", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("blood_mote").tint(AMBER), k.anchor(), 4, 0.1D, 0.03D);
                k.sound("minecraft:block.amethyst_cluster.hit", 0.55D, 0.8D);
            }
            if (k.age() >= 2) {
                double reach = Shells.ease((k.age() - 1.0D) / 3.0D);
                double strength = Looks.strength(k, 3.0D, 3.0D);
                for (int spoke = 0; spoke < 3; spoke++) {
                    Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), spoke * 120.0D + 20.0D);
                    Vec3 end = k.anchor().add(out.multiply(0.8D * reach)).add(0.0D, -0.3D * reach, 0.0D);
                    Looks.tether(k, spoke, k.anchor(), end, 0.02D, strength, AMBER.packed());
                }
            }
        });
        cues.cue("empathy", 12, (CueKit k) -> {
            if (k.age() < 10) {
                NatureLooks.paws(k, 2, k.at(0.0D, 0.02D, 0.0D), 0.7D, Math.min(Shells.ease((k.age() + 1.0D) / 2.0D),
                        Shells.ease((10.0D - k.age()) / 4.0D)), TamingCues.GROWTH.packed());
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.pant", 0.7D, 1.2D);
            }
            if (k.age() >= 3) {
                double strength = Math.min(Shells.ease((k.age() - 2.0D) / 2.0D), Shells.ease((12.0D - k.age()) / 4.0D));
                Looks.swirl(k, 0, k.at(0.0D, 0.3D, 0.0D), 0.5D, 0.8D, k.age() * 0.06D, strength, TamingCues.WARM.packed());
            }
            if (k.at(4)) {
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
                k.scatter(k.brush("bark"), k.anchor(), 6, 0.3D, 0.08D);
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
        cues.cue("pack_smash", 8, (CueKit k) -> {
            Looks.wave(k, 0, k.at(0.0D, 0.02D, 0.0D), 0.2D, 1.2D, TamingCues.STONE.packed());
            if (k.at(0)) {
                k.point(k.brush("impact_ring").tint(TamingCues.BOND), k.at(0.0D, 0.05D, 0.0D), Vec3.ZERO);
                k.cone(k.brush("rock_chip").tint(TamingCues.STONE), k.at(0.0D, 0.1D, 0.0D), Vec3.UP, 70.0D, 8, 0.15D, 0.25D);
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
        cues.cue("catapult_burst", 6, (CueKit k) -> {
            Looks.wave(k, 0, k.at(0.0D, -0.4D, 0.0D), 0.3D, 1.4D, 0xF0F4FF);
            if (k.at(0)) {
                k.sound("minecraft:entity.breeze.wind_burst", 0.6D, 1.2D);
            }
        });
        cues.cue("smoke_cover", 20, (CueKit k) -> {
            double swell = Shells.ease((k.age() + 1.0D) / 5.0D);
            Looks.shell(k, 0, k.anchor(), 0.4D + 0.6D * swell, false, Looks.strength(k, 2.0D, 8.0D) * 0.6D, 0x8A8A86);
            if (k.at(0)) {
                k.sound("minecraft:block.fire.extinguish", 0.5D, 0.7D);
            }
            if (k.at(8)) {
                k.scatter(k.brush("smoke_volume", "minecraft:campfire_cosy_smoke"), k.at(0.0D, 0.6D, 0.0D), 5, 0.5D, 0.02D);
            }
        });
        cues.cue("sidestep", 2, (CueKit k) -> {
            Vec3 slip = k.heading();
            if (k.at(0)) {
                k.point(k.brush("afterimage").tint(TamingCues.BOND), k.anchor().add(slip.multiply(-0.4D)), Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.nodamage", 0.4D, 1.6D);
            }
        });
        cues.cue("shield_mend", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.use", 0.25D, 1.8D);
            }
        });
        cues.cue("hound_brace", 6, (CueKit k) -> {
            Vec3 front = k.heading();
            Vec3 face = k.anchor().add(front.multiply(0.4D));
            NatureLooks.crescentWall(k, 0, k.at(0.0D, -0.2D, 0.0D), 0.45D, 0.0D, 0.4D, NatureLooks.angle(front) - Math.PI / 4.0D,
                    Looks.strength(k, 1.0D, 3.0D), TamingCues.STONE.packed());
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.35D, 1.6D);
            }
            if (k.at(1)) {
                k.cone(k.brush("steel_spark").tint(TamingCues.STEEL), face, front.add(0.0D, 0.4D, 0.0D), 50.0D, 4, 0.1D, 0.2D);
            }
        });
        cues.cue("splash_guard", 8, (CueKit k) -> {
            NatureLooks.creep(k, 0, k.at(0.0D, -0.4D, 0.0D), 0.2D + 0.6D * Shells.ease((k.age() + 1.0D) / 5.0D),
                    Looks.strength(k, 1.0D, 4.0D), 0x8FC8F0);
            if (k.at(0)) {
                k.cone(k.brush("minecraft:splash"), k.anchor(), Vec3.UP, 60.0D, 8, 0.15D, 0.25D);
                k.sound("minecraft:entity.generic.splash", 0.5D, 1.3D);
            }
        });
        cues.cue("shield_sunder", 10, (CueKit k) -> {
            Vec3 front = k.heading();
            Vec3 shield = k.anchor().add(front.multiply(0.45D));
            if (k.age() < 6) {
                double split = Shells.ease((k.age() + 1.0D) / 2.0D);
                Vec3 top = shield.add(0.0D, 0.35D, 0.0D);
                Looks.tether(k, 0, top, top.add(0.0D, -0.7D * split, 0.0D), 0.02D, Looks.strength(k, 1.0D, 3.0D),
                        TamingCues.STEEL.packed());
            }
            if (k.at(0)) {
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
            if (k.age() < 7) {
                double t = Shells.ease((k.age() + 1.0D) / 3.0D);
                double strength = Looks.strength(k, 1.0D, 4.0D);
                for (int claw = -1; claw <= 1; claw++) {
                    Vec3 lane = across.multiply(claw * 0.18D);
                    Vec3 top = k.anchor().add(lane).add(face.multiply(-0.3D)).add(0.0D, 0.45D, 0.0D);
                    Vec3 bottom = k.anchor().add(lane).add(face.multiply(-0.3D)).add(0.0D, -0.45D, 0.0D);
                    Looks.tether(k, claw + 1, top, top.add(bottom.subtract(top).multiply(t)), 0.02D, strength,
                            TamingCues.BLOOD.packed());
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
                k.sound("minecraft:entity.player.hurt_freeze", 0.5D, 1.2D);
            }
            if (k.during(1, 14)) {
                double strength = Math.min(Shells.ease((k.age() - 0.5D) / 3.0D), Shells.ease((14.0D - k.age()) / 4.0D));
                Looks.swirl(k, 0, k.anchor(), 0.55D, 1.2D, k.age() * 0.03D, strength, FROST.packed());
            }
            if (k.at(12)) {
                k.sound("minecraft:block.glass.hit", 0.3D, 1.8D);
            }
        });
        cues.cue("carrion_feast", 12, (CueKit k) -> {
            double radius = Math.max(0.6D, k.number("radius", 2.0D) * 0.5D);
            double close = Shells.ease((k.age() + 1.0D) / 10.0D);
            NatureLooks.creep(k, 0, k.at(0.0D, -0.45D, 0.0D), radius * (1.0D - 0.6D * close), Looks.strength(k, 1.0D, 4.0D),
                    TamingCues.BLOOD.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.eat", 0.6D, 0.8D);
            }
        });
        cues.cue("pack_cleave", 6, (CueKit k) -> {
            Vec3 face = k.heading();
            double sweep = Math.toRadians(70.0D - 50.0D * k.age());
            NatureLooks.crescentWall(k, 0, k.at(0.0D, -0.2D, 0.0D).add(face.multiply(-0.3D)), 0.8D, 0.0D, 0.25D,
                    NatureLooks.angle(face) + sweep, Looks.strength(k, 1.0D, 3.0D), TamingCues.BOND.packed());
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
        cues.cue("hoglin_bond", 12, (CueKit k) -> {
            double cinch = Shells.ease((k.age() + 1.0D) / 4.0D);
            NatureLooks.collar(k, 0, k.at(0.0D, 0.1D, 0.0D), 0.85D - 0.2D * cinch, Looks.strength(k, 1.0D, 4.0D), CRIMSON.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.hoglin.ambient", 0.5D, 1.3D);
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.wolf.ambient", 0.3D, 0.7D);
            }
        });
        cues.cue("quarry_trophy", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("xp_glint").tint(GOLD), k.at(0.0D, 0.2D, 0.0D), 5, 0.2D, 0.05D);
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
            if (k.age() >= 3) {
                double cinch = Shells.ease((k.age() - 2.0D) / 3.0D);
                NatureLooks.collar(k, 0, k.at(0.0D, 0.15D, 0.0D), 0.7D - 0.15D * cinch, Looks.strength(k, 4.0D, 3.0D), LEATHER.packed());
            }
            if (k.at(3)) {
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
            double cinch = Shells.ease((k.age() + 1.0D) / 5.0D);
            NatureLooks.collar(k, 0, k.at(0.0D, -0.3D, 0.0D), 0.75D - 0.2D * cinch, Looks.strength(k, 1.0D, 4.0D), LEATHER.packed());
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
                k.scatter(k.brush("bubble_stream"), k.anchor(), 5, 0.2D, 0.08D);
                k.sound("minecraft:block.bubble_column.bubble_pop", 0.5D, 1.0D);
            }
            if (k.at(4)) {
                k.scatter(k.brush("minecraft:bubble_pop"), k.anchor(), 4, 0.35D, 0.0D);
            }
        });
        cues.cue("tide_bond", 10, (CueKit k) -> {
            Looks.gather(k, 0, k.at(0.0D, -0.2D, 0.0D), 0.55D, 0.8D, 0x5CBEE6);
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
