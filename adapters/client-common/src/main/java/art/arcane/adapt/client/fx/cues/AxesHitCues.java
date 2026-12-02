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
        cues.cue("bark_plate", 8, (CueKit k) -> {
            int stacks = Math.max(1, k.integer("stacks", 1));
            Id wood = k.id("block", Id.minecraft("oak_wood"));
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0x8A6A44, k.anchor(), 0.9D, 0.3D, 0, 8);
            if (k.at(0)) {
                k.scatter(k.block(wood), k.anchor(), 3 + stacks, 0.6D, 0.04D);
            }
        });
        cues.cue("chop_climb", 1, (CueKit k) -> {
            int steps = Math.max(1, k.integer("steps", 3));
            if (k.age() >= steps) {
                return;
            }
            double rise = (k.age() + 1.0D) / steps;
            Vec3 cut = k.vector("base", k.anchor()).add(0.0D, k.number("height", 1.0D) * rise, 0.0D);
            k.scatter(k.block(k.id("block", Id.minecraft("oak_log"))), cut, k.count(4), 0.45D, 0.06D);
            k.scatter(k.brush("adapt:woodchip", "minecraft:crit"), cut, k.count(2), 0.3D, 0.05D);
            if (k.every(2)) {
                k.sound(Id.minecraft("item.axe.strip"), cut, 0.6D, 0.9D + 0.5D * rise);
            }
        });
        cues.cue("trophy", 24, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:ui.toast.challenge_complete", k.number("volume", 0.7D), 1.0D);
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.6D);
            }
            GearMeshes.shock(k, 0, GearMeshes.RUNES, 0xFFE08A, k.at(0.0D, 1.4D, 0.0D), 0.3D, 0.8D, 10, 14);
            GearMeshes.glint(k, 1, 0xFFF0B0, k.at(0.0D, 1.9D, 0.0D), 0.45D, 12, 12);
            if (k.at(16)) {
                k.scatter(k.brush("adapt:leaf_fall", "minecraft:cherry_leaves"), k.at(0.0D, 1.5D, 0.0D), 6, 0.4D, 0.05D);
            }
        });
        cues.cue("cleave_cut", 6, (CueKit k) -> {
            Vec3 dir = unit(CueKit.flat(k.vector("direction", k.look())), new Vec3(0.0D, 0.0D, 1.0D));
            Vec3 across = CueKit.side(dir);
            GearMeshes.streak(k, 0, GearMeshes.STRAND, STEEL.packed(), k.anchor().add(across.multiply(-0.45D)).add(0.0D, 0.3D, 0.0D),
                    k.anchor().add(across.multiply(0.45D)).add(0.0D, -0.3D, 0.0D), 0.05D, 0, 6);
            if (k.at(0)) {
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
        cues.cue("overflow_thud", 6, (CueKit k) -> {
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xD0C8B8, k.at(0.0D, -0.95D, 0.0D), 0.15D, 0.55D, 0, 6);
            if (k.at(0)) {
                k.sound("minecraft:block.dispenser.fail", 0.4D, 0.8D);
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
                k.scatter(k.block(leaves), to, 6, 0.3D, 0.06D);
            }
        });
        cues.cue("canopy_clear", 11, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.5D);
            }
            GearMeshes.shock(k, 0, GearMeshes.RUNES, 0x9CE07A, k.anchor(), 0.5D, 3.0D, 0, 11);
            if (k.every(3)) {
                k.scatter(k.brush("adapt:leaf_fall", "minecraft:cherry_leaves"), k.anchor(), 2, 1.0D + k.age() * 0.2D, 0.02D);
            }
        });
        cues.cue("sunder_shred", 7, (CueKit k) -> {
            Rgb color = k.color("color", SUNDER);
            double radius = k.number("radius", 0.7D);
            GearMeshes.face(k, 0, GearMeshes.SHOCK, color.packed(), k.anchor(), Vec3.UP, radius * (1.0D - 0.6D * k.progress()) * 0.5D,
                    radius * (1.0D - 0.6D * k.progress()), k.age() * 0.3D, GearMeshes.flare(GearMeshes.window(k, 0, 7)));
            if (k.at(0)) {
                k.cone(spark(k), k.anchor(), Vec3.UP, 70.0D, 4, 0.1D, 0.2D);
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
        cues.cue("stump_settle", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.ravager.stunned", 0.3D, 0.6D);
            }
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xE8D8B0, k.at(0.0D, -0.45D, 0.0D), 0.3D, 1.0D, 9, 7);
        });
    }

    /** The thrown axe: release, flight, hit, breaking and the catch. */
    private static void throwing(CueSet cues) {
        cues.cue("throw_release", 6, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            GearMeshes.slash(k, 0, STEEL.packed(), k.anchor(), CueKit.side(dir), dir, 0.7D, 100.0D, 90.0D, 0, 6);
            if (k.at(0)) {
                k.cone(chip(k), k.anchor(), dir, 20.0D, 4, 0.3D, 0.6D);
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
        cues.cue("throw_hit", 6, (CueKit k) -> {
            boolean heavy = k.flag("heavy");
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            Vec3 across = CueKit.side(dir);
            GearMeshes.streak(k, 0, GearMeshes.STRAND, (heavy ? SUNDER : STEEL).packed(), k.anchor().add(across.multiply(-0.4D)).add(0.0D, 0.25D, 0.0D),
                    k.anchor().add(across.multiply(0.4D)).add(0.0D, -0.25D, 0.0D), 0.05D, 0, 6);
            if (k.at(0)) {
                k.cone(spark(k), k.anchor(), dir, 35.0D, 6, 0.2D, 0.4D);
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
                k.scatter(chip(k), k.anchor(), 5, 0.15D, 0.08D);
                if (heavy) {
                    k.cone(k.block(Id.minecraft("stone")), k.anchor(), Vec3.UP, 80.0D, 6, 0.06D, 0.12D);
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
                k.scatter(chip(k), k.anchor(), 4, 0.15D, 0.05D);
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
        cues.cue("fling_impact", 8, (CueKit k) -> {
            Id block = k.id("block", Id.minecraft("dirt"));
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xD8D0C0, k.anchor(), 0.2D, 1.0D, 0, 8);
            if (k.at(0)) {
                k.cone(k.block(block), k.anchor(), Vec3.UP, 80.0D, 10, 0.1D, 0.2D);
                Id breakSound = k.id("sound", null);
                if (breakSound != null) {
                    k.sound(breakSound, k.anchor(), 1.0D, 0.8D);
                }
                k.sound("minecraft:entity.player.attack.knockback", 0.5D, 0.7D);
            }
        });
        cues.cue("fling_hit", 6, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            double share = GearMeshes.window(k, 0, 6);
            GearMeshes.face(k, 0, GearMeshes.SHOCK, 0xE0D8C8, k.anchor(), dir, 0.1D + 0.3D * share, 0.25D + 0.35D * share, 0.0D, GearMeshes.flare(share));
            if (k.at(0)) {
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
            for (int plank = 0; plank < length; plank++) {
                Vec3 board = k.anchor().add(dir.multiply(plank + 1.0D)).add(0.0D, -0.45D, 0.0D);
                GearMeshes.shock(k, plank, GearMeshes.SHOCK, 0xE8D8B0, board, 0.1D, 0.5D, plank, 5);
            }
            if (k.age() < length) {
                Vec3 deck = k.anchor().add(dir.multiply(k.age() + 1.0D)).add(0.0D, -0.45D, 0.0D);
                k.cone(chip(k), deck, Vec3.UP, 50.0D, 3, 0.06D, 0.12D);
                if (k.every(2)) {
                    k.sound(Id.minecraft("block.wood.place"), deck, 0.4D, 0.9D + k.age() * 0.05D);
                }
            }
        });
        cues.cue("dive_rim", 10, (CueKit k) -> {
            double radius = Math.max(0.5D, k.number("radius", 3.0D));
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xE0D8C8, k.anchor(), radius * 0.7D, radius * 1.3D, 0, 10);
            if (k.at(0)) {
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), Vec3.UP, 70.0D, 8, 0.1D, 0.25D);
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
                k.scatter(chip(k), k.anchor(), 3, 0.2D, 0.05D);
                k.sound("minecraft:entity.item.pickup", 0.5D, 1.0D);
            }
        });
        cues.cue("ore_split", 1, (CueKit k) -> {
            Id ore = k.id("block", Id.minecraft("iron_ore"));
            if (k.at(0)) {
                k.scatter(k.block(ore), k.anchor(), 8, 0.35D, 0.1D);
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), Vec3.UP, 60.0D, 6, 0.15D, 0.3D);
                k.sound("minecraft:block.stone.break", 0.8D, 1.1D);
            }
        });
        cues.cue("recoil_puff", 7, (CueKit k) -> {
            Vec3 push = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, -1.0D));
            double share = GearMeshes.window(k, 0, 7);
            GearMeshes.face(k, 0, GearMeshes.SWIRL, GearMeshes.WHITE, k.anchor().add(push.multiply(0.4D * share)), push, 0.2D + 0.3D * share,
                    0.45D + 0.4D * share, share * 2.0D, GearMeshes.flare(share));
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.3D, 1.6D);
            }
        });
        cues.cue("salvage_pop", 2, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            if (k.at(0)) {
                k.cone(spark(k), k.anchor(), dir, 50.0D, 8, 0.15D, 0.35D);
                k.scatter(k.brush("adapt:forge_spark", "minecraft:crit"), k.anchor(), 5, 0.3D, 0.1D);
                k.sound("minecraft:item.shield.break", 0.7D, 0.8D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.chain.break", 0.5D, 1.2D);
            }
        });
        cues.cue("silent_strike", 6, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
            Vec3 across = CueKit.side(dir);
            GearMeshes.streak(k, 0, GearMeshes.STRAND, SHADOW.packed() | 0x202020, k.anchor().add(across.multiply(-0.35D)).add(0.0D, 0.2D, 0.0D),
                    k.anchor().add(across.multiply(0.35D)).add(0.0D, -0.2D, 0.0D), 0.06D, 0, 6);
            if (k.at(0)) {
                k.scatter(k.brush("adapt:shade", "minecraft:smoke"), k.anchor(), 5, 0.5D, 0.02D);
            }
        });
        cues.cue("wreck_ring", 12, (CueKit k) -> {
            Id block = k.id("block", Id.minecraft("stone"));
            if (k.at(0)) {
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), Vec3.UP, 50.0D, 5, 0.12D, 0.25D);
                k.sound("minecraft:block.stone.break", 0.7D, 1.1D);
            }
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xB8B0A4, k.anchor(), 0.3D, 1.8D, 0, 10);
            if (k.at(2)) {
                k.scatter(k.block(block), k.anchor(), 6, 0.8D, 0.08D);
            }
        });
    }
}
