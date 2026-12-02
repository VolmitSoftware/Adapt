package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Unarmed's coded cues. */
public final class UnarmedCues {
    static final Rgb CHI = new Rgb(150, 232, 214);
    static final Rgb GLASS = new Rgb(216, 240, 255);
    static final Rgb LEATHER = new Rgb(139, 90, 43);
    static final Rgb STAR = new Rgb(255, 230, 128);
    static final Rgb GUARD = new Rgb(127, 178, 229);
    static final Rgb RANGED = new Rgb(201, 164, 106);
    static final Rgb HUNTER = new Rgb(163, 38, 42);
    static final Rgb BLOOD = new Rgb(176, 24, 24);
    static final Rgb DISCOVERY = new Rgb(127, 211, 255);
    static final Rgb ENCHANT = new Rgb(176, 124, 255);
    static final Rgb HERB = new Rgb(143, 209, 106);
    static final Rgb DIRT = new Rgb(122, 90, 58);
    static final Rgb SEA = new Rgb(92, 190, 230);
    static final Rgb STONE = new Rgb(150, 146, 138);
    static final Rgb NETHER = new Rgb(255, 120, 40);
    static final Rgb SWORDS = new Rgb(210, 222, 235);
    static final Rgb TAMING = new Rgb(255, 179, 90);
    static final Rgb CHRONOS = new Rgb(232, 200, 120);
    static final Rgb INK = new Rgb(40, 34, 70);
    static final Rgb PLAGUE = new Rgb(140, 170, 60);

    private UnarmedCues() {
    }

    public static void register(CueSet cues) {
        strikes(cues);
        grapples(cues);
        claps(cues);
        stillness(cues);
        pairs(cues);
        thefts(cues);
        UnarmedHitCues.register(cues);
    }

