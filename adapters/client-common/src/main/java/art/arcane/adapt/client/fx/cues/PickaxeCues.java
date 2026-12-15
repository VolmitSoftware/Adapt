package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Pickaxe's coded cues. */
public final class PickaxeCues {
    private static final int SONAR_GLOW = 0x9FE8FF;
    private static final int VEIN_GOLD = 0xF2C14E;
    private static final int TUNNEL_GREY = 0xC8C0B0;
    private static final Rgb STONE = new Rgb(128, 128, 128);
    private static final Rgb SCULK = new Rgb(20, 110, 120);

    private PickaxeCues() {
    }

    public static void register(CueSet cues) {
        tools(cues);
        mining(cues);
        bodies(cues);
        links(cues);
        blocks(cues);
        core(cues);
        PickaxeDetailCues.register(cues);
    }

    /** The pick in hand: glows, sparks and bands that sit on the tool itself. */
    private static void tools(CueSet cues) {
        cues.cue("deep_core", 40, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.3D);
                if (k.flag("peak")) {
                    k.sound("minecraft:block.deepslate.place", 0.5D, 0.7D);
                }
            }
        });
        cues.cue("mend_spark", 10, (CueKit k) -> {
            if (k.at(9)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.9D);
            }
        });
        cues.cue("pact_band", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.chain.place", 0.6D, 0.9D);
            }
        });
        cues.cue("polish_glint", 14, (CueKit k) -> {
            if (k.at(9)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.7D);
            }
        });
        cues.cue("rewind", 20, (CueKit k) -> {
            if (k.every(5)) {
                k.sound("minecraft:block.note_block.hat", 0.4D, 1.8D - k.progress() * 0.6D);
            }
        });
        cues.cue("whetstone", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.grindstone.use", 0.35D, 1.6D);
            }
        });
        cues.cue("potion_run", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.empty", 0.5D, 1.3D);
            }
            if (k.at(13)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.6D);
            }
        });
        cues.cue("pick_point", 6, (CueKit k) -> {
            Vec3 hit = k.at(0.0D, 0.0D, 0.0D);
            Vec3 into = k.vector("direction", k.look());
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), hit, into.multiply(-1.0D), 25.0D, 8, 0.15D, 0.35D);
                k.sound("minecraft:entity.player.attack.crit", 0.6D, 0.7D);
            }
            if (k.during(1, 4)) {
                Vec3 right = CueKit.side(into);
                for (int spoke = 0; spoke < 4; spoke++) {
                    double angle = Math.toRadians(spoke * 90.0D + 20.0D);
                    Vec3 out = right.multiply(Math.cos(angle)).add(0.0D, Math.sin(angle), 0.0D);
                    k.point(k.dust(STONE, 0.5F), hit.add(out.multiply(0.08D * k.age())), Vec3.ZERO);
                }
            }
            if (k.at(2)) {
                k.sound("minecraft:item.shield.break", 0.3D, 1.6D);
            }
        });
        cues.cue("hafted_cleave", 9, (CueKit k) -> {
            Vec3 facing = CueKit.flat(k.vector("direction", k.look()));
            double swing = TradeArt.eased(k);
            TradeArt.cleave(k, 0, k.at(0.0D, 0.9D, 0.0D), facing, 1.1D + swing * 0.5D, (swing - 0.5D) * 0.9D,
                    Looks.strength(k, 2.0D, 4.0D), 0xE6E2DA);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.4D);
            }
        });
        cues.cue("tear_swap", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.ender_chest.open", 0.5D, 1.4D);
            }
            if (k.at(10)) {
                k.sound("minecraft:entity.enderman.teleport", 0.35D, 1.7D);
            }
        });
    }

    /** Effects at blocks being mined or broken. */
    private static void mining(CueSet cues) {
        cues.cue("fracture", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.deplete", 0.5D, 1.3D);
            }
        });
        cues.cue("deepslate_dust", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.block(Id.minecraft("deepslate")), k.anchor(), k.heading().multiply(-0.04).add(0, 0.04, 0));
            }
        });
        cues.cue("soft_crumbs", 10, (CueKit k) -> {
        });
        cues.cue("shroom_motes", 24, (CueKit k) -> {
        });
        cues.cue("blaze_drip", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.blaze.shoot", 0.25D, 1.6D);
            }
        });
        cues.cue("book_glint", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound(k.flag("silk") ? "minecraft:block.wool.place" : "minecraft:entity.experience_orb.pickup", 0.4D, 1.5D);
            }
        });
        cues.cue("regrow", 16, (CueKit k) -> {
            if (k.at(10)) {
                k.sound("minecraft:block.amethyst_bud.place", 0.6D, 1.2D);
            }
        });
        cues.cue("globe_pop", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.skeleton.ambient", 0.5D, 1.6D);
            }
            if (k.at(3) || k.at(6)) {
                k.sound("minecraft:block.bone_block.hit", 0.4D, 1.4D + k.age() * 0.05D);
            }
        });
        cues.cue("muffle", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.wool.place", 0.5D, 0.6D);
            }
        });
        cues.cue("sieve_puff", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.sand.break", 0.6D, 1.4D);
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.item.pickup", 0.4D, 1.6D);
            }
        });
        cues.cue("trophy_burst", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.chain.break", 0.6D, 0.8D);
            }
        });
        cues.cue("charge_fuse", 6, (CueKit k) -> {
            double rise = k.number("rise", 0.3D);
            Vec3 fuse = k.at(0.0D, rise, 0.0D);
            if (k.at(0)) {
                k.cone(k.brush("adapt:forge_spark", "minecraft:small_flame"), fuse, Vec3.UP, 60.0D, 4, 0.06D, 0.14D);
                k.sound("minecraft:block.lever.click", 0.45D, k.number("pitch", 1.0D));
            }
            if (k.at(1)) {
                k.point(k.brush("adapt:ember", "minecraft:flame"), fuse, new Vec3(0.0D, 0.01D, 0.0D));
            }
            if (k.at(2)) {
                k.point(k.brush("minecraft:smoke"), fuse.add(0.0D, 0.15D, 0.0D), new Vec3(k.gauss(0.005D), 0.03D, k.gauss(0.005D)));
            }
        });
        cues.cue("dry_hold", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bucket.fill", 0.6D, 0.7D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.bubble_column.upwards_inside", 0.35D, 1.4D);
            }
        });
        cues.cue("dry_release", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bucket.empty", 0.7D, 0.75D);
            }
            if (k.at(5)) {
                k.scatter(k.brush("minecraft:splash"), k.anchor(), 8, 0.35D, 0.05D);
                k.sound("minecraft:entity.generic.splash", 0.4D, 1.2D);
            }
        });
    }

    /** Stone on the body: plates, dust and flakes. */
    private static void bodies(CueSet cues) {
        cues.cue("stone_dust_arms", 60, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_iron", 0.5D, 1.3D);
            }
        });
        cues.cue("knuckle_burst", 8, (CueKit k) -> {
            Vec3 into = k.vector("direction", k.look());
            if (k.at(0)) {
                k.cone(k.block(Id.minecraft("stone")), k.anchor(), into, 30.0D, 12, 0.15D, 0.35D);
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), into, 40.0D, 6, 0.1D, 0.25D);
                k.sound("minecraft:block.stone.break", 0.7D, 0.8D);
            }
            TradeArt.fracture(k, 0, k.anchor().subtract(into.multiply(0.02D)), into.multiply(-1.0D), 0.35D + TradeArt.eased(k) * 0.3D,
                    Shells.ease((k.lifetime() - k.age()) / 4.0D));
        });
        cues.cue("plates_shatter", 12, (CueKit k) -> {
            TradeArt.chips(k, 0, k.at(0.0D, 0.7D, 0.0D), Id.minecraft("stone"), 8, 0.07D, 0.12D, k.age(), 12);
            if (k.at(0)) {
                k.sound("minecraft:block.glass.break", 0.5D, 0.7D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.stone.break", 0.6D, 1.1D);
            }
        });
        cues.cue("stone_flakes", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.hit", 0.5D, 1.3D);
            }
        });
        cues.cue("shield_dust", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.hit", 0.7D, 0.7D);
            }
        });
        cues.cue("quake_brace", 20, (CueKit k) -> {
            if (k.age() <= 12) {
                double share = Shells.ease((k.age() + 1.0D) / 13.0D);
                TradeArt.heave(k, 0, k.anchor(), 0.4D + share * 0.8D, 0.45D, 0.18D * Math.sin(share * Math.PI),
                        Shells.ease((13.0D - k.age()) / 4.0D), Id.minecraft("stone"));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.deepslate.place", 0.7D, 0.7D);
            }
        });
    }

    /** Lines from one thing to another: threads, motes and arcs. */
    private static void links(CueSet cues) {
        cues.cue("blood_thread", 12, (CueKit k) -> {
            if (k.at(8)) {
                k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.3D, 1.6D);
            }
        });
        cues.cue("mote", 12, (CueKit k) -> {
        });
        cues.cue("heal_thread", 14, (CueKit k) -> {
            if (k.at(10)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.8D);
            }
        });
        cues.cue("mend_arc", 10, (CueKit k) -> {
            if (k.at(9)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.7D);
            }
        });
        cues.cue("slot_hop", 10, (CueKit k) -> {
            if (k.at(9)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.5D);
            }
        });
        cues.cue("orb_streak", 8, (CueKit k) -> {
        });
        cues.cue("ingot_patch", 14, (CueKit k) -> {
            if (k.at(8)) {
                k.sound("minecraft:block.anvil.use", 0.4D, 1.6D);
            }
            if (k.at(11)) {
                k.sound("minecraft:block.anvil.land", 0.2D, 2.0D);
            }
        });
        cues.cue("block_merge", 14, (CueKit k) -> {
            if (k.at(9)) {
                k.sound("minecraft:block.anvil.use", 0.3D, 1.6D);
            }
        });
        cues.cue("rock_trail", 60, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-0.4D);
            k.point(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), back.add(k.gauss(0.02D), -0.02D, k.gauss(0.02D)));
            if (k.every(3)) {
                k.point(k.dust(STONE, 0.5F), k.anchor(), Vec3.ZERO);
            }
        });
    }

    /** Things that happen to whole blocks. */
    private static void blocks(CueSet cues) {
        cues.cue("bark_chips", 12, (CueKit k) -> {
            Id log = k.id("block", Id.minecraft("oak_log"));
            Vec3 out = k.vector("direction", k.look()).multiply(-1.0D);
            Vec3 face = k.anchor().add(out.multiply(0.5D));
            if (k.at(0) || k.at(3) || k.at(6)) {
                k.cone(k.block(log), face, out, 35.0D, 4, 0.08D, 0.18D);
                k.cone(k.brush("adapt:woodchip", "minecraft:crit"), face, out.add(0.0D, 0.5D, 0.0D), 30.0D, 2, 0.1D, 0.2D);
                k.sound("minecraft:item.axe.strip", 0.45D, 1.3D + k.age() * 0.05D);
            }
            if (k.at(9)) {
                k.point(k.brush("adapt:sawdust", "minecraft:poof"), face, out.multiply(0.1D).add(0.0D, 0.1D, 0.0D));
            }
        });
        cues.cue("chip_mend", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.iron_golem.repair", 0.6D, 1.4D);
            }
        });
        cues.cue("piglin_nod", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.piglin.admiring_item", 0.4D, 1.2D);
            }
        });
    }

    /** The skill's own abilities: smelting, veins, chisels, bores, blasts and the sonar. */
    private static void core(CueSet cues) {
        cues.cue("autosmelt", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.lava.pop", 0.8D, 1.0D);
            }
            if (k.during(2, 10) && k.every(2)) {
                double glow = 1.0D - (k.age() - 2) / 8.0D;
                k.point(k.dust(new Rgb(255, (int) (110 + 120 * (1.0D - glow)), 40), 0.9F), k.at(0.0D, -0.1D - 0.03D * k.age(), 0.0D),
                        new Vec3(0.0D, -0.04D, 0.0D));
            }
            if (k.at(13)) {
                k.sound("adapt:pickaxe.quench", 0.6D, 1.2D);
            }
        });
        cues.cue("vein", 14, (CueKit k) -> {
            int count = Math.max(1, k.integer("count", 4));
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_cluster.break", 0.6D, 1.2D);
            }
            if (k.age() >= 1) {
                double reach = Math.min(2.5D, 0.6D + count * 0.12D);
                double share = Shells.ease(k.age() / 11.0D);
                TradeArt.bezel(k, 0, k.at(0.0D, -0.45D, 0.0D), 0.3D + reach * share, k.age() * 0.03D,
                        Math.min(Shells.ease(k.age() / 2.0D), Shells.ease((14.0D - k.age()) / 5.0D)), VEIN_GOLD);
            }
            if (k.at(7)) {
                k.sound("minecraft:block.deepslate.break", 0.5D, 0.9D);
            }
        });
        cues.cue("chisel", 10, (CueKit k) -> {
            if (k.at(0)) {
                Vec3 toward = k.vector("toward", k.anchor().add(0.0D, 1.0D, 0.0D)).subtract(k.anchor());
                Vec3 out = toward.lengthSquared() > 1.0E-6D ? toward.normalize() : Vec3.UP;
                Vec3 face = k.anchor().add(out.multiply(0.5D));
                k.cone(k.block(k.id("block", Id.minecraft("iron_ore"))), face, out, 25.0D, 5, 0.12D, 0.25D);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), face, out, 40.0D, 3, 0.15D, 0.3D);
                k.sound("minecraft:block.metal.hit", 0.6D, 1.4D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.stone.hit", 0.6D, 1.4D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.deepslate.place", 0.4D, 1.6D);
            }
        });
        cues.cue("bore", 12, (CueKit k) -> {
            Vec3 axis = k.vector("direction", k.look());
            Vec3 face = k.anchor().subtract(axis.multiply(0.5D));
            TradeArt.fracture(k, 0, face, axis.multiply(-1.0D), 0.5D + 0.6D * Shells.ease((k.age() + 1.0D) / 4.0D),
                    Shells.ease((12.0D - k.age()) / 5.0D));
            TradeArt.chipsOut(k, 1, face, axis.multiply(-1.0D), Id.minecraft("stone"), 5, 0.12D, k.age(), 12);
            if (k.at(0)) {
                k.sound("minecraft:block.stone.break", 0.7D, 0.7D);
            }
            if (k.at(4)) {
                k.scatter(k.dust(STONE, 1.2F), k.anchor().add(axis.multiply(1.2D)), 6, 0.4D, 0.01D);
            }
        });
        cues.cue("blast", 16, (CueKit k) -> {
            double radius = k.number("radius", 4.0D);
            Id block = k.id("block", Id.minecraft("stone"));
            if (k.at(0)) {
                k.point(k.brush("minecraft:explosion"), k.anchor(), Vec3.ZERO);
                k.cone(k.block(block), k.anchor(), Vec3.UP, 80.0D, 12, 0.2D, 0.35D);
                k.sound("minecraft:entity.generic.explode", 0.8D, 1.3D);
            }
            double share = TradeArt.eased(k);
            TradeArt.heave(k, 0, k.at(0.0D, -0.5D, 0.0D), 0.6D + share * (radius - 0.6D), 0.6D, 0.35D * Math.sin(share * Math.PI),
                    Looks.strength(k, 2.0D, 5.0D), block);
            TradeArt.fracture(k, 1, k.at(0.0D, -0.5D, 0.0D), radius * 0.6D * Shells.ease((k.age() + 1.0D) / 4.0D),
                    Shells.ease((16.0D - k.age()) / 6.0D));
        });
        cues.cue("quench_strike", 12, (CueKit k) -> {
            Looks.wave(k, 0, k.anchor(), 0.1D, 0.7D, 0, 6, 3, 0xF0F0F0);
            Looks.wave(k, 1, k.at(0.0D, -0.45D, 0.0D), 0.05D, 0.45D, 3, 9, 3, 0xFF7A1E);
            if (k.at(0)) {
                k.sound("adapt:pickaxe.quench", 0.7D, 1.0D);
            }
            if (k.during(1, 9) && k.every(2)) {
                k.point(k.brush("minecraft:smoke"), k.at(k.gauss(0.15D), 0.1D, k.gauss(0.15D)), new Vec3(0.0D, 0.06D + 0.01D * k.age(), 0.0D));
            }
        });
        cues.cue("rockslide", 1, (CueKit k) -> {
            if (k.random().nextInt(6) == 0) {
                k.sound("minecraft:block.gravel.break", 0.4D, 0.8D);
            }
        });
        cues.cue("shield_prop", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.6D, 0.9D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.gravel.break", 0.5D, 1.1D);
            }
        });
        cues.cue("sonar", 24, (CueKit k) -> {
            double radius = k.number("radius", 8.0D);
            double ring = 0.3D + (radius - 0.3D) * Shells.ease((k.age() + 1.0D) / 17.0D);
            if (k.age() <= 22) {
                double strength = Math.min(Shells.ease((k.age() + 1.0D) / 3.0D), Shells.ease((22.0D - k.age()) / 8.0D));
                Looks.wave(k, 0, k.anchor(), ring, 0.7D, strength, SONAR_GLOW);
            }
            if (k.at(0) || k.at(8) || k.at(16)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.0D + k.age() * 0.04D);
            }
        });
        cues.cue("spawner_lift", 20, (CueKit k) -> {
            double rise = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 17.0D));
            TradeArt.crown(k, 0, k.at(0.0D, -0.5D + rise * 1.2D, 0.0D), 0.6D - 0.2D * rise, 0.45D, k.age() * 0.05D,
                    Looks.strength(k, 3.0D, 4.0D), TradeArt.SOUL);
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.charge", 0.6D, 1.2D);
            }
            if (k.at(17)) {
                k.scatter(k.brush("adapt:soul_wisp", "minecraft:soul"), k.at(0.0D, 1.0D, 0.0D), 2, 0.2D, 0.02D);
                k.sound("minecraft:block.beacon.activate", 0.5D, 1.5D);
            }
        });
        cues.cue("stone_crumble", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.block(Id.minecraft("stone")), k.anchor(), Vec3.UP, 70.0D, 8, 0.05D, 0.15D);
                k.sound("minecraft:block.stone.break", 0.7D, 0.9D);
            }
            if (k.every(2)) {
                k.point(k.dust(STONE, 0.9F), k.at(k.gauss(0.3D), -0.3D, k.gauss(0.3D)), new Vec3(0.0D, -0.05D, 0.0D));
            }
        });
        cues.cue("stone_listener", 16, (CueKit k) -> {
            double radius = k.number("radius", 6.0D);
            if (k.at(0)) {
                k.sound("minecraft:block.sculk_sensor.clicking", 0.6D, 1.2D);
            }
            TradeArt.bezel(k, 0, k.at(0.0D, 0.06D, 0.0D), 0.3D + (radius - 0.3D) * TradeArt.eased(k), k.age() * 0.02D,
                    Looks.strength(k, 2.0D, 6.0D), SCULK.packed());
        });
        cues.cue("tunnel_builder", 20, (CueKit k) -> {
            Vec3 axis = k.vector("direction", k.look());
            for (int ring = 0; ring < 3; ring++) {
                int start = ring * 4;
                if (k.age() >= start) {
                    Vec3 center = k.anchor().add(axis.multiply(ring * 0.8D));
                    double set = Shells.ease((k.age() - start + 1.0D) / 4.0D);
                    double strength = Math.min(set, Shells.ease((20.0D - k.age()) / 6.0D));
                    TradeArt.blueprint(k, ring, center, axis, 1.5D - set * 0.3D, strength, TUNNEL_GREY);
                }
                if (k.at(start)) {
                    k.sound("minecraft:block.stone.place", 0.5D, 0.9D + ring * 0.1D);
                }
            }
            if (k.flag("torch") && k.at(13)) {
                Vec3 wall = k.anchor().add(CueKit.side(axis).multiply(1.2D)).add(0.0D, 0.6D, 0.0D);
                k.cone(k.brush("adapt:ember", "minecraft:flame"), wall, Vec3.UP, 30.0D, 5, 0.03D, 0.08D);
                k.point(k.brush("minecraft:small_flame"), wall, Vec3.ZERO);
                k.sound("minecraft:block.wood.place", 0.5D, 1.2D);
            }
        });
    }
}
