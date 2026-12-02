package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Axes's secondary cues: stacks, catches, throw hits and trails, flung blocks and the pair abilities' small beats. */
final class AxesHitCues {
    private static final Rgb STEEL = new Rgb(215, 215, 205);
    private static final Rgb SUNDER = new Rgb(230, 120, 40);
    private static final Rgb SHADOW = new Rgb(45, 45, 55);

    private AxesHitCues() {
    }

    static void register(CueSet cues) {
        wood(cues);
        throwing(cues);
        flung(cues);
        pairs(cues);
    }

    private static CueKit.Brush chip(CueKit k) {
        return k.brush("adapt:woodchip", "minecraft:crit");
    }

    private static CueKit.Brush spark(CueKit k) {
        return k.brush("adapt:steel_spark", "minecraft:crit");
    }

    private static Vec3 unit(Vec3 vector, Vec3 fallback) {
        return vector.lengthSquared() > 1.0E-6D ? vector.normalize() : fallback;
    }

    /** A point on a hop from {@code from} to {@code to}, lifted by {@code lift} in the middle. */
    private static Vec3 hop(Vec3 from, Vec3 to, double t, double lift) {
        return from.add(to.subtract(from).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * lift, 0.0D);
    }

    /** Chopping, felling, catching drops and the sunder marks. */
    private static void wood(CueSet cues) {
        cues.cue("bark_plate", 1, (CueKit k) -> {
            int stacks = Math.max(1, k.integer("stacks", 1));
            Id wood = k.id("block", Id.minecraft("oak_wood"));
            if (k.at(0)) {
                k.disc(k.block(wood), k.anchor(), Vec3.UP, 0.85D, 5 + stacks, -0.12D, 0.0D);
            }
        });
        cues.cue("chop_climb", 1, (CueKit k) -> {
            int steps = Math.max(1, k.integer("steps", 3));
            if (k.age() >= steps) {
                return;
            }
            double rise = (k.age() + 1.0D) / steps;
            Vec3 cut = k.vector("base", k.anchor()).add(0.0D, k.number("height", 1.0D) * rise, 0.0D);
            k.disc(k.block(k.id("block", Id.minecraft("oak_log"))), cut, Vec3.UP, 0.55D, k.count(6), 0.1D, 0.04D);
            k.scatter(k.brush("adapt:woodchip", "minecraft:crit"), cut, k.count(2), 0.3D, 0.05D);
            if (k.every(2)) {
                k.sound(Id.minecraft("item.axe.strip"), cut, 0.6D, 0.9D + 0.5D * rise);
            }
        });
        cues.cue("trophy", 17, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:ui.toast.challenge_complete", k.number("volume", 0.7D), 1.0D);
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.6D);
            }
            if (k.at(16)) {
                k.sphere(k.brush("adapt:leaf_fall", "minecraft:cherry_leaves"), k.at(0.0D, 1.5D, 0.0D), 0.4D, 10, 0.08D, true);
                k.ring(k.brush("adapt:xp_glint", "minecraft:wax_on"), k.at(0.0D, 1.4D, 0.0D), 0.6D, 8, 0.0D, 0.0D);
            }
        });
        cues.cue("cleave_cut", 1, (CueKit k) -> {
            Vec3 dir = unit(CueKit.flat(k.vector("direction", k.look())), new Vec3(0.0D, 0.0D, 1.0D));
            Vec3 across = CueKit.side(dir);
            if (k.at(0)) {
                k.line(k.dust(STEEL, 0.9F), k.anchor().add(across.multiply(-0.45D)).add(0.0D, 0.3D, 0.0D),
                        k.anchor().add(across.multiply(0.45D)).add(0.0D, -0.3D, 0.0D), 7, Vec3.ZERO);
                k.cone(chip(k), k.anchor().add(dir.multiply(0.2D)), dir.add(0.0D, 0.25D, 0.0D), 30.0D, 4, 0.15D, 0.3D);
            }
        });
        cues.cue("log_swap", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.sweet_berry_bush.pick_berries", 0.6D, 1.2D);
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.6D);
            }
        });
        cues.cue("drop_fly", 1, (CueKit k) -> {
            Vec3 to = k.vector("to", k.at(0.0D, 1.0D, 0.0D));
            if (k.at(0)) {
                k.sound(Id.minecraft("entity.item.pickup"), to, 0.5D, k.number("pitch", 1.2D));
                k.sound(Id.minecraft("block.amethyst_block.hit"), to, 0.3D, 1.8D);
            }
        });
        cues.cue("overflow_thud", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.dispenser.fail", 0.4D, 0.8D);
                k.ring(k.brush("adapt:scuff", "minecraft:poof"), k.at(0.0D, -0.95D, 0.0D), 0.4D, 6, 0.04D, 0.0D);
            }
        });
        cues.cue("leaf_sweep", 10, (CueKit k) -> {
            Vec3 to = k.vector("to", k.anchor());
            Id leaves = k.id("block", Id.minecraft("oak_leaves"));
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.2D);
            }
            if (k.age() < 5) {
                double sway = Math.sin(k.age() * 1.3D) * 0.03D;
                Vec3 at = k.anchor().add(to.subtract(k.anchor()).multiply((k.age() + 1.0D) / 5.0D));
                k.point(k.brush("adapt:leaf_fall", "minecraft:cherry_leaves"), at, new Vec3(sway, -0.02D, -sway));
            }
            if (k.at(4)) {
                k.sphere(k.block(leaves), to, 0.3D, 6, 0.08D, false);
            }
        });
        cues.cue("canopy_clear", 11, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.5D);
            }
            if (k.age() <= 10 && k.every(2)) {
                k.ring(k.brush("adapt:leaf_fall", "minecraft:cherry_leaves"), k.anchor(), 0.5D + k.age() * 0.25D, 8, 0.02D, -0.02D);
            }
        });
        cues.cue("sunder_shred", 1, (CueKit k) -> {
            Rgb color = k.color("color", SUNDER);
            double radius = k.number("radius", 0.7D);
            if (k.at(0)) {
                k.ring(k.dust(color, 1.0F), k.anchor(), radius, 10, -0.05D, 0.0D);
                k.ring(spark(k), k.anchor(), 0.2D, 4, 0.2D, 0.03D);
                if (k.flag("sound")) {
                    k.sound("minecraft:item.shield.break", 0.5D, 1.2D);
                }
            }
        });
        cues.cue("vein_bite", 1, (CueKit k) -> {
            Vec3 at = k.vector("at", k.anchor());
            if (k.at(0)) {
                k.sound(Id.minecraft("item.axe.strip"), at, 1.0D, 0.7D);
            }
        });
        cues.cue("stump_settle", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.ravager.stunned", 0.3D, 0.6D);
            }
            if (k.at(9)) {
                k.ring(k.brush("adapt:sawdust", "minecraft:white_ash"), k.at(0.0D, -0.45D, 0.0D), 0.8D, 10, 0.04D, 0.0D);
            }
        });
    }

    /** The thrown axe: release, flight, hit, breaking and the catch. */
    private static void throwing(CueSet cues) {
        cues.cue("throw_release", 1, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            if (k.at(0)) {
                k.cone(chip(k), k.anchor(), dir, 20.0D, 6, 0.3D, 0.6D);
                k.arc(k.dust(STEEL, 0.8F), k.anchor(), dir, 0.6D, 120.0D, 7, 0.02D, 0.0D);
                k.sound("minecraft:item.trident.throw", 0.8D, 1.2D);
                k.sound("minecraft:item.axe.strip", 0.4D, 0.7D);
            }
        });
        cues.cue("throw_trail", 20, (CueKit k) -> {
            boolean heavy = k.flag("heavy");
            Vec3 dir = unit(k.motion(), k.look());
            Vec3 across = CueKit.side(dir);
            Vec3 plane = unit(across.cross(dir), Vec3.UP);
            double angle = Math.toRadians(k.age() * 90.0D);
            Vec3 blade = dir.multiply(Math.cos(angle)).add(plane.multiply(Math.sin(angle))).multiply(0.35D);
            CueKit.Brush head = heavy ? spark(k) : chip(k);
            int ends = k.count(2, k.envelope(3, 0));
            for (int end = 0; end < ends; end++) {
                k.point(head, end == 0 ? k.anchor().add(blade) : k.anchor().subtract(blade), Vec3.ZERO);
            }
        });
        cues.cue("throw_hit", 1, (CueKit k) -> {
            boolean heavy = k.flag("heavy");
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            Vec3 across = CueKit.side(dir);
            if (k.at(0)) {
                k.cone(spark(k), k.anchor(), dir, 35.0D, 6, 0.2D, 0.4D);
                k.line(k.dust(heavy ? SUNDER : STEEL, 0.9F), k.anchor().add(across.multiply(-0.4D)).add(0.0D, 0.25D, 0.0D),
                        k.anchor().add(across.multiply(0.4D)).add(0.0D, -0.25D, 0.0D), 5, Vec3.ZERO);
                if (heavy) {
                    k.cone(k.block(Id.minecraft("stone")), k.anchor(), dir.add(0.0D, 0.4D, 0.0D), 45.0D, 5, 0.12D, 0.25D);
                    k.sound("minecraft:entity.player.attack.strong", 0.8D, 0.7D);
                } else {
                    k.sound("minecraft:entity.player.attack.crit", 0.8D, 1.0D);
                    k.sound("minecraft:item.axe.strip", 0.4D, 0.8D);
                }
            }
        });
        cues.cue("axe_shatter", 1, (CueKit k) -> {
            boolean heavy = k.flag("heavy");
            if (k.at(0)) {
                k.cone(spark(k), k.anchor(), Vec3.UP, 70.0D, 6, 0.15D, 0.3D);
                k.sphere(chip(k), k.anchor(), 0.15D, 5, 0.08D, false);
                if (heavy) {
                    k.sphere(k.block(Id.minecraft("stone")), k.anchor(), 0.2D, 6, 0.1D, true);
                }
                k.sound("minecraft:entity.item.break", heavy ? 0.6D : 0.8D, heavy ? 0.7D : 0.9D);
            }
        });
        cues.cue("throw_return", 5, (CueKit k) -> {
            boolean heavy = k.flag("heavy");
            if (k.at(0)) {
                k.sound("minecraft:item.trident.return", 0.7D, heavy ? 0.8D : 1.1D);
            }
            if (k.at(4)) {
                k.sphere(chip(k), k.anchor(), 0.15D, 4, 0.05D, false);
                k.sound("minecraft:entity.experience_orb.pickup", 0.4D, 1.4D);
            }
        });
    }

    /** Blocks thrown by an axe: leaving the hand, landing, striking and the return hop. */
    private static void flung(CueSet cues) {
        cues.cue("fling_launch", 8, (CueKit k) -> {
            Id block = k.id("block", Id.minecraft("dirt"));
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            if (k.at(0)) {
                k.cone(k.block(block), k.anchor(), dir.add(0.0D, 0.2D, 0.0D), 30.0D, 5, 0.15D, 0.3D);
                k.cone(k.brush("adapt:gust", "minecraft:cloud"), k.anchor(), dir.multiply(-1.0D), 25.0D, 3, 0.05D, 0.12D);
                k.sound("minecraft:entity.snowball.throw", 0.7D, 0.6D);
                Id breakSound = k.id("sound", null);
                if (breakSound != null) {
                    k.sound(breakSound, k.anchor(), 0.5D, 1.3D);
                }
            }
        });
        cues.cue("fling_impact", 1, (CueKit k) -> {
            Id block = k.id("block", Id.minecraft("dirt"));
            if (k.at(0)) {
                k.sphere(k.block(block), k.anchor(), 0.3D, 12, 0.2D, true);
                k.ring(k.brush("adapt:impact_ring", "minecraft:poof"), k.at(0.0D, 0.05D, 0.0D), 0.6D, 8, 0.0D, 0.0D);
                Id breakSound = k.id("sound", null);
                if (breakSound != null) {
                    k.sound(breakSound, k.anchor(), 1.0D, 0.8D);
                }
                k.sound("minecraft:entity.player.attack.knockback", 0.5D, 0.7D);
            }
        });
        cues.cue("fling_hit", 1, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            if (k.at(0)) {
                k.disc(k.brush("adapt:impact_ring", "minecraft:poof"), k.anchor(), dir, 0.35D, 8, 0.0D, 0.0D);
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), dir, 40.0D, 6, 0.15D, 0.35D);
                k.sound("minecraft:entity.player.attack.strong", 0.7D, 0.8D);
            }
        });
        cues.cue("fling_return", 1, (CueKit k) -> {
            Id block = k.id("block", null);
            CueKit.Brush crumb = block == null ? spark(k) : k.block(block);
            if (k.at(0)) {
                k.cone(crumb, k.anchor(), Vec3.UP, 50.0D, 4, 0.1D, 0.2D);
            }
        });
    }

    /** The pair abilities' secondary beats. */
    private static void pairs(CueSet cues) {
        cues.cue("bridge_settle", 14, (CueKit k) -> {
            Vec3 dir = unit(CueKit.flat(k.vector("direction", k.look())), new Vec3(0.0D, 0.0D, 1.0D));
            int length = Math.max(1, Math.min(10, k.integer("length", 3)));
            if (k.at(0)) {
                k.sound("minecraft:block.wood.place", 0.9D, 0.8D);
            }
            if (k.age() < length) {
                Vec3 deck = k.anchor().add(dir.multiply(k.age() + 1.0D)).add(0.0D, -0.45D, 0.0D);
                k.ring(k.brush("adapt:sawdust", "minecraft:white_ash"), deck, 0.4D, 4, 0.04D, 0.02D);
                k.cone(chip(k), deck, Vec3.UP, 50.0D, 2, 0.06D, 0.12D);
                if (k.every(2)) {
                    k.sound(Id.minecraft("block.wood.place"), deck, 0.4D, 0.9D + k.age() * 0.05D);
                }
            }
        });
        cues.cue("dive_rim", 1, (CueKit k) -> {
            double radius = Math.max(0.5D, k.number("radius", 3.0D));
            if (k.at(0)) {
                k.ring(k.brush("adapt:dustwave", "minecraft:poof"), k.at(0.0D, 0.1D, 0.0D), radius, 14, 0.15D, 0.05D);
                k.ring(k.brush("adapt:rock_chip", "minecraft:crit"), k.at(0.0D, 0.1D, 0.0D), radius, 10, 0.1D, 0.25D);
                k.sound("minecraft:entity.generic.explode", 0.3D, 1.5D);
            }
        });
        cues.cue("fetch_deliver", 10, (CueKit k) -> {
            Vec3 from = k.vector("from", k.at(0.0D, -0.5D, 0.0D));
            if (k.age() < 5) {
                double t = (k.age() + 1.0D) / 5.0D;
                k.point(k.brush("minecraft:heart", "minecraft:heart"), hop(from, k.anchor(), t, 0.6D), Vec3.ZERO);
            }
            if (k.at(4)) {
                k.sphere(chip(k), k.anchor(), 0.2D, 3, 0.05D, false);
                k.sound("minecraft:entity.item.pickup", 0.5D, 1.0D);
            }
        });
        cues.cue("ore_split", 1, (CueKit k) -> {
            Id ore = k.id("block", Id.minecraft("iron_ore"));
            if (k.at(0)) {
                k.sphere(k.block(ore), k.anchor(), 0.4D, 8, 0.12D, false);
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), Vec3.UP, 60.0D, 6, 0.15D, 0.3D);
                k.sound("minecraft:block.stone.break", 0.8D, 1.1D);
            }
        });
        cues.cue("recoil_puff", 1, (CueKit k) -> {
            Vec3 push = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, -1.0D));
            if (k.at(0)) {
                k.disc(k.brush("adapt:gust", "minecraft:cloud"), k.anchor(), push, 0.5D, 8, 0.08D, 0.0D);
                k.sound("minecraft:entity.player.attack.sweep", 0.3D, 1.6D);
            }
        });
        cues.cue("salvage_pop", 2, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            if (k.at(0)) {
                k.cone(spark(k), k.anchor(), dir, 50.0D, 8, 0.15D, 0.35D);
                k.ring(k.brush("adapt:forge_spark", "minecraft:crit"), k.anchor(), 0.4D, 6, 0.1D, 0.05D);
                k.sound("minecraft:item.shield.break", 0.7D, 0.8D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.chain.break", 0.5D, 1.2D);
            }
        });
        cues.cue("silent_strike", 1, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            Vec3 across = CueKit.side(dir);
            if (k.at(0)) {
                k.line(k.dust(SHADOW, 0.7F), k.anchor().add(across.multiply(-0.35D)).add(0.0D, 0.2D, 0.0D),
                        k.anchor().add(across.multiply(0.35D)).add(0.0D, -0.2D, 0.0D), 5, Vec3.ZERO);
                k.sphere(k.brush("adapt:shade", "minecraft:smoke"), k.anchor(), 0.6D, 8, -0.06D, false);
            }
        });
        cues.cue("wreck_ring", 12, (CueKit k) -> {
            Id block = k.id("block", Id.minecraft("stone"));
            if (k.at(0)) {
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), Vec3.UP, 50.0D, 5, 0.12D, 0.25D);
                k.sound("minecraft:block.stone.break", 0.7D, 1.1D);
            }
            if (k.age() < 6) {
                k.ring(k.block(block), k.anchor(), 0.3D + k.age() * 0.25D, 8, 0.05D, 0.08D);
            }
        });
    }
}