    private static void strikes(CueSet cues) {
        cues.cue("sucker_punch", 1, (CueKit k) -> {
            if (k.at(0)) {
                double ray = k.number("r", 0.6D);
                Vec3 hit = k.anchor();
                for (int spoke = 0; spoke < 6; spoke++) {
                    double yaw = spoke * 60.0D;
                    double pitch = (spoke % 2 == 0 ? 25.0D : -20.0D);
                    Vec3 out = CueKit.turn(new Vec3(1.0D, Math.tan(Math.toRadians(pitch)), 0.0D), yaw).normalize();
                    k.line(k.brush("knuckle_spark"), hit, hit.add(out.multiply(ray)), 4, out.multiply(0.12D));
                }
                k.point(k.brush("impact_ring"), hit, Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.strong", 1.0D, 1.8D);
                k.sound("minecraft:block.basalt.break", 0.5D, 0.55D);
            }
        });
        cues.cue("knockout", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("knuckle_spark"), k.anchor(), 0.2D, 14, 0.25D, false);
                k.sound("adapt:unarmed.knockout", 1.0D, 1.0D);
            }
            if (k.at(9)) {
                k.sound("minecraft:entity.player.attack.knockback", 0.6D, 0.5D);
            }
        });
        cues.cue("combo", 7, (CueKit k) -> {
            Rgb tint = k.color("tint", STAR);
            if (k.at(0)) {
                k.scatter(k.brush("knuckle_spark"), k.anchor(), (int) k.number("sparks", 4), k.number("spread", 0.15D) * 0.4D,
                        k.number("spread", 0.15D) * 0.8D);
                k.sound("minecraft:entity.experience_orb.pickup", 0.5D, k.number("pitch", 1.0D));
            }
            if (k.at(0) || k.at(3) || k.at(6)) {
                meter(k, tint, k.number("span", 60.0D), (int) k.number("meter", 4));
            }
            int lock = (int) k.number("lock", 0);
            if (lock > 0 && k.at(0)) {
                k.ring(k.brush("chi").tint(CHI), k.anchor(), 0.9D, lock, -0.09D, 0.0D);
                k.sound("minecraft:block.anvil.place", 0.4D, 1.8D);
            }
        });
        cues.cue("combo_drop", 1, (CueKit k) -> {
            if (k.at(0)) {
                meter(k, new Rgb(138, 138, 138), 180.0D, 6);
                k.sound("minecraft:block.note_block.bass", 0.4D, 1.2D);
            }
        });
        cues.cue("glass_shards", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("impact_ring"), k.anchor(), Vec3.ZERO);
                k.sphere(k.brush("knuckle_spark").tint(GLASS), k.anchor(), 0.15D, 18, 0.32D, false);
                k.sound("minecraft:block.glass.break", 0.8D, 1.2D);
                k.sound("minecraft:entity.player.attack.crit", 0.7D, 1.5D);
            }
        });
        cues.cue("shard_ring", 6, (CueKit k) -> {
            Vec3 floor = k.at(0.0D, 0.05D, 0.0D);
            if (k.at(0)) {
                k.ring(k.brush("knuckle_spark").tint(GLASS), floor, 0.3D, 20, 0.3D, 0.0D);
                k.ring(k.brush("knuckle_spark").tint(GLASS), floor, 0.2D, 12, 0.16D, 0.04D);
                k.sound("minecraft:block.glass.break", 0.9D, 0.9D);
                k.sound("minecraft:entity.item.break", 0.5D, 1.6D);
            }
            if (k.at(5)) {
                k.sound("minecraft:block.amethyst_cluster.break", 0.4D, 1.8D);
            }
        });
        cues.cue("padded_crack", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("impact_ring").tint(LEATHER), k.anchor(), Vec3.ZERO);
                k.sphere(k.brush("knuckle_spark").tint(LEATHER), k.anchor(), 0.12D, 10, 0.14D, false);
                k.sound("minecraft:item.armor.equip_leather", 0.7D, 0.8D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.wool.hit", 0.6D, 0.7D);
            }
        });
        cues.cue("iron_fists", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.land", 0.3D, k.number("pitch", 1.5D));
            }
        });
        cues.cue("stage_spark", 20, (CueKit k) -> {
            Rgb tint = k.color("tint", new Rgb(255, 214, 150));
            if (k.every(4) && k.age() <= 20) {
                int stage = k.age() / 4;
                k.disc(k.brush("knuckle_spark").tint(tint), k.anchor(), k.look().multiply(-1.0D), 0.12D + stage * 0.08D,
                        3 + stage, 0.05D, -0.04D);
                k.sound("minecraft:block.stone.hit", 0.25D, 0.8D + stage * 0.08D);
            }
        });
        cues.cue("chisel_chip", 4, (CueKit k) -> {
            Rgb tint = k.color("color", STONE);
            if (k.at(0)) {
                k.cone(k.brush("rock_chip").tint(tint), k.anchor(), new Vec3(0.0D, 1.0D, 0.0D), 50.0D, 6, 0.12D, 0.25D);
                k.sound("minecraft:block.stone.break", 0.6D, 1.4D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.lava.pop", tint.red() > 200 ? 0.4D : 0.0D, 1.6D);
            }
        });
        cues.cue("breakdown", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("knuckle_spark"), k.anchor(), new Vec3(0.0D, 0.25D, 0.0D));
                k.sound("minecraft:entity.item.break", 0.7D, 0.8D);
            }
            if (k.at(2)) {
                k.ring(k.brush("rock_chip"), k.at(0.0D, 0.3D, 0.0D), 0.1D, 10, 0.22D, 0.18D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.stone.place", 0.5D, 1.2D);
            }
        });
        cues.cue("quarry_dust", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.step", 0.4D, 0.7D);
            }
        });
        cues.cue("sift", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.sand.break", 0.7D, 1.2D);
            }
            if (k.at(3)) {
                k.spiral(k.brush("insight_mote").tint(DISCOVERY), k.at(0.0D, 0.3D, 0.0D), Vec3.UP, 0.35D, 0.8D, 1.5D, 10,
                        0.0D, 0.03D, 0.0D);
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.6D);
            }
        });
        cues.cue("smother", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("smoke_volume"), k.at(0.0D, 0.9D, 0.0D), 0.6D, k.count(8), -0.06D, 0.02D);
                k.sound("minecraft:block.fire.extinguish", 0.8D, 1.1D);
            }
            if (k.at(2)) {
                k.ring(k.brush("ash_fall"), k.at(0.0D, 1.6D, 0.0D), 0.35D, k.count(6), -0.02D, 0.0D);
            }
        });
        cues.cue("haymaker", 1, (CueKit k) -> {
            Vec3 fist = offset(k);
            if (k.at(0)) {
                Vec3 mid = k.anchor().add(fist.multiply(0.5D)).add(0.0D, 0.5D, 0.0D);
                k.line(k.brush("blood_mote").tint(BLOOD), fist.add(k.anchor()), mid, 6, Vec3.ZERO);
                k.line(k.brush("blood_mote").tint(BLOOD), mid, k.anchor(), 6, Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.strong", 0.8D, 0.7D);
            }
        });
        cues.cue("echo", 5, (CueKit k) -> {
            Vec3 from = k.anchor().add(offset(k));
            Vec3 toward = k.anchor().subtract(from);
            if (k.at(0)) {
                k.line(k.brush("afterimage").tint(new Rgb(185, 196, 255)), from, k.anchor(), 7, toward.multiply(0.06D));
            }
            if (k.at(2)) {
                k.cone(k.brush("knuckle_spark"), k.anchor(), toward, 30.0D, 7, 0.1D, 0.25D);
                k.sound("minecraft:entity.player.attack.knockback", 0.7D, 0.6D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.bell.resonate", 0.3D, 1.8D);
            }
        });
        cues.cue("flint", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("ember").tint(NETHER), k.anchor(), 0.2D, 12, 0.12D, false);
                k.sound("minecraft:item.firecharge.use", 0.7D, 1.3D);
            }
        });
        cues.cue("nerve", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("ink").tint(INK), k.anchor(), Vec3.ZERO);
                k.point(k.brush("knuckle_spark"), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.weak", 0.8D, 0.5D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.wool.hit", 0.6D, 0.6D);
            }
        });
        cues.cue("low_tackle", 1, (CueKit k) -> {
            Vec3 feet = k.at(0.0D, -0.25D, 0.0D);
            if (k.at(0)) {
                k.ring(k.brush("dustwave"), feet, 0.3D, 10, 0.18D, 0.0D);
                k.scatter(k.brush("rock_chip"), feet, 5, 0.2D, 0.12D);
                k.sound("minecraft:entity.player.attack.knockback", 0.8D, 0.7D);
                k.sound("minecraft:block.gravel.hit", 0.7D, 0.8D);
            }
        });
        cues.cue("rebound", 1, (CueKit k) -> {
            Vec3 back = direction(k);
            if (k.at(0)) {
                k.ring(k.brush("dustwave"), k.at(0.0D, 0.05D, 0.0D), 0.3D, 10, 0.16D, 0.0D);
                k.cone(k.brush("gust"), k.at(0.0D, 0.4D, 0.0D), back.multiply(-1.0D), 35.0D, 8, 0.12D, 0.25D);
                k.sound("minecraft:block.piston.contract", 0.6D, 1.4D);
            }
        });
    }

    private static void grapples(CueSet cues) {
        cues.cue("grab", 3, (CueKit k) -> {
            Vec3 body = k.at(0.0D, 1.0D, 0.0D);
            if (k.at(0)) {
                k.ring(k.brush("knuckle_spark"), body, 0.6D, 10, -0.12D, 0.0D);
                k.sound("minecraft:item.armor.equip_leather", 1.0D, 0.7D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.note_block.basedrum", 0.4D, 0.8D);
            }
        });
        cues.cue("strain", 6, (CueKit k) -> {
            if (k.at(0) || k.at(5)) {
                k.cone(k.brush("rock_chip"), k.at(0.0D, 0.05D, 0.0D), Vec3.UP, 70.0D, 5, 0.08D, 0.16D);
                k.sound("minecraft:block.gravel.step", 0.6D, 0.7D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.weak", 0.8D, 0.5D);
            }
        });
        cues.cue("hurl", 16, (CueKit k) -> {
            Vec3 path = offset(k);
            Vec3 heading = path.lengthSquared() > 1.0E-4D ? path.normalize() : k.heading();
            if (k.at(0)) {
                k.disc(k.brush("gust"), k.at(0.0D, 0.6D, 0.0D), heading, 0.3D, 10, 0.2D, 0.0D);
                k.sound("minecraft:entity.player.attack.knockback", 0.9D, 1.2D);
            }
            if (k.during(0, 14)) {
                k.point(k.brush("speedline"), k.at(0.0D, 0.6D, 0.0D), heading.multiply(-0.1D));
            }
        });
        cues.cue("golem_toss", 5, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("scuff"), k.at(0.0D, 0.02D, 0.0D), 0.25D, 8, 0.1D, 0.0D);
                k.cone(k.brush("dustwave"), k.anchor(), Vec3.UP, 60.0D, 4, 0.05D, 0.1D);
                k.sound("minecraft:entity.item.pickup", 0.6D, 0.6D);
            }
            if (k.at(4)) {
                k.sound("minecraft:entity.iron_golem.step", 0.4D, 1.8D);
            }
        });
        cues.cue("drowning", 80, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("bubble_stream"), k.at(0.0D, 1.0D, 0.0D), Vec3.UP, 30.0D, 8, 0.05D, 0.12D);
                k.sound("minecraft:entity.player.hurt_drown", 0.6D, 0.8D);
            }
            int bubbles = Math.max(1, (int) k.number("bubbles", 3));
            double strength = k.envelope(4, 10);
            if (k.every(3)) {
                int left = Math.max(0, bubbles - k.age() / 20);
                for (int bubble = 0; bubble < left; bubble++) {
                    double side = (bubble - (left - 1) / 2.0D) * 0.22D;
                    if (k.random().nextDouble() < strength) {
                        k.point(k.brush("tide_glint").tint(SEA), k.at(side, 2.2D, 0.0D), Vec3.ZERO);
                    }
                }
            }
        });
        cues.cue("hung", 60, (CueKit k) -> {
            Vec3 middle = k.at(0.0D, 1.0D, 0.0D);
            if (k.at(0)) {
                k.sound("minecraft:block.bell.resonate", 0.6D, 1.6D);
            }
            double strength = k.envelope(4, 10);
            if (k.every(2)) {
                int marks = Math.max(1, (int) Math.round(12 * (1.0D - k.progress())));
                for (int mark = 0; mark < marks; mark++) {
                    Vec3 spoke = CueKit.turn(new Vec3(0.8D, 0.0D, 0.0D), mark * 30.0D);
                    if (k.random().nextDouble() < strength) {
                        k.point(k.dust(CHRONOS, 0.9F), middle.add(spoke), Vec3.ZERO);
                    }
                }
            }
        });
        cues.cue("planted", 1, (CueKit k) -> {
            Vec3 ground = k.at(0.0D, 0.05D, 0.0D);
            Id block = k.id("block", null);
            if (k.at(0)) {
                k.ring(k.block(block), ground, 0.2D, 14, 0.2D, 0.12D);
                k.cone(k.brush("rock_chip"), ground, Vec3.UP, 50.0D, 6, 0.1D, 0.22D);
                k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.7D);
            }
        });
        cues.cue("tag_team_catch", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("knuckle_spark"), k.at(0.0D, -1.0D, 0.0D), Vec3.UP, 15.0D, 8, 0.2D, 0.35D);
                k.sound("minecraft:entity.iron_golem.attack", 0.8D, 1.2D);
            }
        });
        cues.cue("tag_team", 1, (CueKit k) -> {
            Vec3 ground = k.at(0.0D, -0.95D, 0.0D);
            if (k.at(0)) {
                k.point(k.brush("impact_ring"), ground, Vec3.ZERO);
                k.cone(k.brush("rock_chip"), ground, Vec3.UP, 70.0D, 10, 0.15D, 0.3D);
                k.sound("minecraft:entity.iron_golem.damage", 0.8D, 0.7D);
                k.sound("minecraft:block.stone.break", 0.8D, 0.6D);
            }
        });
        cues.cue("living_arrow", 40, (CueKit k) -> {
            Vec3 body = k.at(0.0D, 0.6D, 0.0D);
            if (k.at(0)) {
                k.disc(k.brush("gust"), body, k.motion(), 0.35D, 8, 0.15D, 0.0D);
                k.sound("minecraft:item.trident.throw", 0.8D, 0.8D);
            }
            Vec3 motion = k.motion();
            if (motion.lengthSquared() > 0.01D) {
                k.line(k.brush("living_arrow_trail"), body.subtract(motion.multiply(0.8D)), body, 3, Vec3.ZERO);
            }
        });
        cues.cue("living_pierce", 1, (CueKit k) -> {
            Vec3 body = k.at(0.0D, 1.0D, 0.0D);
            if (k.at(0)) {
                k.point(k.brush("impact_ring"), body, Vec3.ZERO);
                k.disc(k.brush("living_arrow_trail"), body, k.look(), 0.2D, 10, 0.18D, 0.0D);
                k.sound("adapt:unarmed.pierce", 0.9D, 1.0D);
            }
        });
    }

    private static void claps(CueSet cues) {
        cues.cue("clap", 6, (CueKit k) -> {
            Vec3 look = CueKit.flat(k.vector("look", k.look()));
            Vec3 forward = look.lengthSquared() > 1.0E-6D ? look.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            double range = k.number("range", 4.0D);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.9D, 0.7D);
                k.sound("minecraft:entity.generic.explode", 0.25D, 1.8D);
            }
            if (k.during(1, 6)) {
                double reach = range * k.age() / 6.0D;
                k.arc(k.brush("dustwave"), k.at(0.0D, 0.1D, 0.0D), forward, reach, k.flag("ring") ? 360.0D : 90.0D,
                        6 + k.age() * 2, 0.04D, 0.03D);
            }
        });
        cues.cue("battering", 40, (CueKit k) -> {
            Vec3 heading = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("dustwave"), k.at(0.0D, 0.1D, 0.0D), heading.multiply(-1.0D), 40.0D, 8, 0.08D, 0.18D);
                k.sound("minecraft:entity.ravager.step", 0.7D, 1.3D);
            }
        });
        cues.cue("gust", 1, (CueKit k) -> {
            Vec3 push = direction(k);
            if (k.at(0)) {
                k.arc(k.brush("gust"), k.at(0.0D, 0.4D, 0.0D), push, 0.9D, 90.0D, 8, 0.05D, 0.0D);
                k.sound("minecraft:entity.phantom.flap", 0.8D, 0.6D);
            }
        });
        cues.cue("tidal", 7, (CueKit k) -> {
            Vec3 forward = direction(k);
            if (k.at(0)) {
                k.sound("minecraft:item.bucket.empty", 0.8D, 0.6D);
            }
            if (k.during(0, 4)) {
                double reach = 0.8D * (k.age() + 1);
                k.arc(k.brush("bubble_stream").tint(SEA), k.anchor(), forward, reach, 120.0D, 8 + k.age() * 3, 0.0D, 0.06D);
                k.arc(k.brush("tide_glint").tint(SEA), k.at(0.0D, -0.6D, 0.0D), forward, reach, 120.0D, 6 + k.age() * 2, 0.0D, 0.0D);
            }
            if (k.at(6)) {
                k.sound("minecraft:entity.fish.swim", 0.6D, 0.8D);
            }
        });
        cues.cue("smoke_clap", 1, (CueKit k) -> {
            double radius = k.number("radius", 1.5D);
            if (k.at(0)) {
                k.ring(k.brush("smoke_volume"), k.at(0.0D, 0.3D, 0.0D), radius * 0.6D, 10, 0.05D, 0.01D);
                k.scatter(k.brush("smoke_volume"), k.at(0.0D, 0.7D, 0.0D), (int) k.number("puffs", 8), k.number("spread", 0.6D), 0.01D);
            }
        });
        cues.cue("plague_tendril", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.honey_block.slide", 0.6D, 0.6D);
            }
            if (k.during(0, 8) && k.every(2)) {
                k.spiral(k.brush("plague").tint(PLAGUE), k.at(0.0D, -0.9D, 0.0D), Vec3.UP, 0.45D - k.age() * 0.03D, 1.4D,
                        1.0D, 6, k.age() * 45.0D, 0.0D, -0.02D);
            }
        });
        cues.cue("shield_crack", 6, (CueKit k) -> {
            Vec3 shield = k.at(0.0D, 1.1D, 0.0D).add(CueKit.flat(k.look()).multiply(0.4D));
            if (k.at(0)) {
                k.disc(k.brush("steel_spark"), shield, k.look(), 0.05D, 10, 0.2D, 0.0D);
                k.sound("minecraft:item.shield.break", 0.9D, 0.8D);
            }
            if (k.at(5)) {
                k.sound("minecraft:block.wood.fall", 0.6D, 0.7D);
            }
        });
    }

    private static void stillness(CueSet cues) {
        cues.cue("meditation", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.4D + k.number("fill", 0.0D) * 0.3D);
            }
        });
        cues.cue("meditation_break", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.break", 0.4D, 0.8D);
            }
        });
        cues.cue("second_wind", 16, (CueKit k) -> inhale(k, CHI, true));
        cues.cue("chi_inhale", 10, (CueKit k) -> inhale(k, k.color("color", CHI), false));
        cues.cue("guarded_still", 1, (CueKit k) -> {
        });
        cues.cue("quiet_hours", 5, (CueKit k) -> {
            if (k.at(4)) {
                k.sound("minecraft:block.note_block.hat", 0.2D, 1.4D);
            }
        });
        cues.cue("still_water", 7, (CueKit k) -> {
            if (k.at(6)) {
                k.sound("minecraft:block.pointed_dripstone.drip_water", 0.5D, 1.2D);
            }
        });
        cues.cue("mindful", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.3D);
            }
        });
        cues.cue("quiet_room", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("chi").tint(CHI), k.at(0.0D, -0.9D, 0.0D), 1.6D, 16, -0.12D, 0.0D);
                k.sound("minecraft:block.wool.place", 0.6D, 0.6D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 0.9D);
            }
        });
        cues.cue("chi_thread", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("chi").tint(CHI), k.anchor(), 0.2D, 8, 0.06D, 0.0D);
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.5D);
            }
        });
        cues.cue("pack_second_wind", 10, (CueKit k) -> {
            Vec3 player = k.anchor().add(offset(k));
            if (k.at(0)) {
                k.line(k.brush("chi").tint(TAMING), player, k.anchor(), 8, k.anchor().subtract(player).multiply(0.05D));
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.3D);
            }
            if (k.at(4)) {
                k.ring(k.brush("chi").tint(TAMING), k.anchor(), 0.5D, 8, -0.06D, 0.04D);
                k.sound("minecraft:entity.wolf.whine", 0.4D, 1.4D);
            }
        });
    }

    private static void pairs(CueSet cues) {
        cues.cue("banked", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.crossbow.loading_middle", 0.5D, 1.4D);
            }
            if (k.at(7)) {
                k.sound("minecraft:entity.arrow.shoot", 0.4D, 1.7D);
            }
        });
        cues.cue("box", 12, (CueKit k) -> {
            for (int wall = 0; wall < 4; wall++) {
                if (k.at(wall * 2)) {
                    Vec3 cell = CueKit.turn(new Vec3(0.9D, 0.0D, 0.0D), wall * 90.0D);
                    k.cone(k.brush("rock_chip"), k.anchor().add(cell).add(0.0D, 0.1D, 0.0D), Vec3.UP, 45.0D, 4, 0.08D, 0.15D);
                    k.sound("minecraft:block.stone.place", 0.8D, 0.7D + wall * 0.1D);
                }
            }
            if (k.at(8)) {
                k.sound("minecraft:block.stone.place", 0.9D, 0.6D);
            }
        });
        cues.cue("brace", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("steel_spark"), k.at(0.0D, 0.05D, 0.0D), 1.0D, 12, -0.14D, 0.0D);
                k.sound("minecraft:block.anvil.place", 0.35D, 1.7D);
            }
            if (k.at(6)) {
                k.sound("minecraft:item.armor.equip_iron", 0.6D, 0.8D);
            }
        });
        cues.cue("catch", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("adapt:unarmed.catch_snap", 0.9D, 1.2D);
            }
        });
        cues.cue("catch_blade", 7, (CueKit k) -> {
            if (k.at(4)) {
                k.sound("minecraft:item.armor.equip_iron", 0.9D, 1.3D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.8D);
            }
        });
        cues.cue("pound_mark", 40, (CueKit k) -> {
            int stacks = Math.max(1, (int) k.number("stacks", 1));
            if (k.at(0)) {
                k.ring(k.brush("impact_ring"), k.at(0.0D, 0.05D, 0.0D), 0.4D, 10, 0.1D, 0.0D);
                k.sound("minecraft:block.note_block.basedrum", 0.6D, 0.7D);
            }
            if (k.every(4)) {
                double strength = k.envelope(4, 10);
                for (int pip = 0; pip < stacks; pip++) {
                    Vec3 spoke = CueKit.turn(new Vec3(0.35D, 0.0D, 0.0D), k.age() * 9.0D + pip * 360.0D / stacks);
                    if (k.count(1, strength) > 0) {
                        k.point(k.brush("knuckle_spark").tint(HUNTER), k.at(0.0D, 2.1D, 0.0D).add(spoke), Vec3.ZERO);
                    }
                }
            }
        });
        cues.cue("punt_gate", 14, (CueKit k) -> {
            Vec3 heading = k.heading();
            double open = k.age() < 4 ? (k.age() + 1) / 4.0D : Math.max(0.15D, (13 - k.age()) / 9.0D);
            if (k.every(2)) {
                k.disc(k.brush("tear_edge"), k.anchor(), heading, 0.9D * open, 12, -0.02D, 0.0D);
            }
            if (k.at(2)) {
                k.disc(k.brush("pocket_rift"), k.anchor(), heading, 0.4D, 10, 0.0D, 0.15D);
                k.sound("minecraft:entity.enderman.teleport", 0.8D, 1.2D);
            }
            if (k.at(12)) {
                k.sound("minecraft:block.portal.trigger", 0.2D, 2.0D);
            }
        });
        cues.cue("pocket_rift", 12, (CueKit k) -> {
            Vec3 tear = k.at(0.0D, 0.3D, 0.0D);
            double open = k.age() < 3 ? (k.age() + 1) / 3.0D : Math.max(0.1D, (11 - k.age()) / 8.0D);
            if (k.every(2)) {
                k.ring(k.brush("pocket_rift"), tear, 0.5D * open, 10, -0.04D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.8D);
            }
            if (k.at(10)) {
                k.sound("minecraft:block.ender_chest.close", 0.4D, 1.6D);
            }
        });
        cues.cue("sonar", 12, (CueKit k) -> {
            Vec3 face = k.look().multiply(-1.0D);
            if (k.at(0)) {
                k.point(k.brush("knuckle_spark"), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:block.note_block.basedrum", 0.8D, 0.6D);
            }
            if (k.every(2) && k.age() <= 8) {
                k.disc(k.brush("insight_mote").tint(DISCOVERY), k.anchor(), face, 0.4D + k.age() * 0.3D, 8 + k.age() * 2, 0.0D, 0.0D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.note_block.basedrum", 0.4D, 0.5D);
            }
        });
        cues.cue("pack_call", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("adapt:unarmed.pack_call", 0.8D, 1.0D);
            }
        });
        cues.cue("pack_tether", 1, (CueKit k) -> {
            Vec3 body = k.at(0.0D, 1.0D, 0.0D);
            if (k.at(0)) {
                k.cone(k.brush("instinct").tint(TAMING), body, Vec3.UP, 80.0D, 6, 0.06D, 0.12D);
                k.sound("adapt:unarmed.pack_pounce", 0.8D, 1.0D);
            }
        });
        cues.cue("blink", 4, (CueKit k) -> {
            Vec3 arrive = k.anchor().add(offset(k));
            Rgb rift = new Rgb(170, 90, 230);
            if (k.at(0)) {
                k.sphere(k.brush("pocket_rift").tint(rift), k.anchor(), 0.3D, 12, -0.08D, false);
                k.sound("minecraft:entity.enderman.teleport", 0.7D, 1.6D);
            }
            if (k.at(3)) {
                k.disc(k.brush("pocket_rift").tint(rift), arrive, arrive.subtract(k.anchor()), 0.2D, 10, 0.15D, 0.0D);
            }
        });
        cues.cue("finisher", 1, (CueKit k) -> {
            int stacks = Math.max(1, (int) k.number("stacks", 3));
            if (k.at(0)) {
                k.sphere(k.brush("knuckle_spark").tint(new Rgb(255, 255, 255)), k.anchor(), 0.15D, 10 + stacks * 2, 0.3D, false);
                k.point(k.brush("impact_ring"), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.strong", 1.0D, 0.6D);
                k.sound("minecraft:block.anvil.land", 0.3D, 1.6D);
            }
        });
        cues.cue("iron_guard", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.5D, 1.6D);
            }
        });
        cues.cue("iron_parry", 2, (CueKit k) -> {
            Vec3 fists = k.at(0.0D, 1.2D, 0.0D);
            Vec3 attacker = fists.add(offset(k));
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 1.0D, 1.4D);
            }
            if (k.at(1)) {
                k.line(k.brush("shock_arc"), fists, attacker, 8, Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.knockback", 0.6D, 1.6D);
            }
        });
    }

    private static void thefts(CueSet cues) {
        cues.cue("pickpocket", 4, (CueKit k) -> {
            Vec3 hip = k.at(0.0D, 0.9D, 0.0D);
            if (k.at(0)) {
                k.arc(k.brush("shade"), hip, k.look(), 0.45D, 180.0D, 8, -0.05D, 0.0D);
                k.sound("minecraft:entity.item.pickup", 0.5D, 1.6D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.wool.step", 0.4D, 1.4D);
            }
        });
        cues.cue("stolen_hatchet", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.arc(k.brush("steel_spark"), k.anchor(), k.look().multiply(-1.0D), 0.6D, 140.0D, 8, 0.08D, -0.05D);
                k.sound("minecraft:item.trident.hit", 0.8D, 0.7D);
            }
        });
        cues.cue("stolen_tonic", 8, (CueKit k) -> {
            Rgb tint = k.color("tint", new Rgb(240, 106, 168));
            Vec3 victim = k.anchor().add(offset(k));
            if (k.during(0, 5)) {
                double t = k.age() / 5.0D;
                Vec3 at = victim.add(k.anchor().subtract(victim).multiply(t));
                k.spiral(k.dust(tint, 1.0F), at, k.anchor().subtract(victim), 0.25D, 0.3D, 1.0D, 6, k.age() * 60.0D, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.6D, 1.4D);
            }
            if (k.at(7)) {
                k.sound("minecraft:entity.generic.drink", 0.4D, 1.6D);
            }
        });
        cues.cue("stripping", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("glyph").tint(ENCHANT), k.at(0.0D, 0.2D, 0.0D), Vec3.UP, 30.0D, 5, 0.06D, 0.12D);
                k.sound("minecraft:block.enchantment_table.use", 0.7D, 1.2D);
            }
            if (k.at(9)) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 1.0D);
            }
        });
        cues.cue("unwritten", 3, (CueKit k) -> {
            Vec3 fist = k.anchor().add(offset(k));
            if (k.at(0)) {
                k.cone(k.brush("glyph").tint(ENCHANT), k.anchor(), Vec3.UP, 40.0D, 4, 0.04D, 0.08D);
                k.sound("minecraft:block.enchantment_table.use", 0.7D, 0.6D);
            }
            if (k.at(2)) {
                k.line(k.brush("glyph").tint(ENCHANT), k.anchor(), fist, 6, fist.subtract(k.anchor()).multiply(0.06D));
            }
        });
        cues.cue("grip_glyph", 1, (CueKit k) -> {
        });
        cues.cue("lore_glyphs", 1, (CueKit k) -> {
            int count = Math.max(2, (int) k.number("count", 4.0D));
            if (k.at(0)) {
                k.cone(k.brush("glyph").tint(ENCHANT), k.at(0.0D, 0.8D, 0.0D), Vec3.UP, 35.0D, count, 0.08D, 0.16D);
                k.sound("minecraft:block.enchantment_table.use", 0.6D, 1.4D);
            }
        });
        cues.cue("grave_spray", 7, (CueKit k) -> {
            Vec3 ground = k.at(0.0D, 0.05D, 0.0D);
            if (k.at(0)) {
                k.cone(k.brush("dirt_clod").tint(DIRT), ground, Vec3.UP, 35.0D, 12, 0.2D, 0.35D);
                k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.8D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.gravel.fall", 0.6D, 0.9D);
            }
        });
        cues.cue("breath_taken", 10, (CueKit k) -> {
            Vec3 mouth = k.anchor();
            if (k.at(0)) {
                k.ring(k.brush("bubble_stream").tint(SEA), mouth.add(0.0D, -1.2D, 0.0D), 0.8D, 10, -0.06D, 0.1D);
                k.sound("minecraft:entity.dolphin.ambient_water", 0.6D, 1.2D);
            }
            if (k.at(9)) {
                k.sound("minecraft:entity.player.breath", 0.5D, 1.3D);
            }
        });
        cues.cue("field_snack", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.eat", 0.6D, 1.1D);
            }
            if (k.at(5)) {
                k.sound("minecraft:entity.generic.eat", 0.5D, 1.3D);
            }
        });
        cues.cue("hand_to_hilt", 10, (CueKit k) -> {
            int stacks = Math.max(1, (int) k.number("stacks", 3.0D));
            Vec3 fist = k.anchor().add(CueKit.flat(k.look()).multiply(0.4D));
            Vec3 tip = fist.add(0.0D, 0.9D, 0.0D).add(CueKit.flat(k.look()).multiply(0.4D));
            if (k.at(0)) {
                k.line(k.brush("steel_spark").tint(SWORDS), fist, tip, 3 + stacks, tip.subtract(fist).multiply(0.05D));
                k.sound("minecraft:item.armor.equip_iron", 0.6D, 1.6D);
            }
            if (k.at(4)) {
                for (int pip = 0; pip < Math.min(5, stacks); pip++) {
                    k.point(k.brush("ore_glint").tint(SWORDS), fist.add(tip.subtract(fist).multiply((pip + 1) / 6.0D)), Vec3.ZERO);
                }
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.8D);
            }
        });
    }

    /** The combo meter: an arc under the counter filling {@code span} degrees, in {@code tint}. */
    private static void meter(CueKit k, Rgb tint, double span, int points) {
        Vec3 under = k.at(0.0D, -0.35D, 0.0D);
        Vec3 start = CueKit.turn(CueKit.flat(k.look()).lengthSquared() > 1.0E-6D ? CueKit.flat(k.look()).normalize()
                : new Vec3(0.0D, 0.0D, 1.0D), 90.0D);
        k.arc(k.brush("xp_glint").tint(tint), under, CueKit.turn(start, span / 2.0D), 0.55D, span, points, 0.0D, 0.0D);
    }

    /** One breath: motes drawn from a ring into the chest, held, then let out. */
    private static void inhale(CueKit k, Rgb tint, boolean exhale) {
        Vec3 chest = k.anchor().add(0.0D, exhale ? 1.3D : 0.0D, 0.0D);
        if (k.at(0)) {
            k.ring(k.brush("chi").tint(tint), chest, 1.1D, 12, -0.1D, 0.0D);
            k.sound("minecraft:entity.player.breath", 0.4D, 1.1D);
        }
        if (k.at(4)) {
            k.ring(k.brush("chi").tint(tint), chest, 0.6D, 8, -0.08D, 0.0D);
        }
        if (k.at(8)) {
            k.scatter(k.brush("chi").tint(tint), chest, 3, 0.05D, 0.0D);
        }
        if (exhale && k.at(10)) {
            k.sphere(k.brush("chi").tint(tint), chest, 0.2D, 12, 0.14D, false);
            k.sound("minecraft:entity.player.levelup", 0.4D, 1.7D);
        }
    }

    /** Where vector argument {@code to}, entity argument {@code to}, or {@code dx}/{@code dy}/{@code dz} point, as an offset. */
    static Vec3 offset(CueKit k) {
        Vec3 entity = k.entity("to");
        if (entity != null) {
            return entity.subtract(k.anchor());
        }
        Vec3 to = k.vector("to", null);
        if (to != null) {
            return to.subtract(k.anchor());
        }
        return new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
    }

    /** A level unit heading from vector {@code dir}, else {@code dx}/{@code dz}, else the cue's heading. */
    static Vec3 direction(CueKit k) {
        Vec3 dir = CueKit.flat(k.vector("dir", Vec3.ZERO));
        if (dir.lengthSquared() > 1.0E-6D) {
            return dir.normalize();
        }
        Vec3 flat = new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D));
        return flat.lengthSquared() > 1.0E-6D ? flat.normalize() : k.heading();
    }
}
