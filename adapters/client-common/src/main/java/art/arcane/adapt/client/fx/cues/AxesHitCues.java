package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Axes's secondary cues: stacks, catches, throw hits and trails, flung blocks and the pair abilities' small beats. */
final class AxesHitCues {
    private static final Rgb STEEL = new Rgb(215, 215, 205);
    private static final Rgb SUNDER = new Rgb(230, 120, 40);
    private static final int GROOVE = 0x3A3430;
    private static final int MAX_GOUGES = 4;
    private static final double GOUGE_GAP = 0.06D;
    private static final double DIAGONAL = Math.sqrt(0.5D);
    private static final int SCRAPE_TICKS = 6;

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
            GearMeshes.shock(k, 0, GearMeshes.STRAND, 0xFFE08A, k.at(0.0D, 1.4D, 0.0D), 0.3D, 0.8D, 10, 14);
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
            GearMeshes.shock(k, 0, GearMeshes.STRAND, 0x9CE07A, k.anchor(), 0.5D, 3.0D, 0, 11);
            if (k.every(3)) {
                k.scatter(k.brush("adapt:leaf_fall", "minecraft:cherry_leaves"), k.anchor(), 2, 1.0D + k.age() * 0.2D, 0.02D);
            }
        });
        cues.cue("sunder_shred", 15, (CueKit k) -> AxesArt.shred(k, 0));
        cues.cue("sundering_shred", 15, AxesHitCues::sunderingShred);
        cues.cue("sunder_gouges", 1, AxesHitCues::sunderGouges);
        cues.cue("armor_break", 14, AxesHitCues::armorBreak);
        cues.cue("hurler_bite", 16, AxesHitCues::hurlerBite);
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

    /**
     * Armor Breaker's harder hit on a fully shredded target: a steel gouge cut diagonally across the struck face, two
     * flakes of its armour, a few sparks and one scrape.
     */
    static void armorBreak(CueKit k) {
        Vec3 from = k.vector("from", k.anchor().add(k.heading()));
        Vec3 at = k.anchor();
        Vec3 out = unit(CueKit.flat(from.subtract(at)), k.heading().multiply(-1.0D));
        AxesArt.armorFlakes(k, 0, at, k.id("armor", null), from, 1);
        double gouge = GearMeshes.window(k, 0, 10);
        if (gouge >= 0.0D) {
            Vec3 along = unit(CueKit.side(out).add(0.0D, 0.8D, 0.0D), Vec3.UP);
            AxesArt.strip(k, AxesArt.MAX_FLAKES, at.add(out.multiply(0.03D)), along, CueKit.side(along.add(out)), 0.55D, 0.07D,
                    AxesArt.STEEL, 1.0D - gouge);
        }
        if (k.at(0)) {
            k.cone(spark(k), at, out, 40.0D, 3, 0.1D, 0.2D);
            k.sound("minecraft:item.axe.scrape", 0.7D, 0.8D);
        }
    }

    /**
     * Hurler's bite on a split shield: bark splinters driven out behind the shield along the throw, as the thrown axe
     * carries through, landing on the ground beyond the target. Silent; the split itself is heard.
     */
    static void hurlerBite(CueKit k) {
        Vec3 along = unit(CueKit.flat(k.vector("direction", k.heading())), k.heading());
        AxesArt.splinters(k, 0, k.anchor().add(along.multiply(0.3D)), along, 3, AxesArt.BARK, 0.2D, 0, 10, 16);
    }

    /** Sundering Cleave's shred: Sunder's armour flakes, sparks and an amber scrape along the swing, silent. */
    static void sunderingShred(CueKit k) {
        Vec3 from = k.vector("from", k.anchor().add(k.heading()));
        int gained = k.integer("gained", 1);
        if (gained <= 0) {
            return;
        }
        Vec3 at = k.anchor();
        Vec3 out = unit(CueKit.flat(from.subtract(at)), k.heading().multiply(-1.0D));
        AxesArt.armorFlakes(k, 0, at, k.id("armor", null), from, gained);
        double scrape = GearMeshes.window(k, 0, SCRAPE_TICKS);
        if (scrape >= 0.0D) {
            AxesArt.strip(k, AxesArt.MAX_FLAKES, at.add(out.multiply(0.02D)), CueKit.side(out), out, 0.4D, 0.06D, AxesArt.AMBER,
                    0.8D * (1.0D - scrape));
        }
        if (k.at(0)) {
            k.cone(spark(k), at, out, 50.0D, 3, 0.1D, 0.2D);
        }
    }

    /**
     * The gouges a sundered creature carries, one per stack up to four, on its chest front: a dark groove with a bright
     * steel lip, the newest growing in over two ticks. Attached for as long as the shred lasts.
     */
    static void sunderGouges(CueKit k) {
        int stacks = Math.max(0, Math.min(MAX_GOUGES, k.integer("stacks", 1)));
        double height = k.number("height", 1.8D);
        double width = k.number("width", 0.6D);
        int grew = k.integer("grew", 0);
        Vec3 front = k.heading();
        Vec3 side = CueKit.side(front);
        Vec3 along = side.multiply(DIAGONAL).add(0.0D, DIAGONAL, 0.0D);
        Vec3 stack = Vec3.UP.multiply(DIAGONAL).subtract(side.multiply(DIAGONAL));
        Vec3 chest = k.anchor().add(front.multiply(width * 0.5D + 0.02D)).add(0.0D, height * 0.55D, 0.0D);
        for (int gouge = 0; gouge < stacks; gouge++) {
            double grown = gouge == stacks - 1 ? Math.min(1.0D, (k.age() - grew + 1.0D) / 2.0D) : 1.0D;
            if (grown <= 0.0D) {
                continue;
            }
            Vec3 at = chest.add(stack.multiply(gouge * GOUGE_GAP)).add(0.0D, height * 0.15D * gouge / MAX_GOUGES, 0.0D);
            AxesArt.strip(k, gouge * 2, at, along, stack, 0.3D * grown, 0.03D, GROOVE, 0.9D);
            AxesArt.strip(k, gouge * 2 + 1, at.add(stack.multiply(0.0225D)).add(front.multiply(0.002D)), along, stack, 0.3D * grown,
                    0.015D, AxesArt.STEEL, 0.9D);
        }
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
        cues.cue("silent_strike", 1, (CueKit k) -> {
            if (k.at(0)) {
                StealthCues.smoke(k, k.anchor(), 1);
            }
        });
    }
}
