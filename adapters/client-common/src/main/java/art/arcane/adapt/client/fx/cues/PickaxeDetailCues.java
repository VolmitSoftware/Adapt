package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Pickaxe's secondary cues: the small hits, pops, crumbs and procs around the main effects. */
final class PickaxeDetailCues {
    private static final Rgb STONE = new Rgb(128, 128, 128);
    private static final Rgb ASH = new Rgb(90, 90, 96);
    private static final Rgb GOLD = new Rgb(250, 205, 60);
    private static final Rgb STEAM = new Rgb(226, 228, 232);

    private PickaxeDetailCues() {
    }

    static void register(CueSet cues) {
        chisel(cues);
        breaks(cues);
        senses(cues);
        bodies(cues);
        hauls(cues);
    }

    /** Each opened block sheds a tiny bent sliver of slag. Offset the drips across the face. */
    static void moltenCrumb(CueKit k) {
        Vec3 at = k.anchor();
        double t = (k.age() + 1) / 10.0;
        double lean = Math.sin(at.x() * 13 + at.y() * 5 + at.z() * 7);
        double fall = .42 * t * t;
        Vec3 tip = new Vec3(lean * (.14 + .13 * t), .19 - fall, .15 * lean);
        MeshArt.taper(k, 0, t < .35 ? 0xFFC479 : t < .64 ? 0xC44A24 : 0x523948, .047, 1 - t * t,
                tip.add(-.1 * lean, .09 + fall * .22, .02), tip.add(-.037 * lean, .058, -.046),
                tip, tip.add(.035, -.042, .025));
    }

