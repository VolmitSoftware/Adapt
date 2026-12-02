package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Blocking's coded cues. */
public final class BlockingCues {
    static final Rgb GUARD = new Rgb(127, 178, 229);
    static final Rgb WARD = new Rgb(150, 205, 255);
    static final Rgb STEEL = new Rgb(205, 214, 226);
    static final Rgb FORGE = new Rgb(255, 150, 60);
    static final Rgb ASH = new Rgb(90, 86, 82);
    static final Rgb BLOOD = new Rgb(176, 24, 24);
    static final Rgb RIFT = new Rgb(170, 90, 230);
    static final Rgb ENCHANT = new Rgb(176, 124, 255);
    static final Rgb SAP = new Rgb(120, 190, 70);
    static final Rgb WATER = new Rgb(92, 170, 230);
    static final Rgb INK = new Rgb(34, 30, 52);
    static final Rgb POLLEN = new Rgb(250, 214, 80);
    static final Rgb CHRONO = new Rgb(232, 200, 120);
    static final Rgb STONE = new Rgb(150, 146, 138);

    private BlockingCues() {
    }

    public static void register(CueSet cues) {
        guards(cues);
        tethers(cues);
        shields(cues);
        walls(cues);
        BlockingHitCues.register(cues);
    }

    private static void guards(CueSet cues) {
        cues.cue("parry", 1, (CueKit k) -> {
            Vec3 facing = shieldFacing(k);
            Vec3 shield = k.vector("dir", null) != null ? k.anchor() : shield(k, facing);
            if (k.at(0)) {
                k.disc(k.brush("guard_spark").tint(new Rgb(255, 255, 255)), shield, facing, 0.45D, 16, 0.0D, 0.0D);
                k.disc(k.brush("guard_spark").tint(GUARD), shield, facing, 0.2D, 12, 0.3D, 0.05D);
                k.point(k.brush("minecraft:flash"), shield, Vec3.ZERO);
                k.sound("minecraft:item.shield.block", 1.0D, 1.6D);
                k.sound("minecraft:block.bell.use", 0.6D, 1.9D);
            }
        });
        cues.cue("deflect", 10, (CueKit k) -> {
            if (k.flag("trail")) {
                Vec3 motion = k.motion();
                if (motion.lengthSquared() > 0.01D) {
                    k.line(k.brush("guard_spark").tint(GUARD), k.anchor().subtract(motion.multiply(0.7D)), k.anchor(), 3, Vec3.ZERO);
                }
                return;
            }
            Vec3 facing = direction(k);
            if (k.at(0)) {
                k.cone(k.brush("guard_spark").tint(GUARD), k.anchor().add(facing.multiply(0.5D)), facing, 35.0D, 10, 0.15D, 0.35D);
                k.disc(k.brush("ward_glyph").tint(WARD), k.anchor().add(facing.multiply(0.5D)), facing, 0.35D, 8, 0.0D, 0.0D);
                k.sound("minecraft:item.shield.block", 0.9D, 1.3D);
                k.sound("minecraft:entity.arrow.hit", 0.6D, 1.6D);
            }
        });
        cues.cue("counter", 10, (CueKit k) -> {
            Vec3 to = target(k);
            if (k.at(0)) {
                k.scatter(k.brush("guard_spark").tint(GUARD), k.anchor(), 6, 0.15D, 0.05D);
                k.sound("minecraft:item.shield.block", 0.7D, 1.8D);
            }
            if (k.during(1, 4)) {
                Vec3 from = k.anchor().add(to.subtract(k.anchor()).multiply((k.age() - 1) / 4.0D));
                Vec3 next = k.anchor().add(to.subtract(k.anchor()).multiply(k.age() / 4.0D));
                k.line(k.brush("guard_spark").tint(new Rgb(255, 255, 255)), from, next, 4, Vec3.ZERO);
            }
            if (k.at(4)) {
                k.sphere(k.brush("guard_spark").tint(GUARD), to, 0.2D, 10, 0.2D, false);
                k.sound("minecraft:entity.player.attack.crit", 0.8D, 1.2D);
            }
        });
        cues.cue("bash", 12, (CueKit k) -> {
            Vec3 forward = direction(k);
            double radius = k.number("radius", Math.min(5.0D, 1.5D + k.number("fall", 0.0D) * 0.35D));
            Vec3 ground = k.at(0.0D, 0.1D, 0.0D);
            if (k.at(0)) {
                k.cone(k.brush("guard_spark").tint(GUARD), k.at(0.0D, 1.0D, 0.0D).add(forward.multiply(0.7D)), forward, 30.0D, 8, 0.2D, 0.35D);
                k.cone(k.brush("dustwave"), ground.add(forward.multiply(0.6D)), forward, 35.0D, 5, 0.2D, 0.4D);
                k.sound("minecraft:item.shield.block", 1.0D, 0.7D);
                k.sound("minecraft:entity.player.attack.knockback", 0.9D, 0.8D);
            }
            if (k.during(1, 5)) {
                double reach = radius * k.age() / 5.0D;
                k.arc(k.brush("scuff"), ground, forward, reach, 80.0D, 4 + k.age(), 0.04D, 0.02D);
                k.arc(k.brush("rock_chip"), ground, forward, reach, 80.0D, 2 + k.age(), 0.0D, 0.18D);
            }
            if (k.flag("hype") && k.at(3)) {
                k.sound("minecraft:entity.generic.explode", 0.3D, 1.6D);
            }
        });
        cues.cue("bastion", 8, (CueKit k) -> {
            Vec3 feet = k.at(0.0D, 0.05D, 0.0D);
            if (k.at(0)) {
                k.ring(k.brush("scuff"), feet, 0.35D, 12, 0.14D, 0.03D);
                k.cone(k.brush("rock_chip").tint(STONE), feet, Vec3.UP, 75.0D, 5, 0.06D, 0.12D);
                k.sound("minecraft:block.gravel.step", 0.8D, 0.6D);
                k.sound("minecraft:item.shield.block", 0.4D, 0.6D);
            }
        });
        cues.cue("clang", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("guard_spark").tint(STEEL), k.anchor(), 0.25D, 12, 0.25D, 0.0D);
                k.sound("minecraft:block.anvil.land", 0.5D, 1.6D);
                k.sound("minecraft:block.bell.use", 0.4D, 1.4D);
            }
        });
        cues.cue("punch", 10, (CueKit k) -> {
            if (k.flag("uppercut")) {
                Vec3 fist = k.at(0.0D, 0.4D, 0.0D);
                if (k.at(0)) {
                    k.cone(k.brush("guard_spark"), fist, Vec3.UP, 20.0D, 8, 0.25D, 0.45D);
                    k.ring(k.brush("dustwave"), k.at(0.0D, 0.05D, 0.0D), 0.3D, 12, 0.2D, 0.0D);
                    k.sound("minecraft:entity.iron_golem.attack", 1.0D, 0.8D);
                }
                Vec3 target = k.entity("target");
                if (target != null && k.during(1, 6)) {
                    k.point(k.brush("speedline"), target.add(0.0D, 0.3D, 0.0D), new Vec3(0.0D, -0.1D, 0.0D));
                }
                return;
            }
            Vec3 to = target(k);
            int pips = Math.max(1, (int) k.number("pips", 1));
            if (k.during(0, 4)) {
                for (int pip = 0; pip < pips; pip++) {
                    double t = Math.min(1.0D, (k.age() + pip * 0.4D) / 4.0D);
                    Vec3 along = to.subtract(k.anchor());
                    k.point(k.brush("guard_spark").tint(GUARD), k.anchor().add(along.multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.5D, 0.0D),
                            Vec3.ZERO);
                }
            }
            if (k.at(5)) {
                k.point(k.brush("impact_ring"), to, Vec3.ZERO);
                k.sphere(k.brush("guard_spark").tint(GUARD), to, 0.2D, 8 + pips * 2, 0.22D, false);
                k.sound("minecraft:entity.iron_golem.attack", 0.9D, 1.0D);
            }
        });
        cues.cue("slash", 8, (CueKit k) -> {
            Vec3 forward = direction(k);
            if (k.during(0, 2)) {
                Vec3 side = CueKit.side(forward);
                double t = k.age() / 2.0D;
                Vec3 from = k.anchor().add(side.multiply(0.7D - t * 0.7D)).add(0.0D, 0.5D - t * 0.5D, 0.0D);
                Vec3 to = k.anchor().add(side.multiply(0.35D - t * 0.7D)).add(0.0D, 0.25D - t * 0.5D, 0.0D);
                k.line(k.brush("steel_spark").tint(STEEL), from, to, 4, forward.multiply(0.05D));
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.8D, 1.4D);
            }
            if (k.at(2)) {
                k.cone(k.brush("blood_drop").tint(BLOOD), k.anchor(), forward, 40.0D, 5, 0.08D, 0.16D);
            }
        });
        cues.cue("nova", 5, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("blood_drop").tint(BLOOD), k.anchor(), 0.3D, 24, 0.35D, false);
                k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.8D, 0.6D);
                k.sound("minecraft:entity.generic.explode", 0.3D, 1.4D);
            }
            if (k.at(4)) {
                k.ring(k.brush("blood_mote").tint(BLOOD), k.at(0.0D, -1.0D, 0.0D), 1.6D, 18, 0.0D, 0.0D);
            }
        });
        cues.cue("afterimage", 10, (CueKit k) -> {
            double solid = Math.max(0.2D, Math.min(1.0D, k.number("solid", 0.5D)));
            Vec3 shoulder = k.at(0.0D, 1.4D, 0.0D);
            Vec3 facing = CueKit.flat(k.look()).lengthSquared() > 1.0E-6D ? CueKit.flat(k.look()).normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            if (k.during(0, 3)) {
                double sweep = -60.0D + k.age() * 40.0D;
                Vec3 arm = CueKit.turn(facing, sweep).multiply(0.9D).add(0.0D, -0.3D - k.age() * 0.1D, 0.0D);
                k.line(k.brush("afterimage").tint(new Rgb(200, 205, 255)), shoulder, shoulder.add(arm), k.count(6, solid), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.nodamage", 0.4D, 1.6D);
            }
        });
        cues.cue("freeze", 200, (CueKit k) -> {
            double strength = k.envelope(4, 10);
            if (k.every(5) && k.count(1, strength) > 0) {
                Vec3 spoke = CueKit.turn(new Vec3(0.3D, 0.0D, 0.0D), k.age() * 12.0D);
                k.point(k.brush("clock_tick").tint(CHRONO), k.anchor().add(spoke), Vec3.ZERO);
                k.point(k.brush("chrono_ring").tint(CHRONO), k.anchor().subtract(spoke), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.bell.resonate", 0.3D, 1.9D);
            }
        });
        cues.cue("curve", 10, (CueKit k) -> {
            Vec3 motion = k.motion();
            if (motion.lengthSquared() > 0.01D) {
                k.line(k.brush("speedline"), k.anchor().subtract(motion.multiply(0.6D)), k.anchor(), 3, Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.arrow.shoot", 0.4D, 0.6D);
            }
        });
        cues.cue("read_arc", 40, (CueKit k) -> {
            Vec3 motion = k.motion();
            if (motion.lengthSquared() < 1.0E-4D || !k.every(2)) {
                return;
            }
            Vec3 at = k.anchor();
            Vec3 velocity = motion;
            for (int step = 0; step < 12; step++) {
                at = at.add(velocity.multiply(2.0D));
                velocity = velocity.multiply(0.98D).add(0.0D, -0.1D, 0.0D);
                k.point(k.brush("guard_spark").tint(GUARD), at, Vec3.ZERO);
            }
        });
        cues.cue("stun", 40, (CueKit k) -> {
            double strength = k.envelope(2, 8);
            if (k.at(0)) {
                k.disc(k.brush("impact_ring"), k.anchor(), k.look(), 0.3D, 8, 0.1D, 0.0D);
                k.sound("minecraft:block.anvil.land", 0.4D, 0.6D);
            }
            if (k.every(4) && k.count(1, strength) > 0) {
                for (int star = 0; star < 3; star++) {
                    Vec3 spoke = CueKit.turn(new Vec3(0.4D, 0.0D, 0.0D), k.age() * 12.0D + star * 120.0D);
                    k.point(k.brush("impact_ring").tint(new Rgb(255, 230, 128)), k.at(0.0D, 1.1D, 0.0D).add(spoke), Vec3.ZERO);
                }
            }
        });
    }

    private static void tethers(CueSet cues) {
        cues.cue("interpose", 10, (CueKit k) -> {
            Vec3 to = target(k);
            Rgb tint = k.color("tint", WARD);
            if (k.at(0)) {
                k.disc(k.brush("ward_glyph").tint(tint), k.anchor(), to.subtract(k.anchor()), 0.25D, 8, 0.08D, 0.0D);
                k.sound("minecraft:item.shield.block", 0.6D, 1.5D);
            }
            if (k.during(0, 5)) {
                Vec3 along = to.subtract(k.anchor());
                double t = k.age() / 5.0D;
                k.line(k.brush("ward_glyph").tint(tint), k.anchor(), to, 10, Vec3.ZERO);
                k.sphere(k.brush("guard_spark").tint(tint), k.anchor().add(along.multiply(t)), 0.08D, 4, 0.04D, false);
            }
            if (k.at(5)) {
                if (k.flag("soften")) {
                    k.ring(k.brush("dustwave"), to.add(0.0D, -0.95D, 0.0D), 0.3D, 10, 0.06D, 0.02D);
                    k.sound("minecraft:block.wool.fall", 0.6D, 1.0D);
                } else {
                    k.disc(k.brush("ward_glyph").tint(tint), to, to.subtract(k.anchor()), 0.3D, 8, 0.0D, 0.0D);
                }
            }
        });
        cues.cue("stream", 10, (CueKit k) -> {
            Vec3 to = target(k);
            if (k.during(0, 6)) {
                double t = k.age() / 6.0D;
                Vec3 along = to.subtract(k.anchor());
                Vec3 at = k.anchor().add(along.multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.3D, 0.0D);
                k.scatter(k.brush("blood_mote").tint(BLOOD), at, 3, 0.05D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.drink", 0.4D, 0.6D);
            }
            if (k.at(6)) {
                k.disc(k.brush("blood_mote").tint(BLOOD), to, to.subtract(k.anchor()), 0.2D, 6, 0.0D, 0.0D);
            }
        });
        cues.cue("swarm", 30, (CueKit k) -> {
            Vec3 to = target(k);
            if (k.at(0)) {
                k.sound("minecraft:entity.bee.loop_aggressive", 0.6D, 1.2D);
            }
            if (k.every(3)) {
                Vec3 along = to.subtract(k.anchor());
                double t = Math.min(1.0D, k.age() / 18.0D);
                Vec3 at = k.anchor().add(along.multiply(t));
                for (int bee = 0; bee < 3; bee++) {
                    Vec3 wobble = CueKit.turn(new Vec3(0.25D, Math.sin(k.age() + bee) * 0.15D, 0.0D), k.age() * 60.0D + bee * 120.0D);
                    k.point(k.brush("pollen").tint(POLLEN), at.add(wobble), Vec3.ZERO);
                }
            }
        });
        cues.cue("glint_flow", 14, (CueKit k) -> {
            Vec3 to = target(k);
            Vec3 along = to.subtract(k.anchor());
            if (k.during(0, 8) && k.every(2)) {
                double t = k.age() / 8.0D;
                k.spiral(k.brush("glyph").tint(ENCHANT), k.anchor().add(along.multiply(t)), along, 0.2D, 0.4D, 1.0D, 4,
                        k.age() * 50.0D, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.7D, 1.4D);
            }
            if (k.at(9)) {
                k.disc(k.brush("lapis_mote"), to, along, 0.3D, 8, 0.05D, 0.0D);
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.6D);
            }
        });
        cues.cue("rift_tear", 14, BlockingCues::riftTear);
        cues.cue("ink", 1, (CueKit k) -> {
            double radius = k.number("radius", 2.0D);
            if (k.at(0)) {
                k.sphere(k.brush("ink").tint(INK), k.anchor(), 0.2D, 20, 0.12D + radius * 0.06D, false);
                k.sound("minecraft:entity.glow_squid.squirt", 0.8D, 0.8D);
            }
        });
    }

    private static void shields(CueSet cues) {
        cues.cue("temper", 10, (CueKit k) -> rim(k, "forge_spark", FORGE, "minecraft:block.anvil.use", 0.4D, 1.6D, (CueKit kit,
                Vec3 shield, Vec3 facing) -> {
            if (kit.during(1, 6)) {
                kit.point(kit.brush("ember").tint(FORGE), shield.add(kit.gauss(0.2D), -0.3D, kit.gauss(0.2D)), new Vec3(0.0D, 0.04D, 0.0D));
            }
        }));
        cues.cue("temper_glyph", 14, (CueKit k) -> rim(k, "glyph", ENCHANT, "minecraft:block.enchantment_table.use", 0.6D, 1.2D,
                (CueKit kit, Vec3 shield, Vec3 facing) -> {
            if (kit.during(2, 10) && kit.every(2)) {
                kit.spiral(kit.brush("glyph").tint(ENCHANT), shield.add(facing.multiply(0.6D)), facing.multiply(-1.0D), 0.35D - kit.age() * 0.025D,
                        0.5D, 0.5D, 4, kit.age() * 40.0D, 0.0D, 0.0D);
            }
            if (kit.at(10)) {
                kit.arc(kit.brush("forge_spark").tint(FORGE), shield, facing, 0.4D, 180.0D, 8, 0.03D, 0.0D);
            }
        }));
        cues.cue("drench", 12, (CueKit k) -> rim(k, "tide_glint", WATER, "minecraft:entity.generic.splash", 0.4D, 1.4D,
                (CueKit kit, Vec3 shield, Vec3 facing) -> {
            if (kit.during(1, 9) && kit.every(2)) {
                Vec3 edge = shield.add(CueKit.side(facing).multiply(kit.gauss(0.3D))).add(0.0D, -0.4D, 0.0D);
                kit.point(kit.brush("minecraft:dripping_water"), edge, Vec3.ZERO);
            }
        }));
        cues.cue("sap", 12, (CueKit k) -> rim(k, "sprout", SAP, "minecraft:block.honey_block.slide", 0.5D, 1.3D,
                (CueKit kit, Vec3 shield, Vec3 facing) -> {
            if (kit.during(1, 8)) {
                Vec3 side = CueKit.side(facing);
                double t = kit.age() / 8.0D;
                kit.point(kit.dust(SAP, 0.8F), shield.add(side.multiply(0.4D - t * 0.8D)).add(0.0D, 0.3D - t * 0.6D, 0.0D), Vec3.ZERO);
                kit.point(kit.dust(SAP, 0.8F), shield.add(side.multiply(-0.4D + t * 0.8D)).add(0.0D, 0.3D - t * 0.6D, 0.0D), Vec3.ZERO);
            }
        }));
        cues.cue("chain_links", 8, (CueKit k) -> {
            Vec3 facing = shieldFacing(k);
            Vec3 shield = shield(k, facing);
            int pieces = Math.max(1, (int) k.number("pieces", 2.0D));
            if (k.during(0, 3)) {
                double angle = -80.0D + k.age() * 55.0D;
                Vec3 link = shield.add(CueKit.side(facing).multiply(Math.cos(Math.toRadians(angle)) * 0.45D))
                        .add(0.0D, Math.sin(Math.toRadians(angle)) * 0.45D, 0.0D);
                k.scatter(k.brush("steel_spark").tint(STEEL), link, pieces + 1, 0.03D, 0.02D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_chain", 0.8D, 1.2D);
            }
        });
        cues.cue("resolve", 5, (CueKit k) -> {
            Vec3 facing = direction(k);
            Vec3 shield = k.anchor().add(facing.multiply(0.5D));
            if (k.at(0)) {
                k.disc(k.brush("steel_spark").tint(STEEL), shield, facing, 0.45D, 14, -0.04D, 0.0D);
                k.sound("minecraft:item.armor.equip_iron", 0.6D, 1.2D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.beacon.power_select", 0.3D, 1.8D);
            }
        });
        cues.cue("shield_flow", 4, (CueKit k) -> {
            Vec3 facing = direction(k);
            int stacks = Math.max(1, (int) k.number("stacks", 1.0D));
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, k.number("pitch", 1.0D));
            }
            if (k.at(3)) {
                k.arc(k.brush("steel_spark").tint(STEEL), k.anchor(), facing, 0.5D, 30.0D + stacks * 15.0D, 3 + stacks, 0.0D, 0.0D);
            }
        });
        cues.cue("ash_gutter", 1, (CueKit k) -> {
            Vec3 facing = direction(k);
            Vec3 shield = k.anchor().add(facing.multiply(0.5D));
            if (k.at(0)) {
                k.arc(k.brush("ember").tint(FORGE), shield, facing, 0.4D, 160.0D, 8, 0.05D, 0.02D);
                k.sound("minecraft:block.fire.extinguish", 0.3D, 1.6D);
            }
        });
        cues.cue("stone_flecks", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.step", 0.5D, 0.7D);
            }
        });
        cues.cue("tonic_swirl", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.6D, 1.3D);
            }
            if (k.at(11)) {
                k.sound("minecraft:entity.generic.drink", 0.4D, 1.4D);
            }
        });
        cues.cue("spring", 8, (CueKit k) -> {
            if (k.flag("struck")) {
                if (k.at(0)) {
                    k.cone(k.brush("minecraft:item_slime"), k.anchor(), k.look().multiply(-1.0D), 40.0D, 6, 0.1D, 0.2D);
                    k.sound("minecraft:entity.slime.squish", 0.7D, 1.2D);
                }
                return;
            }
            Vec3 facing = shieldFacing(k);
            Vec3 shield = shield(k, facing);
            if (k.during(0, 4)) {
                double flex = Math.sin(k.age() * Math.PI / 2.0D) * 0.12D;
                k.disc(k.brush("ward_glyph").tint(new Rgb(140, 220, 120)), shield.add(facing.multiply(flex)), facing, 0.4D, 10, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.piston.extend", 0.6D, 1.6D);
            }
        });
        cues.cue("rune_knock", 9, (CueKit k) -> {
            int count = Math.max(2, (int) k.number("count", 3.0D));
            if (k.at(0)) {
                k.cone(k.brush("glyph").tint(ENCHANT), k.anchor(), Vec3.UP, 70.0D, count, 0.08D, 0.16D);
                k.sound("minecraft:block.enchantment_table.use", 0.6D, 0.7D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.amethyst_cluster.break", 0.4D, 0.8D);
            }
        });
        cues.cue("multi_armor", 6, (CueKit k) -> {
            Vec3 back = k.at(0.0D, 1.3D, 0.0D).subtract(CueKit.flat(k.look()).multiply(0.3D));
            Vec3 side = CueKit.side(k.look());
            if (k.during(0, 5) && !k.firstPersonActor()) {
                double open = (k.age() + 1) / 6.0D;
                for (int wing = -1; wing <= 1; wing += 2) {
                    Vec3 tip = back.add(side.multiply(wing * 1.2D * open)).add(0.0D, 0.2D * open, 0.0D);
                    k.line(k.brush("steel_spark").tint(STEEL), back, tip, 4, Vec3.ZERO);
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_elytra", 1.0D, 0.8D);
            }
            if (k.at(5)) {
                k.sound("minecraft:block.conduit.activate", 0.4D, 1.4D);
            }
        });
        cues.cue("multi_armor_fold", 7, (CueKit k) -> {
            Vec3 back = k.at(0.0D, 1.3D, 0.0D).subtract(CueKit.flat(k.look()).multiply(0.3D));
            Vec3 side = CueKit.side(k.look());
            if (k.during(0, 5) && !k.firstPersonActor()) {
                double open = 1.0D - (k.age() / 6.0D);
                for (int wing = -1; wing <= 1; wing += 2) {
                    Vec3 tip = back.add(side.multiply(wing * 1.2D * open)).add(0.0D, 0.2D * open, 0.0D);
                    k.line(k.brush("steel_spark").tint(STEEL), back, tip, 4, Vec3.ZERO);
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_elytra", 1.0D, 0.7D);
            }
            if (k.at(6)) {
                k.sound("minecraft:item.armor.equip_iron", 0.8D, 0.9D);
            }
        });
    }

    private static void walls(CueSet cues) {
        cues.cue("rampart", 14, (CueKit k) -> {
            Id block = k.id("block", null);
            int count = Math.max(1, (int) k.number("count", 3));
            if (k.during(0, 6) && k.every(2)) {
                k.cone(k.block(block), k.anchor(), Vec3.UP, 30.0D, 4 + count, 0.1D, 0.25D);
                k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.7D + k.age() * 0.05D);
            }
            if (k.at(8)) {
                k.ring(k.brush("dirt_clod"), k.anchor(), 1.0D, 10, 0.05D, 0.0D);
                k.sound("minecraft:block.gravel.place", 0.8D, 0.7D);
            }
        });
        cues.cue("ward_wall", 20, (CueKit k) -> {
            Vec3 facing = CueKit.flat(k.vector("facing", k.look()));
            Vec3 side = CueKit.side(facing.lengthSquared() > 1.0E-6D ? facing : new Vec3(0.0D, 0.0D, 1.0D));
            int width = Math.max(1, (int) k.number("width", 3));
            if (k.during(0, 8) && k.every(2)) {
                double height = k.age() * 0.3D;
                for (int cell = 0; cell < width; cell++) {
                    double offset = cell - (width - 1) / 2.0D;
                    k.point(k.brush("ward_glyph").tint(WARD), k.anchor().add(side.multiply(offset)).add(0.0D, height - 1.0D, 0.0D), Vec3.ZERO);
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.activate", 0.4D, 1.6D);
            }
            if (k.at(10)) {
                k.line(k.brush("guard_spark").tint(WARD), k.anchor().add(side.multiply(-width / 2.0D)).add(0.0D, 1.4D, 0.0D),
                        k.anchor().add(side.multiply(width / 2.0D)).add(0.0D, 1.4D, 0.0D), width * 3, Vec3.ZERO);
                k.sound("minecraft:item.shield.block", 0.6D, 1.4D);
            }
        });
        cues.cue("cover", 20, (CueKit k) -> {
            double reach = Math.min(2.5D, FieldLookCues.radius(k));
            if (k.every(6)) {
                for (double row = 0.4D; row < 2.2D; row += 0.8D) {
                    k.arc(k.brush("ward_glyph").tint(WARD), k.at(0.0D, row, 0.0D), k.look(), reach, k.number("arc", 120.0D),
                            FieldLookCues.across(k, 3.0D, 4, 9), 0.0D, 0.0D);
                }
            }
            if (k.every(20)) {
                k.arc(k.brush("guard_spark").tint(GUARD), k.at(0.0D, 2.2D, 0.0D), k.look(), reach, k.number("arc", 120.0D), 5, 0.0D, 0.0D);
            }
        });
        cues.cue("shieldbearers_pack", 20, (CueKit k) -> {
            if (k.flag("heal")) {
                if (k.at(0)) {
                    k.ring(k.brush("paw"), k.at(0.0D, 0.1D, 0.0D), 0.6D, 8, -0.05D, 0.03D);
                    k.sound("minecraft:entity.wolf.pant", 0.5D, 1.3D);
                }
                return;
            }
            if (k.flag("blocked")) {
                if (k.at(0)) {
                    k.cone(k.brush("guard_spark").tint(GUARD), k.anchor(), Vec3.UP, 80.0D, 8, 0.1D, 0.2D);
                    k.disc(k.brush("ward_glyph").tint(WARD), k.anchor(), k.look(), 0.35D, 8, 0.0D, 0.0D);
                    k.sound("minecraft:item.shield.block", 0.8D, 1.4D);
                }
                return;
            }
            double reach = Math.max(1.0D, Math.min(FieldLookCues.radius(k), k.number("halfWidth", 1.5D) + 1.0D));
            Vec3 behind = CueKit.flat(k.look()).multiply(-1.0D);
            if (k.every(8)) {
                for (double row = 0.3D; row < 2.0D; row += 0.8D) {
                    k.arc(k.brush("ward_glyph").tint(WARD), k.at(0.0D, row, 0.0D), behind, reach * (1.0D - row * 0.2D), 140.0D,
                            FieldLookCues.across(k, 3.0D, 4, 9), 0.0D, 0.0D);
                }
            }
        });
    }

    /** A rift tear: opening at the anchor, a trail to vector {@code to}, a burst, or a mouth swallowing an item. */
    static void riftTear(CueKit k) {
        Vec3 to = k.vector("to", null);
        if (k.flag("swallow")) {
            Vec3 mouth = k.at(0.0D, 0.5D, 0.0D);
            if (k.during(0, 8) && k.every(2)) {
                k.ring(k.brush("tear_edge").tint(RIFT), mouth.add(0.0D, -0.4D, 0.0D), 0.3D * (1.0D - k.age() / 10.0D), 8, -0.02D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.ender_chest.open", 0.5D, 1.4D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.ender_chest.close", 0.5D, 1.4D);
            }
            return;
        }
        if (k.flag("burst")) {
            if (k.at(0)) {
                k.sphere(k.brush("pocket_rift").tint(RIFT), k.anchor(), 0.3D, 20, 0.3D, false);
                k.disc(k.brush("tear_edge").tint(RIFT), k.anchor(), k.look(), 0.5D, 14, 0.12D, 0.0D);
                k.sound("minecraft:entity.enderman.teleport", 0.8D, 0.8D);
                k.sound("minecraft:block.glass.break", 0.5D, 0.7D);
            }
            return;
        }
        tear(k, k.anchor(), k.flag("arrive"));
        if (to != null) {
            if (k.flag("trail") && k.during(0, 4)) {
                k.line(k.brush("afterimage").tint(RIFT), k.anchor(), to.add(0.0D, 0.5D, 0.0D), 8, Vec3.ZERO);
            }
        }
    }

    /** A flash along a shield rim: sparks round the edge in {@code tint}, then {@code extra}. */
    private static void rim(CueKit k, String particle, Rgb tint, String sound, double volume, double pitch, Rim extra) {
        Vec3 facing = shieldFacing(k);
        Vec3 shield = k.anchor().add(CueKit.flat(facing).multiply(0.45D));
        if (k.at(0)) {
            k.disc(k.brush(particle).tint(tint), shield, facing, 0.4D, 14, 0.0D, 0.0D);
            k.sound(sound, volume, pitch);
        }
        extra.draw(k, shield, facing);
    }

    @FunctionalInterface
    private interface Rim {
        void draw(CueKit kit, Vec3 shield, Vec3 facing);
    }

    /** Where the rift opens: a tear that widens, holds and seals, or for {@code arrive} the far end re-forming. */
    private static void tear(CueKit k, Vec3 at, boolean arrive) {
        double open = k.age() < 3 ? (k.age() + 1) / 3.0D : Math.max(0.1D, (k.lifetime() - k.age()) / (double) (k.lifetime() - 3));
        if (k.every(2)) {
            k.disc(k.brush("tear_edge").tint(RIFT), at, Vec3.UP.add(CueKit.flat(k.look())), 0.5D * open, 10, -0.02D, 0.0D);
        }
        if (k.at(1)) {
            k.sphere(k.brush("pocket_rift").tint(RIFT), at, 0.3D, 10, arrive ? -0.06D : 0.1D, false);
            k.sound("minecraft:entity.enderman.teleport", 0.7D, arrive ? 1.0D : 1.3D);
        }
    }

    /** The shield's facing: vector {@code dir}, else the followed entity's level look. */
    private static Vec3 shieldFacing(CueKit k) {
        Vec3 dir = k.vector("dir", null);
        Vec3 facing = dir != null && dir.lengthSquared() > 1.0E-6D ? dir : k.look();
        return facing.normalize();
    }

    /** The shield face in front of a player anchored at the feet. */
    private static Vec3 shield(CueKit k, Vec3 facing) {
        return k.at(0.0D, 1.2D, 0.0D).add(CueKit.flat(facing).multiply(0.5D));
    }

    /** The end of a tether: entity or vector argument {@code to}, else the anchor. */
    private static Vec3 target(CueKit k) {
        return k.anchor().add(UnarmedCues.offset(k));
    }

    /** A level heading from vector {@code dir}, else the cue's heading. */
    private static Vec3 direction(CueKit k) {
        return UnarmedCues.direction(k);
    }
}
