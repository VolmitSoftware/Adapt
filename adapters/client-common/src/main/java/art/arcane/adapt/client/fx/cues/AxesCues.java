package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Axes's coded cues. */
public final class AxesCues {
    private static final Rgb BLOOD = new Rgb(150, 15, 25);
    private static final Rgb BARK = new Rgb(105, 75, 45);
    private static final Rgb DRIFTWOOD = new Rgb(160, 155, 145);
    private static final Rgb SOUL = new Rgb(60, 200, 210);
    private static final Rgb VOID = new Rgb(90, 30, 150);
    private static final Rgb HUNTER = new Rgb(190, 120, 40);
    private static final Rgb DIRT = new Rgb(110, 80, 50);
    private static final Rgb STONE = new Rgb(130, 130, 130);

    private AxesCues() {
    }

    public static void register(CueSet cues) {
        felling(cues);
        swings(cues);
        throwing(cues);
        bark(cues);
        ground(cues);
        bodies(cues);
        AxesHitCues.register(cues);
    }

    /** Trees coming apart. */
    private static void felling(CueSet cues) {
        cues.cue("iris_pop", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.wood.break", 0.7D, 0.8D);
            }
        });
        cues.cue("chop", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.axe.strip", 0.7D, 0.9D);
            }
        });
        cues.cue("fell", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("adapt:axes.trunk_crack", 0.8D, 0.8D);
            }
            if (k.at(9)) {
                k.sound("adapt:axes.trunk_land", 0.6D, 1.0D);
                k.ring(k.brush("adapt:bark", "minecraft:crit"), k.anchor(), 0.8D, 12, 0.12D, 0.04D);
            }
        });
        cues.cue("leaf_fall", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.azalea_leaves.break", 0.6D, 1.0D);
            }
        });
        cues.cue("timberfall", 34, (CueKit k) -> {
            Vec3 away = CueKit.flat(k.vector("away", k.look()));
            Vec3 dir = away.lengthSquared() > 1.0E-6D ? away.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            int blocks = Math.max(1, k.integer("blocks", 8));
            double length = Math.min(12.0D, 3.0D + blocks * 0.25D);
            if (k.at(0)) {
                k.sound("adapt:axes.trunk_crack", 1.0D, 0.7D);
            }
            if (k.age() < 20 && k.every(2)) {
                double tip = Math.toRadians(90.0D * Math.min(1.0D, k.age() / 20.0D));
                Vec3 crown = k.anchor().add(dir.multiply(Math.sin(tip) * length)).add(0.0D, Math.cos(tip) * length, 0.0D);
                k.scatter(k.brush("adapt:leaf_fall", "minecraft:cherry_leaves"), crown, 3, 0.8D, 0.02D);
            }
            if (k.at(20)) {
                Vec3 landing = k.anchor().add(dir.multiply(length * 0.7D));
                k.line(k.dust(BARK, 1.2F), k.anchor(), k.anchor().add(dir.multiply(length)), 16, new Vec3(0.0D, 0.06D, 0.0D));
                k.ring(k.brush("adapt:impact_ring", "minecraft:poof"), landing, 1.5D, 16, 0.2D, 0.02D);
                k.cone(k.brush("adapt:woodchip", "minecraft:crit"), landing, Vec3.UP, 60.0D, 12, 0.15D, 0.35D);
                k.sound("adapt:axes.trunk_land", 1.0D, 0.8D);
            }
        });
        cues.cue("timber_frame", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.axe.strip", 0.6D, 1.1D);
            }
            if (k.at(11)) {
                if (k.flag("planks")) {
                    k.disc(k.brush("adapt:sawdust", "minecraft:white_ash"), k.anchor(), Vec3.UP, 0.4D, 12, 0.08D, 0.03D);
                    k.sound("minecraft:block.wood.break", 0.5D, 1.4D);
                } else {
                    k.line(k.dust(new Rgb(200, 170, 120), 1.0F), k.at(0.0D, -0.4D, 0.0D), k.at(0.0D, 0.4D, 0.0D), 6, Vec3.ZERO);
                    k.sound("minecraft:block.wood.place", 0.5D, 1.0D);
                }
            }
        });
        cues.cue("forest_keeper", 9, (CueKit k) -> {
            Vec3 from = k.vector("from", k.at(0.0D, 1.0D, 0.0D));
            if (k.age() < 8) {
                double t = k.age() / 7.0D;
                Vec3 at = from.add(k.anchor().subtract(from).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 0.8D, 0.0D);
                k.point(k.brush("adapt:sprout", "minecraft:happy_villager"), at, Vec3.ZERO);
            }
            if (k.at(8)) {
                k.ring(k.brush("adapt:sprout", "minecraft:happy_villager"), k.anchor(), 0.3D, 10, 0.08D, 0.05D);
                k.cone(k.brush("adapt:pollen", "minecraft:happy_villager"), k.anchor(), Vec3.UP, 30.0D, 8, 0.05D, 0.12D);
                k.sound("minecraft:item.bone_meal.use", 0.7D, 1.1D);
            }
        });
        cues.cue("clearing_ring", 16, (CueKit k) -> {
            double radius = k.number("radius", 8.0D);
            if (k.age() <= 12 && k.every(2)) {
                double ring = radius * (k.age() + 1) / 13.0D;
                k.ring(k.brush("adapt:insight_mote", "minecraft:glow"), k.at(0.0D, 0.2D, 0.0D), ring, (int) Math.min(48, 10 + ring * 3), 0.0D, 0.02D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 1.4D);
            }
        });
        cues.cue("stump_lift", 11, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.7D);
            }
            if (k.at(6)) {
                k.sphere(k.brush("adapt:rock_chip", "minecraft:crit"), k.at(0.0D, 0.3D, 0.0D), 0.4D, 14, 0.2D, false);
                k.sound("minecraft:block.gravel.break", 0.8D, 0.9D);
            }
            if (k.at(10)) {
                k.sound("minecraft:entity.experience_orb.pickup", 0.5D, 1.3D);
            }
        });
        cues.cue("pollard_sweep", 4, (CueKit k) -> {
            Vec3 facing = k.vector("direction", k.look());
            if (k.age() < 4) {
                k.arc(k.brush("adapt:leaf_fall", "minecraft:cherry_leaves"), k.at(0.0D, 0.6D, 0.0D), CueKit.turn(facing, -50.0D + k.age() * 33.0D),
                        1.6D, 40.0D, 6, 0.08D, 0.02D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.4D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.composter.fill", 0.5D, 1.2D);
            }
        });
    }

    /** Swings and their arcs. */
    private static void swings(CueSet cues) {
        cues.cue("cleave", 6, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            double yaw = k.number("yaw", 0.0D);
            Vec3 facing = new Vec3(-Math.sin(Math.toRadians(yaw)), 0.0D, Math.cos(Math.toRadians(yaw)));
            if (k.age() < 4) {
                double sweep = -60.0D + k.age() * 40.0D;
                k.arc(k.brush("adapt:speedline", "minecraft:sweep_attack"), k.at(0.0D, 1.0D, 0.0D), CueKit.turn(facing, sweep), radius * 0.85D, 45.0D,
                        8, 0.06D, 0.0D);
                k.arc(k.brush("adapt:woodchip", "minecraft:crit"), k.at(0.0D, 1.0D, 0.0D), CueKit.turn(facing, sweep), radius, 30.0D, 3, 0.1D, 0.03D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.7D, 0.8D);
            }
        });
        cues.cue("blood_arc", 4, (CueKit k) -> {
            Vec3 facing = k.vector("direction", k.look());
            if (k.age() < 4) {
                k.arc(k.dust(BLOOD, 1.3F), k.at(0.0D, 1.0D, 0.0D), CueKit.turn(facing, -60.0D + k.age() * 40.0D), 2.4D, 45.0D, 10, 0.04D, 0.0D);
            }
        });
        cues.cue("red_arc", 4, (CueKit k) -> {
            Vec3 facing = k.vector("direction", k.look());
            if (k.age() < 4) {
                k.arc(k.dust(new Rgb(210, 30, 30), 1.1F), k.at(0.0D, 1.0D, 0.0D), CueKit.turn(facing, -60.0D + k.age() * 40.0D), 2.6D, 45.0D, 10, 0.05D, 0.0D);
            }
        });
        cues.cue("jet_cleave", 8, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            if (k.age() < 5) {
                double ring = radius * (k.age() + 1) / 5.0D;
                k.ring(k.brush("minecraft:splash"), k.at(0.0D, 0.9D, 0.0D), ring, (int) Math.min(40, 12 + ring * 4), 0.1D, 0.12D);
            }
            if (k.at(2)) {
                k.ring(k.brush("adapt:tide_glint", "minecraft:bubble"), k.at(0.0D, 1.0D, 0.0D), radius, 20, 0.02D, 0.0D);
                k.sound("minecraft:entity.player.splash", 0.6D, 1.2D);
            }
        });
        cues.cue("riposte_glint", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.trident.return", 0.4D, 1.8D);
            }
        });
        cues.cue("edge_sharp", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), k.look(), 30.0D, 8, 0.2D, 0.4D);
                k.sound("minecraft:item.trident.hit", 0.5D, 1.6D);
            }
        });
        cues.cue("edge_fire", 8, (CueKit k) -> {
            if (k.age() < 6) {
                k.ring(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), 0.2D + k.age() * 0.12D, 8, 0.02D, 0.05D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.firecharge.use", 0.4D, 1.4D);
            }
        });
        cues.cue("edge_knockback", 5, (CueKit k) -> {
            if (k.age() < 4) {
                k.disc(k.brush("adapt:gust", "minecraft:poof"), k.anchor().add(k.look().multiply(0.3D * k.age())), k.look(), 0.3D + 0.15D * k.age(), 10, 0.04D, 0.1D);
            }
        });
        cues.cue("edge_holy", 9, (CueKit k) -> {
            if (k.at(8)) {
                k.ring(k.dust(new Rgb(255, 240, 180), 1.0F), k.anchor(), 0.6D, 12, 0.05D, 0.03D);
                k.sound("minecraft:block.beacon.power_select", 0.4D, 1.8D);
            }
        });
        cues.cue("edge_loot", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:xp_glint", "minecraft:wax_on"), k.anchor(), Vec3.UP, 45.0D, 6, 0.1D, 0.2D);
                k.sound("minecraft:entity.experience_orb.pickup", 0.4D, 1.6D);
            }
        });
        cues.cue("broken_brew", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.dust(new Rgb(180, 210, 230), 0.8F), k.at(0.0D, 1.0D, 0.0D), 0.25D, 12, 0.15D, false);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.at(0.0D, 1.0D, 0.0D), Vec3.UP, 70.0D, 4, 0.1D, 0.2D);
                k.sound("minecraft:entity.splash_potion.break", 0.6D, 1.2D);
            }
        });
        cues.cue("greyed_brew", 10, (CueKit k) -> {
            int stacks = Math.max(1, k.integer("stacks", 1));
            if (k.every(2)) {
                k.spiral(k.dust(new Rgb(120, 120, 120), 0.7F), k.anchor(), Vec3.UP, 0.4D, 1.6D, 1.0D, 2 + stacks, k.age() * 30.0D, 0.03D, 0.0D);
            }
        });
    }

    /** Thrown axes, their trails and their returns. */
    private static void throwing(CueSet cues) {
        cues.cue("axe_throw", 1, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-0.3D);
            k.point(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor(), back.add(k.gauss(0.02D), 0.0D, k.gauss(0.02D)));
        });
        cues.cue("ranger_streak", 1, (CueKit k) -> {
            Vec3 back = k.motion();
            k.line(k.brush("adapt:speedline", "minecraft:cloud"), k.anchor(), k.anchor().subtract(back.multiply(1.2D)), 3, Vec3.ZERO);
        });
        cues.cue("borrowed_edge", 1, (CueKit k) -> {
            if (k.every(3)) {
                k.point(k.brush("adapt:ore_glint", "minecraft:enchant"), k.anchor(), Vec3.ZERO);
            }
        });
        cues.cue("book_flutter", 4, (CueKit k) -> {
            if (k.at(0) || k.at(3)) {
                k.sound("minecraft:item.book.page_turn", 0.6D, 1.2D);
            }
        });
        cues.cue("bounce", 6, (CueKit k) -> {
            Vec3 to = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            if (k.at(0)) {
                k.disc(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), k.vector("velocity", Vec3.UP), 0.3D, 10, 0.12D, 0.08D);
                k.sound("minecraft:block.wood.hit", 0.7D, 1.3D + 0.1D * k.integer("bounce", 0));
            }
            double t = Math.min(1.0D, (k.age() + 1) / 5.0D);
            k.point(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor().add(to.subtract(k.anchor()).multiply(t)), Vec3.ZERO);
        });
        cues.cue("wind_ring", 8, (CueKit k) -> {
            if (k.age() < 5) {
                k.ring(k.brush("adapt:gust", "minecraft:poof"), k.at(0.0D, 0.6D, 0.0D), 0.4D + k.age() * 0.35D, 14, 0.1D, 0.04D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.breeze.wind_burst", 0.6D, 1.2D);
            }
        });
        cues.cue("grave_ricochet", 8, (CueKit k) -> {
            Vec3 to = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            double t = Math.min(1.0D, (k.age() + 1) / 6.0D);
            Vec3 head = k.anchor().add(to.subtract(k.anchor()).multiply(t));
            k.point(k.brush("adapt:bone_shard", "minecraft:white_ash"), head, new Vec3(k.gauss(0.03D), 0.02D, k.gauss(0.03D)));
            k.point(k.brush("adapt:bone_dust", "minecraft:white_ash"), head, Vec3.ZERO);
            if (k.at(0)) {
                k.sound("minecraft:entity.skeleton.hurt", 0.5D, 1.4D);
            }
        });
        cues.cue("hatchet_rope", 1, (CueKit k) -> {
            Vec3 axe = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            Vec3 hand = k.at(0.0D, 1.2D, 0.0D);
            double sag = Math.min(1.0D, hand.subtract(axe).lengthSquared() / 64.0D) * 0.6D;
            int points = 10;
            for (int index = 0; index <= points; index++) {
                double t = (double) index / points;
                Vec3 at = hand.add(axe.subtract(hand).multiply(t)).add(0.0D, -Math.sin(Math.PI * t) * sag, 0.0D);
                k.point(k.brush("adapt:thread", "minecraft:crit").tint(new Rgb(150, 120, 80)), at, Vec3.ZERO);
            }
        });
        cues.cue("homing_tear", 12, (CueKit k) -> {
            Vec3 to = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            double open = Math.sin(Math.PI * k.progress());
            k.disc(k.brush("adapt:tear_edge", "minecraft:portal"), k.anchor(), to.subtract(k.anchor()), 0.2D + 0.4D * open, 12, 0.0D, 0.0D);
            if (k.during(2, 9)) {
                double t = (k.age() - 2) / 7.0D;
                k.point(k.brush("adapt:pocket_rift", "minecraft:portal"), k.anchor().add(to.subtract(k.anchor()).multiply(t)), Vec3.ZERO);
                k.point(k.dust(VOID, 0.8F), k.anchor().add(to.subtract(k.anchor()).multiply(t)), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.4D);
            }
        });
        cues.cue("void_trail", 12, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-1.0D);
            k.line(k.dust(VOID, 0.9F), k.anchor().add(0.0D, 0.5D, 0.0D), k.anchor().add(0.0D, 0.5D, 0.0D).add(back.multiply(1.5D)), 4, Vec3.ZERO);
        });
        cues.cue("tear", 12, (CueKit k) -> {
            Vec3 exit = k.at(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
            Vec3 normal = exit.subtract(k.anchor()).lengthSquared() > 1.0E-4D ? exit.subtract(k.anchor()) : k.look();
            double open = Math.sin(Math.PI * k.progress());
            k.disc(k.brush("adapt:tear_edge", "minecraft:portal"), k.anchor(), normal, 0.15D + 0.45D * open, 12, 0.0D, 0.0D);
            if (exit.subtract(k.anchor()).lengthSquared() > 1.0E-4D) {
                k.disc(k.brush("adapt:tear_edge", "minecraft:portal"), exit, normal, 0.15D + 0.45D * open, 12, 0.0D, 0.0D);
            }
            if (k.at(3)) {
                Id block = k.id("block", null);
                if (block != null) {
                    k.sphere(k.block(block), k.anchor(), 0.3D, 8, -0.06D, false);
                }
                k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.6D);
            }
        });
        cues.cue("soul_tether", 10, (CueKit k) -> {
            Vec3 to = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            double wobble = Math.sin(k.age() * 1.3D) * 0.15D;
            int points = 9;
            for (int index = 0; index <= points; index++) {
                double t = (double) index / points;
                Vec3 at = k.anchor().add(to.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * wobble, 0.0D);
                k.point(k.dust(SOUL, 0.7F), at, Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.6D, 1.0D);
            }
        });
        cues.cue("linked_throw", 11, (CueKit k) -> {
            if (k.at(10)) {
                k.cone(k.brush("adapt:soul_wisp", "minecraft:sculk_soul"), k.anchor(), Vec3.UP, 50.0D, 6, 0.05D, 0.12D);
                k.sound("minecraft:item.trident.return", 0.6D, 1.2D);
            }
        });
        cues.cue("tidebound_return", 16, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-0.5D);
            k.point(k.brush("adapt:tide_glint", "minecraft:bubble"), k.anchor(), back);
        });
        cues.cue("worldsplitter", 14, (CueKit k) -> {
            if (k.age() < 6) {
                k.ring(k.brush("adapt:impact_ring", "minecraft:poof"), k.at(0.0D, 0.1D, 0.0D), 0.5D + k.age() * 0.5D, 18, 0.05D, 0.0D);
            }
            if (k.at(0)) {
                k.cone(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor(), Vec3.UP, 50.0D, 10, 0.2D, 0.4D);
                k.cone(k.block(Id.minecraft("stone")), k.anchor(), Vec3.UP, 40.0D, 8, 0.15D, 0.3D);
                k.sound("minecraft:entity.generic.explode", 0.5D, 1.4D);
            }
        });
        cues.cue("splinter_burst", 1, (CueKit k) -> {
            Vec3 face = k.vector("direction", k.look()).multiply(-1.0D);
            if (k.at(0)) {
                k.cone(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor(), face, 40.0D, 12, 0.15D, 0.35D);
                k.sound("minecraft:block.wood.break", 0.6D, 1.6D);
            }
        });
        cues.cue("board_catch", 1, (CueKit k) -> {
            Vec3 shield = k.at(0.0D, 1.1D, 0.0D).add(CueKit.flat(k.look()).multiply(0.5D)).add(CueKit.side(k.look()).multiply(-0.35D));
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.7D, 1.2D);
            }
        });
    }

    /** Bark plates and flakes. */
    private static void bark(CueSet cues) {
        cues.cue("bark_flake", 10, (CueKit k) -> {
            Vec3 to = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            double t = k.progress();
            Vec3 at = k.anchor().add(to.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 1.0D, 0.0D);
            k.point(k.brush("adapt:bark", "minecraft:crit"), at, Vec3.ZERO);
            if (k.at(9)) {
                k.sound("minecraft:block.wood.place", 0.4D, 1.4D);
            }
        });
        cues.cue("bark_kick", 6, (CueKit k) -> {
            int stacks = Math.max(1, k.integer("stacks", 3));
            if (k.at(0)) {
                k.ring(k.brush("adapt:bark", "minecraft:crit"), k.at(0.0D, 0.1D, 0.0D), 0.35D, Math.min(12, 3 + stacks), 0.14D, 0.12D);
                k.ring(k.dust(BARK, 0.8F), k.at(0.0D, 0.05D, 0.0D), 0.5D, 8, 0.05D, 0.0D);
                k.sound("minecraft:block.wood.step", 0.6D, 0.8D);
            }
        });
        cues.cue("bark_shed", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("adapt:bark", "minecraft:crit"), k.at(0.0D, 1.1D, 0.0D), 0.4D, 8, 0.1D, false);
                k.sound("minecraft:block.wood.break", 0.5D, 1.2D);
            }
        });
        cues.cue("bone_bark", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:bark", "minecraft:crit"), k.anchor(), Vec3.UP, 70.0D, 5, 0.1D, 0.25D);
                k.cone(k.brush("adapt:bone_shard", "minecraft:white_ash"), k.anchor(), Vec3.UP, 70.0D, 5, 0.1D, 0.25D);
                k.sound("minecraft:block.bone_block.break", 0.6D, 1.1D);
            }
        });
        cues.cue("driftwood", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.dust(DRIFTWOOD, 1.0F), k.at(0.0D, 1.0D, 0.0D), 0.45D, 12, 0.04D, false);
                k.sound("minecraft:block.wood.hit", 0.5D, 0.9D);
            }
        });
        cues.cue("plate_to_shield", 6, (CueKit k) -> {
            if (k.at(5)) {
                k.sound("minecraft:block.wood.place", 0.5D, 1.1D);
            }
        });
        cues.cue("sap_full", 7, (CueKit k) -> {
            if (k.at(6)) {
                k.sound("minecraft:item.bottle.fill", 0.6D, 0.9D);
            }
        });
        cues.cue("growth_ring", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("adapt:sprout", "minecraft:happy_villager"), k.at(0.0D, 0.1D, 0.0D), 0.5D, 8, 0.02D, 0.03D);
                k.sound("minecraft:block.wood.hit", 0.4D, 0.7D);
            }
        });
        cues.cue("forest_shimmer", 6, (CueKit k) -> {
            if (k.at(5)) {
                k.sound("minecraft:block.azalea.place", 0.5D, 1.2D);
            }
        });
        cues.cue("heal_motes", 12, (CueKit k) -> {
            Vec3 to = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            double t = k.progress();
            k.point(k.brush("adapt:blood_mote", "minecraft:damage_indicator"), k.anchor().add(to.subtract(k.anchor()).multiply(t)), Vec3.ZERO);
            k.point(k.dust(BLOOD, 0.6F), k.anchor().add(to.subtract(k.anchor()).multiply(Math.max(0.0D, t - 0.1D))), Vec3.ZERO);
        });
    }

    /** Ground smashes and the ripples they throw. */
    private static void ground(CueSet cues) {
        cues.cue("ground_smash", 10, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            if (k.age() < 6) {
                double ring = radius * (k.age() + 1) / 6.0D;
                k.ring(k.brush("adapt:dustwave", "minecraft:poof"), k.at(0.0D, 0.1D, 0.0D), ring, (int) Math.min(40, 12 + ring * 4), 0.02D, 0.03D);
            }
            if (k.at(0)) {
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), Vec3.UP, 70.0D, 12, 0.15D, 0.35D);
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), CueMotifs.ahead(k, 1.8D, 0.1D), Vec3.UP, 35.0D, 6, 0.2D, 0.35D);
                k.sound("minecraft:entity.generic.explode", 0.5D, 1.6D);
            }
        });
        cues.cue("dive_land", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.line(k.brush("adapt:speedline", "minecraft:cloud"), k.at(0.0D, 3.0D, 0.0D), k.at(0.0D, 0.5D, 0.0D), 6, new Vec3(0.0D, -0.3D, 0.0D));
            }
            if (k.age() < 5) {
                k.ring(k.brush("adapt:dustwave", "minecraft:poof"), k.at(0.0D, 0.1D, 0.0D), 0.6D + k.age() * 0.6D, 16, 0.03D, 0.02D);
            }
        });
        cues.cue("cinder_wave", 10, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            if (k.age() < 6) {
                double ring = radius * (k.age() + 1) / 6.0D;
                k.ring(k.brush("adapt:ember", "minecraft:flame"), k.at(0.0D, 0.1D, 0.0D), ring, (int) Math.min(40, 12 + ring * 4), 0.02D, 0.08D);
                k.ring(k.brush("adapt:ash_fall", "minecraft:ash"), k.at(0.0D, 0.3D, 0.0D), ring * 0.9D, 8, 0.0D, 0.04D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.fire.ambient", 0.8D, 0.7D);
            }
        });
        cues.cue("ember_trail", 20, (CueKit k) -> {
            k.point(k.brush("adapt:ember", "minecraft:flame"), k.at(k.gauss(0.2D), 0.5D + k.gauss(0.2D), k.gauss(0.2D)), k.motion().multiply(-0.3D));
            if (k.every(4)) {
                k.point(k.brush("minecraft:smoke"), k.at(0.0D, 0.8D, 0.0D), new Vec3(0.0D, 0.04D, 0.0D));
            }
        });
        cues.cue("dirt_ripple", 10, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            if (k.age() < 6) {
                double ring = radius * (k.age() + 1) / 6.0D;
                k.ring(k.brush("adapt:dirt_clod", "minecraft:poof"), k.at(0.0D, 0.1D, 0.0D), ring, (int) Math.min(36, 10 + ring * 4), 0.01D, 0.12D);
                k.ring(k.dust(DIRT, 1.1F), k.at(0.0D, 0.05D, 0.0D), ring, 10, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.rooted_dirt.place", 0.8D, 0.7D);
            }
        });
        cues.cue("rebound", 10, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            if (k.age() < 6) {
                double ring = radius * (k.age() + 1) / 6.0D;
                k.ring(k.dust(HUNTER, 1.2F), k.at(0.0D, 0.1D, 0.0D), ring, (int) Math.min(40, 12 + ring * 4), 0.02D, 0.0D);
                k.ring(k.brush("adapt:dustwave", "minecraft:poof"), k.at(0.0D, 0.1D, 0.0D), ring * 0.85D, 10, 0.03D, 0.03D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.explode", 0.4D, 1.8D);
            }
        });
        cues.cue("golem_slam", 8, (CueKit k) -> {
            double radius = k.number("radius", 1.5D);
            if (k.age() < 5) {
                k.ring(k.brush("adapt:dustwave", "minecraft:poof"), k.at(0.0D, 0.05D, 0.0D), radius * (k.age() + 1) / 5.0D, 10, 0.02D, 0.02D);
            }
            if (k.at(0)) {
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), Vec3.UP, 60.0D, 5, 0.1D, 0.2D);
                k.sound("minecraft:entity.iron_golem.attack", 0.6D, 1.6D);
            }
        });
        cues.cue("clock_ring", 40, (CueKit k) -> {
            double strength = k.envelope(4, 6);
            if (k.every(2) && k.count(8, strength) > 0) {
                k.ring(k.brush("adapt:chrono_ring", "minecraft:enchant"), k.at(0.0D, 1.0D, 0.0D), 0.7D, k.count(10, strength), 0.0D, 0.0D);
                double hand = Math.toRadians(k.age() * 18.0D);
                k.line(k.brush("adapt:clock_tick", "minecraft:enchant"), k.at(0.0D, 1.0D, 0.0D),
                        k.at(Math.cos(hand) * 0.6D, 1.0D, Math.sin(hand) * 0.6D), 4, Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.hat", 0.5D, 0.6D);
            }
        });
        cues.cue("slowing_clock", 40, (CueKit k) -> {
            int stacks = Math.max(1, k.integer("stacks", 1));
            boolean rooted = k.number("rooted", 0.0D) > 0.0D;
            double strength = k.envelope(4, 8);
            if (k.every(rooted ? 2 : 4) && k.count(6, strength) > 0) {
                k.ring(k.brush("adapt:chrono_ring", "minecraft:enchant"), k.at(0.0D, 0.2D, 0.0D), 0.5D + stacks * 0.1D, 6 + stacks * 2, 0.0D, 0.0D);
                double hand = Math.toRadians(k.age() * (rooted ? 0.0D : 12.0D));
                k.point(k.brush("adapt:clock_tick", "minecraft:enchant"), k.at(Math.cos(hand) * 0.6D, 1.8D, Math.sin(hand) * 0.6D), Vec3.ZERO);
            }
        });
        cues.cue("dust_trail", 40, (CueKit k) -> {
            double strength = k.envelope(2, 8);
            if (k.count(1, strength) > 0) {
                k.point(k.brush("adapt:scuff", "minecraft:poof"), k.at(k.gauss(0.15D), 0.05D, k.gauss(0.15D)), k.motion().multiply(-0.2D).add(0.0D, 0.02D, 0.0D));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.step", 0.5D, 1.3D);
            }
        });
        cues.cue("blood_ground_trail", 1, (CueKit k) -> {
            if (k.every(3)) {
                k.point(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.at(k.gauss(0.15D), 0.05D, k.gauss(0.15D)), Vec3.ZERO);
            }
        });
    }

    /** Effects on players and creatures for the P3 rows. */
    private static void bodies(CueSet cues) {
        cues.cue("shield_split", 8, (CueKit k) -> {
            Vec3 face = k.vector("direction", k.look()).multiply(-1.0D);
            Vec3 shield = k.anchor().add(face.multiply(0.4D));
            Vec3 right = CueKit.side(face);
            if (k.age() < 3) {
                double reach = 0.15D * (k.age() + 1);
                k.line(k.dust(new Rgb(240, 240, 240), 0.5F), shield.add(0.0D, reach, 0.0D), shield.add(right.multiply(reach * 0.4D)).add(0.0D, -reach, 0.0D), 5, Vec3.ZERO);
            }
            if (k.at(0)) {
                k.cone(k.brush("adapt:woodchip", "minecraft:crit"), shield, face, 45.0D, 10, 0.15D, 0.3D);
                k.sound("minecraft:item.shield.break", 0.6D, 1.2D);
            }
        });
        cues.cue("stone_plate", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.dust(STONE, 1.2F), k.at(0.0D, 1.1D, 0.0D), 0.5D, 10, -0.08D, false);
                k.sound("minecraft:block.stone.place", 0.6D, 1.2D);
            }
        });
        cues.cue("glint_wipe", 10, (CueKit k) -> {
            if (k.age() < 6) {
                double y = 1.8D - k.age() * 0.3D;
                k.ring(k.dust(new Rgb(170, 90, 230), 0.7F), k.at(0.0D, y, 0.0D), 0.45D, 10, 0.03D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.4D, 0.6D);
            }
        });
        cues.cue("charred_bark", 20, (CueKit k) -> {
            if (k.every(3)) {
                k.point(k.brush("adapt:ember", "minecraft:flame"), k.at(k.gauss(0.3D), 0.6D + k.random().nextDouble() * 1.0D, k.gauss(0.3D)), new Vec3(0.0D, 0.03D, 0.0D));
                k.point(k.dust(new Rgb(30, 25, 20), 0.8F), k.at(k.gauss(0.3D), 1.0D, k.gauss(0.3D)), new Vec3(0.0D, -0.02D, 0.0D));
            }
        });
        cues.cue("mill_split", 12, (CueKit k) -> {
            Vec3 to = k.entity("target");
            if (to == null) {
                return;
            }
            Vec3 chest = to.add(0.0D, 1.0D, 0.0D);
            double t = k.progress();
            Vec3 at = k.anchor().add(chest.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 0.8D, 0.0D);
            if (t < 0.5D) {
                k.point(k.dust(BARK, 1.2F), at, Vec3.ZERO);
            } else {
                Vec3 side = CueKit.side(chest.subtract(k.anchor()));
                k.point(k.dust(new Rgb(200, 165, 110), 0.9F), at.add(side.multiply(0.15D)), Vec3.ZERO);
                k.point(k.dust(new Rgb(200, 165, 110), 0.9F), at.add(side.multiply(-0.15D)), Vec3.ZERO);
            }
            if (k.at(6)) {
                k.scatter(k.brush("adapt:sawdust", "minecraft:white_ash"), at, 4, 0.1D, 0.02D);
                k.sound("minecraft:item.axe.strip", 0.4D, 1.6D);
            }
        });
    }
}