    /** Ore Chisel and its shots: pops, scuffs and the shatter of a worked-out face. */
    private static void chisel(CueSet cues) {
        cues.cue("chisel_pop", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.deepslate.place", 1.0D, 0.787D);
                k.sound("minecraft:block.amethyst_block.place", 0.55D, 1.89D);
            }
        });
        cues.cue("chisel_seal", 6, (CueKit k) -> {
            if (k.at(0) || k.at(3) || k.at(5)) {
                double t = Math.min(1.0D, k.age() / 5.0D);
                k.sound(Id.minecraft("block.amethyst_block.chime"), k.vector("at", k.anchor()), 0.35D, 1.2D + t * 0.7D);
            }
        });
        cues.cue("chisel_scuff", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.hit", 0.3D, 1.4D);
            }
        });
        cues.cue("chisel_shatter", 12, (CueKit k) -> {
            Vec3 center = k.anchor();
            Vec3 into = k.vector("direction", k.look());
            Vec3 face = center.subtract(into.multiply(0.5D));
            TradeArt.fracture(k, 0, face, into.multiply(-1.0D), 0.2D + 0.4D * Shells.ease((k.age() + 1.0D) / 4.0D),
                    Shells.ease((12.0D - k.age()) / 5.0D));
            if (k.at(0)) {
                k.sound("minecraft:block.basalt.break", 1.0D, 0.4D);
            }
            if (k.at(3)) {
                k.cone(k.block(k.id("block", null)), center, into, 50.0D, 10, 0.08D, 0.22D);
                k.sound("minecraft:block.deepslate.place", 1.0D, 0.887D);
            }
        });
        cues.cue("chip_pop", 10, (CueKit k) -> {
            Vec3 face = k.anchor();
            Vec3 out = towards(face, k.vector("toward", face.add(0.0D, 1.0D, 0.0D)));
            if (k.at(0)) {
                k.cone(k.block(k.id("block", null)), face, out, 30.0D, 8, 0.12D, 0.24D);
                k.point(k.brush("adapt:impact_ring", "minecraft:crit"), face.add(out.multiply(0.05D)), Vec3.ZERO);
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.5D);
            }
            if (k.at(3)) {
                k.point(k.brush("adapt:ore_glint", "minecraft:wax_on").tint(GOLD), face.add(out.multiply(0.3D)), Vec3.ZERO);
            }
        });
    }

    /** Blocks breaking under bores, veins, shafts and fills. */
    private static void breaks(CueSet cues) {
        cues.cue("bore_start", 12, (CueKit k) -> {
            Vec3 axis = k.vector("direction", k.look());
            Vec3 face = k.anchor().subtract(axis.multiply(0.5D));
            TradeArt.fracture(k, 0, face, axis.multiply(-1.0D), k.number("radius", 0.9D) * (0.4D + 0.6D * Shells.ease((k.age() + 1.0D) / 3.0D)),
                    Shells.ease((12.0D - k.age()) / 5.0D));
            TradeArt.chipsOut(k, 1, face, axis.multiply(-1.0D), Id.minecraft("stone"), 4, 0.1D, k.age(), 12);
            if (k.at(0)) {
                if (!k.flag("quiet")) {
                    k.sound("minecraft:block.stone.break", 0.5D, 0.7D);
                }
            }
        });
        cues.cue("bore_heave", 18, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.break", 0.6D, 0.5D);
                k.sound("minecraft:entity.ravager.step", 0.4D, 0.6D);
            }
        });
        cues.cue("bore_crumb", 8, (CueKit k) -> {
            if (k.at(0)) {
                Vec3 drill = k.vector("direction", Vec3.UP);
                k.point(k.block(k.id("block", Id.minecraft("stone"))), k.anchor().subtract(drill.multiply(0.4)),
                        drill.multiply(-0.055).add(0, 0.045, 0));
            }
        });
        cues.cue("molten_crumb", 10, PickaxeDetailCues::moltenCrumb);
        cues.cue("vein_crumb", 10, (CueKit k) -> {
            if (k.at(0) && k.flag("sound")) {
                k.sound("minecraft:block.stone.break", 0.5D, k.number("pitch", 0.8D));
            }
        });
        cues.cue("shaft_crumb", 8, (CueKit k) -> {
        });
        cues.cue("backfill", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.place", 0.4D, 1.2D);
            }
        });
        cues.cue("hidden_vein", 12, (CueKit k) -> {
            int count = Math.min(12, Math.max(1, k.integer("count", 1)));
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.hit", 0.5D, 1.4D);
            }
            if (k.age() < count) {
                int axis = k.age() % 3;
                double sign = (k.age() & 1) == 0 ? 0.52D : -0.52D;
                double a = k.gauss(0.2D);
                double b = k.gauss(0.2D);
                Vec3 spot = axis == 0 ? k.at(sign, a, b) : axis == 1 ? k.at(a, sign, b) : k.at(a, b, sign);
                k.point(k.brush("adapt:ore_glint", "minecraft:wax_on").tint(GOLD), spot, Vec3.ZERO);
            }
        });
        cues.cue("lode_ring", 16, (CueKit k) -> {
            double radius = k.number("radius", 1.5D);
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_cluster.break", 0.4D, 1.3D);
            }
            Looks.wave(k, 0, k.anchor(), 0.2D, radius, 0, 8, 7, GOLD.packed());
        });
        cues.cue("spawner_soul", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.6D, 1.0D);
            }
        });
        cues.cue("spawner_fizzle", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.fire.extinguish", 0.6D, 0.6D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.note_block.bass", 0.5D, 0.5D);
            }
        });
        cues.cue("fuse_smoke", 40, (CueKit k) -> {
            Vec3 wall = k.vector("at", k.anchor());
            Vec3 into = k.vector("direction", k.look());
            Vec3 front = wall.subtract(into.multiply(0.55D));
            int ticks = Math.max(1, k.integer("ticks", 40));
            double t = Math.min(1.0D, k.age() / (double) ticks);
            double angle = Math.toRadians(k.age() * 40.0D);
            Vec3 curl = CueKit.side(into).multiply(Math.cos(angle) * 0.12D).add(0.0D, Math.sin(angle) * 0.06D, 0.0D);
            if (k.every(2)) {
                k.point(k.dust(ASH, 0.9F + (float) (t * 0.6D)), front.add(curl), new Vec3(0.0D, 0.03D, 0.0D));
            }
            if (k.every(3)) {
                k.point(k.brush("adapt:forge_spark", "minecraft:electric_spark"), front.add(k.gauss(0.15D), -0.2D + t * 0.4D,
                        k.gauss(0.15D)), new Vec3(0.0D, 0.04D, 0.0D));
            }
            if (k.every(10)) {
                k.sound(Id.minecraft("block.stone.break"), wall, 0.4D, 0.8D + t);
            }
        });
    }

    /** Quarry Sense and the pick's own small signals. */
    private static void senses(CueSet cues) {
        cues.cue("sense_draw", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.8D, 1.35D);
            }
        });
        cues.cue("sense_empty", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.bass", 0.6D, 0.75D);
            }
        });
        cues.cue("cost_fail", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.place", 0.5D, 0.55D);
            }
        });
        cues.cue("smelt_glint", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.9D);
            }
        });
        cues.cue("quarry_surge", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:ore_glint", "minecraft:crit"), k.anchor(), Vec3.UP, 28, 3, 0.03, 0.07);
            }
        });
        cues.cue("pact_snap", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.place", 0.4D, 1.8D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 0.8D);
            }
            if (k.at(6)) {
                k.sound("minecraft:item.trident.return", 0.3D, 1.0D);
            }
        });
    }

    /** Effects on the miner's body: stone skin, climbs, rushes, seals and crowns. */
    private static void bodies(CueSet cues) {
        cues.cue("skin_stack", 12, (CueKit k) -> {
            if (k.at(0)) {
                int tier = Math.max(1, k.integer("tier", 1));
                k.sound("minecraft:block.stone.place", 0.5D, 0.8D + (tier - 1) * 0.2D);
            }
        });
        cues.cue("skin_cap", 14, (CueKit k) -> {
            double share = TradeArt.eased(k);
            TradeArt.heave(k, 0, k.anchor(), 0.3D + share * 0.7D, 0.4D, 0.16D * Math.sin(share * Math.PI),
                    Looks.strength(k, 2.0D, 5.0D), Id.minecraft("stone"));
            if (k.at(0)) {
                k.sound("minecraft:block.ancient_debris.place", 0.4D, 0.9D);
            }
        });
        cues.cue("vein_crown", 24, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.player.levelup", 0.4D, 2.0D);
            }
            if (k.at(15)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.8D);
            }
        });
        cues.cue("climb_kick", 8, (CueKit k) -> {
        });
        cues.cue("rush_kick", 8, (CueKit k) -> {
            Vec3 feet = k.anchor();
            Vec3 heading = k.heading();
            if (k.at(0)) {
                k.cone(k.dust(STONE, 1.1F), feet.add(0.0D, 0.1D, 0.0D), heading.multiply(-1.0D).add(0.0D, 0.4D, 0.0D), 30.0D, 6,
                        0.1D, 0.2D);
            }
            if (k.during(0, 4)) {
                Vec3 side = CueKit.side(heading).multiply(k.age() % 2 == 0 ? 0.35D : -0.35D);
                k.point(k.brush("adapt:speedline", "minecraft:crit"), feet.add(side).add(0.0D, 0.5D, 0.0D),
                        heading.multiply(-0.25D));
            }
        });
        cues.cue("lava_seal", 16, (CueKit k) -> {
            Vec3 feet = k.anchor();
            double radius = k.number("radius", 1.2D);
            if (k.at(0)) {
                k.sound("minecraft:block.fire.extinguish", 0.6D, 0.8D);
            }
            double share = TradeArt.eased(k);
            TradeArt.heave(k, 0, feet, 0.4D + share * (radius - 0.4D), 0.45D, 0.15D * Math.sin(Math.min(1.0D, share * 1.4D) * Math.PI),
                    Looks.strength(k, 2.0D, 6.0D), Id.minecraft("basalt"));
            Looks.wave(k, 1, feet.add(0.0D, 0.15D, 0.0D), radius, radius + 0.5D, 2, 12, 4, STEAM.packed());
        });
        cues.cue("pit_snap", 10, (CueKit k) -> {
            Vec3 feet = k.anchor();
            TradeArt.fracture(k, 0, feet, 0.4D + 0.5D * Shells.ease((k.age() + 1.0D) / 3.0D), Shells.ease((10.0D - k.age()) / 4.0D));
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.break", 0.5D, 0.8D);
            }
            if (k.during(1, 6)) {
                k.point(k.dust(STONE, 0.9F), feet.add(k.gauss(0.3D), 0.2D, k.gauss(0.3D)), new Vec3(0.0D, -0.08D, 0.0D));
            }
            if (k.at(3)) {
                k.scatter(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), feet.add(0.0D, 0.6D, 0.0D), 2, 0.15D, 0.02D);
            }
        });
        cues.cue("rockslide_impact", 12, (CueKit k) -> {
            Vec3 at = k.anchor().add(0.0D, 0.5D, 0.0D);
            Vec3 heading = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), at, heading.add(0.0D, 0.3D, 0.0D), 30.0D, 8, 0.2D, 0.4D);
                k.cone(k.block(Id.minecraft("stone")), at, heading, 40.0D, 6, 0.15D, 0.3D);
                k.sound("minecraft:block.gravel.break", 0.8D, 0.7D);
            }
            if (k.during(1, 8)) {
                k.point(k.dust(STONE, 1.4F), at.add(heading.multiply(-0.2D * k.age())).add(k.gauss(0.2D), -0.4D, k.gauss(0.2D)),
                        Vec3.ZERO);
            }
        });
        cues.cue("seam_line", 8, (CueKit k) -> {
            Vec3 from = k.anchor().add(0.0D, 1.0D, 0.0D);
            Vec3 to = k.vector("to", from);
            if (k.at(0)) {
                k.sound("minecraft:item.trident.riptide_1", 0.5D, 1.4D);
            }
            TradeArt.chipTrail(k, 0, from, to, Id.minecraft("stone"), 4, (k.age() + 1.0D) / 6.0D, 0.1D);
            if (k.at(5)) {
                k.point(k.brush("adapt:ore_glint", "minecraft:wax_on").tint(GOLD), to, Vec3.ZERO);
            }
        });
    }

    /** Items and orbs carried, stowed, fed and gathered. */
    private static void hauls(CueSet cues) {
        cues.cue("pack_full", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.bass", 0.4D, 0.6D);
            }
        });
        cues.cue("spawner_drop", 14, (CueKit k) -> {
            if (k.at(10)) {
                k.sound("minecraft:entity.item.pickup", 0.6D, 0.7D);
            }
        });
        cues.cue("golem_smelt", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.blastfurnace.fire_crackle", 0.6D, 1.0D);
            }
        });
        cues.cue("ender_stow", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.ender_chest.open", 0.3D, 1.5D);
            }
            if (k.at(10)) {
                k.sound("minecraft:block.ender_chest.close", 0.3D, 1.5D);
            }
        });
        cues.cue("bore_bubbles", 12, (CueKit k) -> {
            if (k.at(8)) {
                k.sound("minecraft:block.bubble_column.bubble_pop", 0.4D, 1.2D);
            }
        });
        cues.cue("orb_gather", 12, (CueKit k) -> {
            if (k.at(10)) {
                k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 1.4D);
            }
        });
        cues.cue("llama_pack", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.llama.chest", 0.5D, 1.1D);
            }
        });
        cues.cue("relic_appraise", 14, (CueKit k) -> {
            if (k.at(8)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.7D);
            }
        });
        cues.cue("spare_toss", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.copper_golem.item_drop", 0.6D, 1.2D);
            }
            if (k.at(13)) {
                k.sound(Id.minecraft("block.amethyst_block.chime"), k.vector("to", k.anchor()), 0.3D, 1.6D);
            }
        });
    }

    /** Unit vector from {@code from} toward {@code to}, straight up when they meet. */
    private static Vec3 towards(Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        return delta.lengthSquared() < 1.0E-6D ? Vec3.UP : delta.normalize();
    }
}
