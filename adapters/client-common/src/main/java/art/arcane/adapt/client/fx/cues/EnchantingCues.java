package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Enchanting's coded cues. Work done inside a menu, binds applied at the player's eyes and passive charging play sound
 * only; particles are kept for what happens out in the world.
 */
public final class EnchantingCues {
    private static final Rgb VIOLET = new Rgb(122, 59, 181);
    private static final Rgb BLOOD = new Rgb(150, 0, 10);
    private static final Rgb STEEP = new Rgb(138, 79, 160);
    private static final Rgb GLYPH_BLUE = new Rgb(120, 160, 255);
    private static final Id GLYPH = Id.adapt("glyph");
    private static final Id ENCHANT = Id.minecraft("enchant");

    private EnchantingCues() {
    }

    public static void register(CueSet cues) {
        tableCues(cues);
        bookCues(cues);
        gearCues(cues);
        combatCues(cues);
        worldCues(cues);
        pairCues(cues);
        EnchantingHitCues.register(cues);
    }

    private static void tableCues(CueSet cues) {
        cues.cue("reroll", 8, (CueKit k) -> {
            Vec3 book = k.at(0.0D, 0.75D, 0.0D);
            CueKit.Brush feed = brush(k, k.id("feed", null), "minecraft:enchant");
            if (k.during(0, 2)) {
                for (int side = 0; side < 2; side++) {
                    Vec3 from = k.at(0.0D, 1.1D, 0.0D).add(CueKit.turn(new Vec3(0.8D, 0.0D, 0.0D), side * 180.0D + k.age() * 20.0D));
                    k.point(feed, from.add(k.gauss(0.05D), 0.0D, k.gauss(0.05D)), book.subtract(from).multiply(0.18D));
                }
            }
            if (k.during(3, 5)) {
                for (int arm = 0; arm < 2; arm++) {
                    Vec3 spoke = CueKit.turn(new Vec3(0.35D, 0.0D, 0.0D), arm * 180.0D + (k.age() - 3) * 36.0D);
                    k.point(rune(k), book.add(spoke), CueKit.turn(spoke, 90.0D).multiply(0.15D));
                }
            }
            if (k.at(6)) {
                k.ring(glint(k), book, 0.3D, 4, 0.05D, 0.02D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.7D, 1.2D);
            }
            if (k.at(3)) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 0.6D);
            }
            if (k.at(6)) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 1.4D);
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.2D);
            }
        });
        cues.cue("attune", 8, (CueKit k) -> {
            CueKit.Brush stream = tinted(brush(k, k.id("p", null), "minecraft:enchant"), k.color("tint", null));
            streams(k, stream, 0.5D, 6);
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.5D);
            }
        });
        cues.cue("glyph_stream", 8, (CueKit k) -> {
            CueKit.Brush stream = tinted(brush(k, k.id("p", null), "minecraft:enchant"), k.color("tint", null));
            streams(k, stream, 0.5D, 6);
        });
        cues.cue("attune_commit", 9, (CueKit k) -> {
        });
        cues.cue("lapis_pop", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 0.9D);
                k.sound("minecraft:block.amethyst_cluster.break", 0.4D, 1.4D);
            }
        });
        cues.cue("xp_swirl", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.8D);
            }
        });
        cues.cue("blood_offer", 8, (CueKit k) -> {
            Vec3 table = k.at(0.0D, 0.6D, 0.0D);
            Vec3 player = k.entity("from");
            Vec3 heart = player == null ? k.at(0.0D, 1.8D, 0.0D) : player.add(0.0D, 1.2D, 0.0D);
            if (k.at(2)) {
                k.cone(k.brush("adapt:blood_mote", "minecraft:crimson_spore").tint(BLOOD), table, Vec3.UP, 25.0D,
                        Math.max(1, k.integer("levels", 3) / 2), 0.12D, 0.25D);
                k.sound("minecraft:entity.experience_orb.pickup", 0.6D, 0.9D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.5D, 0.8D);
                k.sound(Id.minecraft("entity.player.hurt"), heart, 0.4D, 0.7D);
            }
        });
        cues.cue("ruin_offer", 8, (CueKit k) -> {
            if (k.at(4)) {
                k.disc(glyph(k).tint(new Rgb(214, 170, 90)), k.at(0.0D, 0.75D, 0.0D), Vec3.UP, 0.4D, 6, 0.05D, 0.04D);
                k.sound("minecraft:block.enchantment_table.use", 0.5D, 0.7D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.suspicious_sand.break", 0.6D, 0.9D);
            }
        });
    }

    private static void bookCues(CueSet cues) {
        cues.cue("quick_enchant", 6, (CueKit k) -> {
            if (k.flag("rejected")) {
                if (k.at(0)) {
                    k.sound("minecraft:block.note_block.bass", 0.5D, 0.6D);
                }
                return;
            }
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.7D, 1.5D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.7D, 1.9D);
                k.sound("minecraft:block.enchantment_table.use", 0.3D, 1.8D);
            }
        });
        cues.cue("page_settle", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 1.4D);
            }
        });
        cues.cue("echo_flare", 7, (CueKit k) -> {
            Vec3 book = k.at(0.0D, 1.1D, 0.0D);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.levelup", 0.5D, 1.6D);
            }
            if (k.during(1, 3) && k.every(2)) {
                k.ring(glyph(k), book.add(0.0D, (k.age() - 1) * 0.05D, 0.0D), 0.3D + (k.age() - 1) * 0.2D, 6, 0.12D, 0.02D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.amethyst_cluster.break", 0.6D, 1.3D);
            }
        });
        cues.cue("echo_charge", 4, (CueKit k) -> {
        });
        cues.cue("aged_tick", 6, (CueKit k) -> {
        });
        cues.cue("page_flare", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 1.4D);
            }
            if (k.at(1)) {
                k.sound("minecraft:item.shield.block", 0.3D, 1.6D);
            }
        });
        cues.cue("rebind", 7, (CueKit k) -> {
            Vec3 book = k.anchor();
            int books = Math.max(1, k.integer("books", 3));
            int lost = k.integer("lost", 0);
            if (k.at(2)) {
                for (int index = 0; index < books; index++) {
                    double yaw = -80.0D + 160.0D * (books == 1 ? 0.5D : (double) index / (books - 1));
                    Vec3 out = CueKit.turn(new Vec3(0.0D, 0.0D, 0.22D), yaw);
                    k.point(glyph(k), book, out.add(0.0D, 0.12D, 0.0D));
                }
                if (lost > 0) {
                    k.cone(k.brush("adapt:ember", "minecraft:flame"), book, Vec3.UP, 40.0D, lost, 0.04D, 0.1D);
                }
                k.sound("minecraft:block.enchantment_table.use", 0.6D, 1.4D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 1.2D);
            }
            if (k.at(5)) {
                k.sound("minecraft:item.book.put", 0.7D, 1.1D);
            }
        });
        cues.cue("feed", 5, (CueKit k) -> {
            Vec3 from = k.at(k.number("x0", 0.0D), k.number("y0", 0.0D), k.number("z0", 0.0D));
            Vec3 to = k.at(k.number("x3", 0.0D), k.number("y3", 0.0D), k.number("z3", 0.0D));
            CueKit.Brush stream = tinted(brush(k, k.id("p", null), "minecraft:enchant"), k.color("tint", null));
            if (k.during(0, 2)) {
                travel(k, stream, from, to, k.age() / 3.0D, 1, 0.03D, 0.35D, 4 - k.age());
            }
            if (k.at(3)) {
                k.sound(Id.minecraft("block.amethyst_block.chime"), to, 0.25D, 1.6D);
            }
        });
        cues.cue("hand_work", 4, (CueKit k) -> {
        });
    }

    private static void gearCues(CueSet cues) {
        cues.cue("grind_gather", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.grindstone.use", 0.6D, 1.15D);
            }
            if (k.at(4)) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 1.3D);
            }
        });
        cues.cue("shard_gather", 5, (CueKit k) -> {
            Vec3 at = k.anchor();
            if (k.at(0)) {
                k.sound("minecraft:entity.item.break", 0.8D, 1.0D);
            }
            if (k.during(1, 2)) {
                double radius = 0.8D - (k.age() - 1) * 0.3D;
                k.ring(glyph(k), at.add(0.0D, 0.15D + (k.age() - 1) * 0.12D, 0.0D), radius, 4, -0.07D, 0.01D);
            }
            if (k.at(3)) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 1.2D);
            }
        });
        cues.cue("shatter", 6, (CueKit k) -> {
            if (k.at(0)) {
                Vec3 slot = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
                k.sound(Id.minecraft("entity.item.break"), slot, 0.8D, 0.9D);
                k.sound(Id.minecraft("block.anvil.land"), slot, 0.25D, 1.6D);
            }
        });
        cues.cue("infusion", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.use", 0.5D, 1.3D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.7D, 1.6D);
            }
        });
        cues.cue("runed_reforge", 9, (CueKit k) -> {
            if (k.at(5)) {
                k.ring(rune(k), k.anchor(), 0.35D, 10, 0.1D, 0.0D);
                k.sound("minecraft:block.smithing_table.use", 0.5D, 1.5D);
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.3D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.7D, 1.4D);
            }
        });
        cues.cue("glyph_burn", 6, (CueKit k) -> {
            Vec3 item = k.anchor();
            Rgb tint = k.color("tint", VIOLET);
            int count = Math.max(1, k.integer("count", 3));
            if (k.at(2)) {
                k.cone(k.brush("adapt:ember", "minecraft:flame").tint(tint), item.add(0.0D, 0.2D, 0.0D), Vec3.UP, 25.0D,
                        Math.max(1, count / 2), 0.04D, 0.1D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.3D, 0.6D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.fire.extinguish", 0.5D, 1.5D);
            }
        });
        cues.cue("soulforged_shed", 5, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.4D, 0.7D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.fire.extinguish", 0.5D, 1.2D);
            }
        });
        cues.cue("soulforged_awake", 5, (CueKit k) -> {
            if (k.during(0, 3)) {
                double y = -0.9D + k.age() * 0.4D;
                k.ring(rune(k), k.at(0.0D, y, 0.0D), 0.5D, 10, 0.0D, 0.03D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.power_select", 0.4D, 1.6D);
            }
        });
        cues.cue("chain_shimmer", 1, (CueKit k) -> {
        });
        cues.cue("soul_mark", 10, (CueKit k) -> {
            Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
            if (k.during(0, 5)) {
                for (int link = 0; link < 6; link++) {
                    Vec3 spoke = CueKit.turn(new Vec3(0.6D - k.age() * 0.06D, 0.0D, 0.0D), link * 60.0D + k.age() * 18.0D);
                    k.point(rune(k), chest.add(spoke), CueKit.turn(spoke, 90.0D).multiply(0.1D));
                }
            }
            if (k.at(6)) {
                k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.5D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 0.9D);
                k.sound("minecraft:block.chain.place", 0.6D, 1.2D);
            }
        });
        cues.cue("soul_saved", 7, (CueKit k) -> {
            CueKit.Brush wisp = k.brush("adapt:soul_wisp", "minecraft:soul");
            if (k.during(0, 3)) {
                k.spiral(wisp, k.anchor(), Vec3.UP, 0.8D - k.age() * 0.2D, 1.7D, 1.5D, 3, k.age() * 60.0D, 0.0D, -0.04D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.beacon.activate", 0.4D, 1.4D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.chain.break", 0.6D, 1.3D);
            }
        });
    }

    private static void combatCues(CueSet cues) {
        cues.cue("thorn_burst", 5, (CueKit k) -> {
            Vec3 core = k.anchor();
            CueKit.Brush spike = tinted(brush(k, k.id("p", null), "minecraft:crit"), k.color("tint", null));
            if (k.at(0)) {
                k.sphere(spike, core, 0.3D, Math.max(2, k.integer("count", 8) / 2), 0.3D, false);
                k.sound("minecraft:enchant.thorns.hit", 0.8D, 1.1D);
            }
            int fog = k.integer("fogCount", 0);
            if (fog > 0 && k.at(2)) {
                k.scatter(brush(k, k.id("fog", null), "minecraft:smoke"), core.add(0.0D, 0.6D, 0.0D), Math.max(1, fog / 3), 0.2D, 0.01D);
            }
        });
        cues.cue("gear_glyphs", 6, (CueKit k) -> {
            Rgb tint = k.color("tint", GLYPH_BLUE);
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.2D);
            }
        });
        cues.cue("siphon", 6, (CueKit k) -> {
            Vec3 corpse = k.anchor();
            Vec3 killer = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            int book = k.integer("book", 0);
            if (k.at(0)) {
                k.spiral(glyph(k), corpse, Vec3.UP, 0.5D, 1.2D, 1.0D, Math.max(2, k.integer("glyphs", 6) / 2), 0.0D, 0.08D, 0.0D);
            }
            if (k.during(1, 3)) {
                travel(k, glyph(k), corpse.add(0.0D, 1.0D, 0.0D), killer, (k.age() - 1) / 3.0D, 1, 0.06D, 0.5D, 5 - k.age());
            }
            if (book > 0 && k.at(3)) {
                k.cone(glint(k), corpse.add(0.0D, 0.7D, 0.0D), Vec3.UP, 40.0D, book, 0.04D, 0.1D);
            }
            if (k.at(4)) {
                k.sound(Id.minecraft("entity.experience_orb.pickup"), killer, 0.6D, 1.5D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.3D);
            }
        });
        cues.cue("siphon_book", 5, (CueKit k) -> {
            if (k.during(0, 2)) {
                k.spiral(glyph(k), k.at(0.0D, -0.5D, 0.0D), Vec3.UP, 0.6D - k.age() * 0.15D, 1.4D, 1.0D, 6, k.age() * 90.0D,
                        0.0D, -0.06D);
            }
            if (k.at(3)) {
                k.cone(glint(k), k.at(0.0D, 0.2D, 0.0D), Vec3.UP, 30.0D, 3, 0.04D, 0.1D);
                k.sound("minecraft:item.book.page_turn", 0.8D, 1.2D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.4D);
            }
        });
        cues.cue("hex_lift", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.5D, 0.7D);
            }
            if (k.at(4)) {
                k.sound("minecraft:entity.elder_guardian.curse", 0.15D, 1.8D);
            }
        });
        cues.cue("hex_strike", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(glyph(k).tint(VIOLET), k.anchor(), 0.25D, 12, 0.18D, 0.02D);
                k.scatter(k.brush("adapt:umbra_wisp", "minecraft:squid_ink"), k.anchor(), 5, 0.2D, 0.02D);
                k.sound("minecraft:entity.evoker.cast_spell", 0.3D, 1.6D);
            }
        });
    }

    private static void worldCues(CueSet cues) {
        cues.cue("feather_land", 5, (CueKit k) -> {
            if (k.flag("jump")) {
                return;
            }
            if (k.at(0)) {
                k.ring(brush(k, k.id("p", null), "minecraft:cloud"), k.at(0.0D, 0.05D, 0.0D), 0.3D, 5, 0.15D, 0.0D);
                k.sound("minecraft:block.wool.fall", 0.7D, 1.3D);
                k.sound("minecraft:block.powder_snow.fall", 0.4D, 1.4D);
            }
        });
        cues.cue("rune_pulse", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bone_meal.use", 0.4D, 1.2D);
            }
        });
        cues.cue("rune_stage", 7, (CueKit k) -> {
            if (k.at(5) && k.flag("ripe")) {
                k.ring(k.brush("adapt:pollen", "minecraft:happy_villager"), k.at(0.0D, 0.9D, 0.0D), 0.3D, 6, 0.04D, 0.02D);
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.6D);
            }
        });
        cues.cue("soul_rift", 7, (CueKit k) -> {
            CueKit.Brush rift = k.brush("adapt:pocket_rift", "minecraft:portal");
            Vec3 mouth = k.anchor();
            double radius = k.age() <= 1 ? 0.25D + k.age() * 0.3D : k.age() >= 5 ? Math.max(0.05D, 0.55D - (k.age() - 4) * 0.25D) : 0.55D;
            if (k.every(2)) {
                k.disc(rift, mouth, Vec3.UP, radius, 5, -0.02D, 0.0D);
            }
            if (k.at(2)) {
                for (int item = 0; item < Math.max(1, k.integer("items", 1)); item++) {
                    k.point(glint(k), mouth.add(k.gauss(0.1D), 0.7D, k.gauss(0.1D)), new Vec3(0.0D, -0.2D, 0.0D));
                }
            }
            if (k.at(5)) {
                k.sound("minecraft:block.respawn_anchor.deplete", 0.4D, 1.5D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.2D);
            }
        });
        cues.cue("spring_dash", 5, (CueKit k) -> {
            if (k.at(0)) {
                Vec3 back = k.heading().multiply(-1.0D);
                k.cone(k.brush("adapt:gust", "minecraft:cloud"), k.at(0.0D, 0.6D, 0.0D), back, 30.0D, 4, 0.12D, 0.2D);
                k.sound("minecraft:entity.wind_charge.wind_burst", 0.6D, 1.4D);
                k.sound("minecraft:block.grindstone.use", 0.3D, 1.8D);
            }
        });
        cues.cue("spring_bank", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.grindstone.use", 0.5D, 1.6D);
                k.sound("minecraft:entity.wind_charge.wind_burst", 0.4D, 1.6D);
            }
        });
        cues.cue("spring_pips", 1, (CueKit k) -> {
        });
        cues.cue("glyph_trail", 1, (CueKit k) -> {
            if (!k.every(3)) {
                return;
            }
            Vec3 axis = k.motion().lengthSquared() > 1.0E-6D ? k.motion().normalize() : Vec3.UP;
            Vec3 side = CueKit.side(axis).multiply(0.12D);
            Vec3 twisted = side.multiply(Math.cos(k.age() * 0.9D)).add(axis.cross(side).multiply(Math.sin(k.age() * 0.9D)));
            k.point(glyph(k).tint(k.color("tint", GLYPH_BLUE)), k.anchor().add(twisted), k.motion().multiply(-0.15D));
        });
        cues.cue("orb_glow", 1, (CueKit k) -> {
        });
        cues.cue("orb_bank", 5, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(glint(k), k.at(0.0D, -0.6D, 0.0D).add(k.heading().multiply(0.6D)), 0.25D, 5, 0.03D, 0.01D);
                k.sound("minecraft:entity.experience_orb.pickup", 0.4D, 1.3D);
            }
        });
    }

    private static void pairCues(CueSet cues) {
        cues.cue("golem_inscribe", 5, (CueKit k) -> {
            if (k.during(0, 2)) {
                k.spiral(glyph(k), k.at(0.0D, -0.8D, 0.0D), Vec3.UP, 0.55D, 1.4D, 1.5D, 6, k.age() * 90.0D, 0.0D, -0.04D);
            }
            if (k.at(3)) {
                k.ring(rune(k), k.anchor(), 0.45D, 12, -0.03D, 0.0D);
                k.sound("minecraft:entity.iron_golem.repair", 0.4D, 1.4D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.8D, 1.1D);
            }
        });
        cues.cue("lift_link", 5, (CueKit k) -> {
            if (k.at(0)) {
                k.line(rune(k), k.anchor(), k.at(0.0D, 2.0D, 0.0D), 8, new Vec3(0.0D, 0.08D, 0.0D));
                k.sound("minecraft:block.enchantment_table.use", 0.8D, 1.4D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.beacon.power_select", 0.3D, 1.8D);
            }
        });
        cues.cue("collar_bind", 5, (CueKit k) -> {
            if (k.at(3)) {
                k.ring(rune(k), k.anchor(), 0.4D, 14, 0.0D, 0.0D);
                k.sound("minecraft:block.chain.place", 0.5D, 1.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.8D, 1.4D);
            }
        });
        cues.cue("curse_sink", 5, (CueKit k) -> {
            if (k.during(0, 2)) {
                k.spiral(glyph(k).tint(VIOLET), k.at(0.0D, -0.9D, 0.0D), Vec3.UP, 0.6D - k.age() * 0.06D, 1.6D, 1.5D, 6,
                        k.age() * 90.0D, -0.02D, -0.03D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.elder_guardian.curse", 0.4D, 1.4D);
            }
        });
        cues.cue("steep_soak", 5, (CueKit k) -> {
            Vec3 item = k.anchor();
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.empty", 0.7D, 1.2D);
            }
            if (k.during(1, 2)) {
                k.ring(glyph(k).tint(STEEP), item.add(0.0D, 0.1D, 0.0D), 0.45D - k.age() * 0.12D, 8, -0.04D, 0.0D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.3D, 1.6D);
            }
        });
        cues.cue("ward_inscribe", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.8D, 0.9D);
                k.sound("minecraft:block.stone.place", 0.6D, 0.8D);
            }
        });
        cues.cue("seek_bind", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.lodestone_compass.lock", 0.8D, 1.2D);
            }
        });
        cues.cue("seek_pulse", 5, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.chime", 0.4D, 1.6D);
            }
        });
        cues.cue("shield_runes", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.8D, 1.2D);
            }
            if (k.at(2)) {
                k.sound("minecraft:item.shield.block", 0.3D, 1.4D);
            }
        });
        cues.cue("mace_weight", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.use", 0.6D, 1.4D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.anvil.land", 0.2D, 1.8D);
            }
        });
        cues.cue("seed_fortune", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.crop.plant", 0.8D, 1.3D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.7D);
            }
        });
        cues.cue("knuckle_ink", 7, (CueKit k) -> {
            if (k.at(1)) {
                k.sound("minecraft:entity.squid.squirt", 0.4D, 1.4D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 0.8D);
            }
        });
        cues.cue("sprint_stamp", 4, (CueKit k) -> {
            Vec3 table = k.at(0.0D, 0.55D, 0.0D);
            if (k.at(0)) {
                k.ring(k.brush("adapt:dustwave", "minecraft:cloud"), table, 0.2D, 10, 0.2D, 0.0D);
                k.sound("minecraft:block.anvil.land", 0.2D, 2.0D);
            }
            if (k.at(1)) {
                k.sound("minecraft:entity.horse.step", 0.6D, 1.4D);
            }
        });
        cues.cue("shadow_offer", 5, (CueKit k) -> {
            if (k.at(2)) {
                k.scatter(k.brush("adapt:umbra_wisp", "minecraft:smoke"), k.at(0.0D, 0.6D, 0.0D), 2, 0.1D, 0.01D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.4D, 0.6D);
            }
        });
        cues.cue("pearl_ink", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.8D, 1.1D);
            }
            if (k.at(1)) {
                k.sound("minecraft:entity.enderman.teleport", 0.2D, 1.8D);
            }
        });
        cues.cue("omni_bind", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.8D, 1.6D);
            }
        });
    }

    /** Glyphs leave each source offset and travel into the book over the table, arriving by tick {@code until}. */
    private static void streams(CueKit k, CueKit.Brush brush, double bookHeight, int until) {
        if (!k.during(0, until)) {
            return;
        }
        Vec3 book = k.at(0.0D, bookHeight, 0.0D);
        int count = Math.min(3, Math.max(0, k.integer("count", 3)));
        for (int index = 0; index < count; index++) {
            if (k.integer("n" + index, 0) <= 0) {
                continue;
            }
            Vec3 source = k.at(k.number("x" + index, 0.0D), k.number("y" + index, 0.0D), k.number("z" + index, 0.0D));
            double t = ((k.age() + index * 3) % (until + 1)) / (double) until;
            if (!k.every(2)) {
                continue;
            }
            travel(k, brush, source, book, t, 1, 0.03D, 0.6D, Math.max(1, until - k.age()));
        }
    }

    /**
     * A packet of {@code count} particles at {@code t} of the way from {@code from} to {@code to} on an arc {@code lift}
     * high, each moving on toward the target so it covers the rest over {@code ticksLeft} ticks.
     */
    private static void travel(CueKit k, CueKit.Brush brush, Vec3 from, Vec3 to, double t, int count, double spread,
                               double lift, int ticksLeft) {
        double clamped = Math.max(0.0D, Math.min(1.0D, t));
        Vec3 head = lerp(from, to, clamped).add(0.0D, Math.sin(clamped * Math.PI) * lift, 0.0D);
        Vec3 velocity = to.subtract(head).multiply(0.5D / Math.max(1, ticksLeft));
        for (int k2 = 0; k2 < k.count(count); k2++) {
            k.point(brush, head.add(k.gauss(spread), k.gauss(spread), k.gauss(spread)), velocity);
        }
    }

    private static Vec3 lerp(Vec3 from, Vec3 to, double t) {
        return from.add(to.subtract(from).multiply(t));
    }

    private static CueKit.Brush glyph(CueKit k) {
        return k.brush(GLYPH, ENCHANT);
    }

    private static CueKit.Brush rune(CueKit k) {
        return k.brush("adapt:rune_line", "minecraft:end_rod");
    }

    private static CueKit.Brush glint(CueKit k) {
        return k.brush("adapt:xp_glint", "minecraft:happy_villager");
    }

    private static CueKit.Brush brush(CueKit k, Id particle, String fallback) {
        return particle == null ? k.brush(fallback) : k.brush(particle, Id.parseAdapt(fallback));
    }

    private static CueKit.Brush tinted(CueKit.Brush brush, Rgb tint) {
        return tint == null ? brush : brush.tint(tint);
    }
}
