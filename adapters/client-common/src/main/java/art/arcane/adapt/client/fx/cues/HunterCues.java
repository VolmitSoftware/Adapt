package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Hunter's coded cues. */
public final class HunterCues {
    private static final Rgb BLOOD = new Rgb(154, 18, 24);
    private static final Rgb FOCUS = new Rgb(230, 70, 40);
    private static final Rgb GOLD = new Rgb(242, 193, 78);
    private static final Rgb SCENT = new Rgb(140, 190, 90);
    private static final double TAU = Math.PI * 2.0D;

    private HunterCues() {
    }

    public static void register(CueSet cues) {
        adaptations(cues);
        trophies(cues);
        pairs(cues);
        trails(cues);
        signatures(cues);
        HunterHitCues.register(cues);
    }

    private static void adaptations(CueSet cues) {
        cues.cue("adrenaline", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.knockback", 0.18, 0.72);
            }
        });
        cues.cue("adrenaline_pulse", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.warden.heartbeat", 0.6D, 1.3D);
                if (k.number("deep", 0.0D) > 0.0D) {
                    k.sound("minecraft:block.note_block.bass", k.number("deep", 0.0D), 0.5D);
                }
            }
        });
        cues.cue("regen", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.6D);
            }
        });
        cues.cue("veil", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.illusioner.mirror_move", 0.7D, 1.0D);
            }
        });
        cues.cue("jump_boost", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.rabbit.jump", 0.6D, 1.2D);
            }
        });
        cues.cue("luck", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.chime", 0.5D, 1.8D);
            }
        });
        cues.cue("speed_burst", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.breeze.wind_burst", 0.35D, 1.6D);
            }
        });
        cues.cue("strength", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.strong", 0.5D, 0.8D);
            }
        });
        cues.cue("resistance", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_iron", 0.5D, 1.2D);
            }
        });
        cues.cue("big_game", 2, (CueKit k) -> star(k, new Rgb(255, 242, 176), "minecraft:block.amethyst_block.hit", 1.8D));
        cues.cue("snare_snap", 12, (CueKit k) -> {
            Vec3 snare = k.vector("anchor", k.anchor());
            jaws(k, 0, snare, 0.45D, 0.45D, 1, 3);
            if (k.at(2)) {
                k.scatter(k.brush("adapt:rock_chip", "minecraft:crit"), snare.add(0.0D, 0.1D, 0.0D), 5, 0.1D, 0.12D);
                k.sound("minecraft:block.chain.place", 0.5D, 0.9D);
            }
            if (k.at(0)) {
                k.sound("adapt:hunter.snare_snap", 0.8D, 1.0D);
            }
        });
        cues.cue("frenzy", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.warden.heartbeat", 0.6D, 1.0D);
                k.sound("minecraft:entity.zoglin.attack", 0.3D, 1.6D);
            }
            if (k.at(4)) {
                k.sound("minecraft:entity.warden.heartbeat", 0.4D, 0.9D);
            }
        });
        cues.cue("focus_lock", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.pling", 0.4D, 1.9D);
            }
        });
        cues.cue("apex_kill", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.chain.break", 0.4D, 1.5D);
            }
        });
        cues.cue("drop_catch", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.item.pickup", 0.22, 1.55);
            }
        });
    }

    private static void trophies(CueSet cues) {
        cues.cue("trophy_pop", 4, (CueKit k) -> {
            pop(k, GOLD, k.brush("adapt:bark", "minecraft:totem_of_undying").tint(new Rgb(201, 164, 106)));
            sounds(k, "minecraft:entity.wolf.shake", 0.4D, 1.35D, "minecraft:block.amethyst_block.chime", 0.4D, 1.8D);
        });
        cues.cue("first_trophy", 4, (CueKit k) -> {
            pop(k, GOLD, k.brush("adapt:bark", "minecraft:totem_of_undying").tint(new Rgb(201, 164, 106)));
            if (k.at(2)) {
                k.sound("minecraft:item.book.page_turn", 0.7D, 1.1D);
            }
            sounds(k, "minecraft:entity.item.pickup", 0.6D, 0.8D, "minecraft:block.amethyst_block.chime", 0.4D, 1.8D);
        });
        cues.cue("clean_fist", 4, (CueKit k) -> {
            pop(k, new Rgb(255, 224, 160), k.brush("adapt:knuckle_spark", "minecraft:crit"));
            sounds(k, "minecraft:entity.player.attack.knockback", 0.4D, 1.3D, "minecraft:entity.item.pickup", 0.5D, 1.1D);
        });
        cues.cue("nether_trophies", 4, (CueKit k) -> {
            pop(k, new Rgb(255, 154, 60), k.brush("adapt:ember", "minecraft:flame"));
            sounds(k, "minecraft:block.fire.ambient", 0.5D, 1.4D, "minecraft:entity.blaze.shoot", 0.2D, 1.8D);
        });
        cues.cue("sea_trophies", 4, (CueKit k) -> {
            pop(k, new Rgb(143, 224, 255), k.brush("adapt:bubble_stream", "minecraft:bubble"));
            sounds(k, "minecraft:entity.dolphin.splash", 0.4D, 1.3D, "minecraft:block.bubble_column.bubble_pop", 0.5D, 1.2D);
        });
        cues.cue("running_kill", 4, (CueKit k) -> {
            pop(k, new Rgb(255, 240, 192), k.brush("adapt:gust", "minecraft:cloud"));
            sounds(k, "minecraft:entity.breeze.wind_burst", 0.3D, 1.6D, "minecraft:entity.item.pickup", 0.5D, 1.0D);
        });
        cues.cue("trophy_bones", 4, (CueKit k) -> {
            pop(k, new Rgb(239, 230, 207), k.brush("adapt:bone_shard", "minecraft:crit"));
            sounds(k, "minecraft:entity.skeleton.hurt", 0.3D, 1.5D, "minecraft:block.bone_block.break", 0.4D, 1.3D);
        });
        cues.cue("trophy_reagents", 4, (CueKit k) -> {
            pop(k, new Rgb(176, 90, 208), k.brush("adapt:spring", "minecraft:witch").tint(new Rgb(154, 74, 192)));
            sounds(k, "minecraft:entity.witch.celebrate", 0.25D, 1.4D, "minecraft:block.brewing_stand.brew", 0.3D, 1.6D);
        });
        cues.cue("trophy_tome", 4, (CueKit k) -> {
            pop(k, new Rgb(160, 112, 255), k.brush("adapt:glyph", "minecraft:enchant"));
            sounds(k, "minecraft:item.book.page_turn", 0.6D, 1.1D, "minecraft:block.enchantment_table.use", 0.3D, 1.6D);
        });
    }

    private static void pairs(CueSet cues) {
        cues.cue("ambush", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.illusioner.prepare_blindness", 0.3D, 1.6D);
            }
        });
        cues.cue("bait_set", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:sand_grain", "minecraft:happy_villager").tint(new Rgb(200, 160, 96)), k.at(0.0D, 0.3D, 0.0D), Vec3.UP, 60.0D, 6, 0.05D,
                        0.12D);
                k.sound("minecraft:block.composter.fill", 0.4D, 1.4D);
            }
        });
        cues.cue("bait_take", 8, (CueKit k) -> {
            if (k.at(2)) {
                k.scatter(k.brush("adapt:sand_grain", "minecraft:happy_villager").tint(new Rgb(200, 160, 96)), k.at(0.0D, 0.5D, 0.0D), 4, 0.12D, 0.02D);
                k.sound("minecraft:entity.generic.eat", 0.5D, 1.2D);
            }
        });
        cues.cue("bark_mend", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.wood.hit", 0.5D, 1.3D);
            }
        });
        cues.cue("big_game_breach", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:crit").tint(new Rgb(208, 216, 224)), k.anchor(), Vec3.ZERO);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), Vec3.UP, 120.0D, 5, 0.2D, 0.4D);
                k.sound("minecraft:entity.item.break", 0.8D, 0.7D);
                k.sound("minecraft:block.anvil.land", 0.3D, 1.6D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.chain.break", 0.5D, 0.8D);
            }
        });
        cues.cue("big_game_sunder", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:shock_arc", "minecraft:crit").tint(new Rgb(192, 192, 192)), k.anchor(), 3, 0.05D, 0.0D);
                k.sound("minecraft:entity.zombie.attack_iron_door", 0.3D, 1.6D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.deepslate.break", 0.5D, 0.8D);
            }
        });
        cues.cue("cornered_quarry", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.8D, 0.9D);
                k.sound("minecraft:block.anvil.land", 0.3D, 1.9D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.chain.hit", 0.4D, 1.2D);
            }
        });
        cues.cue("desperate_bleed", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.pointed_dripstone.drip_lava", 0.4D, 0.6D);
            }
        });
        cues.cue("ember_snare", 10, (CueKit k) -> {
            double rise = ElementLooks.stand(k, 2.0D, 6.0D);
            ElementLooks.flames(k, 0, k.anchor(), 0.35D, 0.45D * rise, rise, false);
            if (k.at(0)) {
                k.sound("minecraft:item.firecharge.use", 0.7D, 1.1D);
            }
        });
        cues.cue("field_dressing", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.sheep.shear", 0.5D, 1.4D);
            }
        });
        cues.cue("fire_blooded", 12, HunterCues::fireBlooded);
        cues.cue("honed_focus", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.use", 0.25D, Math.min(2.0D, 1.5D + 0.05D * k.integer("steps", 2)));
            }
        });
        cues.cue("go_to_ground", 8, (CueKit k) -> {
            Looks.wave(k, 0, k.anchor(), 0.2D, 1.0D, 0x8A6A48);
            if (k.at(0)) {
                k.scatter(k.brush("adapt:dirt_clod", "minecraft:poof"), k.at(0.0D, 0.1D, 0.0D), 3, 0.3D, 0.1D);
                k.sound("minecraft:block.gravel.break", 0.8D, 0.7D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.8D);
            }
        });
        cues.cue("hunted_mark", 10, (CueKit k) -> {
            Vec3 from = k.vector("from", k.anchor());
            Looks.tether(k, 0, from, k.anchor(), 0.05D, Looks.strength(k, 1.0D, 7.0D), 0xB070FF);
            if (k.at(0)) {
                k.point(k.brush("adapt:xp_glint", "minecraft:reverse_portal").tint(new Rgb(176, 112, 255)), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:entity.illusioner.mirror_move", 0.5D, 1.4D);
            }
        });
        cues.cue("iron_adrenaline", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.warden.heartbeat", 0.5D, 1.4D);
            }
        });
        cues.cue("long_game", 2, (CueKit k) -> star(k, new Rgb(216, 240, 255), "minecraft:block.amethyst_block.hit", 2.0D));
        cues.cue("lucky_craft", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.6D);
            }
        });
        cues.cue("lucky_sifting", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:sand_grain", "minecraft:happy_villager"), k.anchor(), Vec3.UP, 50.0D, 3, 0.08D, 0.15D);
                k.point(clover(k), k.at(0.0D, 0.1D, 0.0D), new Vec3(0.0D, 0.18D, 0.0D));
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.8D);
            }
            if (k.at(4)) {
                k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 1.6D);
            }
        });
        cues.cue("rouse", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.growl", 0.25D, 1.5D);
            }
        });
        cues.cue("pearl_snare", 10, (CueKit k) -> rift(k, true));
        cues.cue("pearl_arrive", 10, (CueKit k) -> rift(k, false));
        cues.cue("pearl_tag", 1, (CueKit k) -> {
        });
        cues.cue("reflex_swig", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.drink", 0.7D, 1.2D);
            }
            if (k.at(5)) {
                k.sound("minecraft:item.bottle.empty", 0.5D, 1.2D);
            }
        });
        cues.cue("rooted_stand", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.moss.place", 0.6D, 0.9D);
            }
        });
        cues.cue("shadow_mend", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 0.7D);
            }
        });
        cues.cue("spawner_hunt", 14, (CueKit k) -> {
            int flames = k.at(0) || k.at(1) ? 2 : k.at(3) ? 1 : 0;
            for (int corner = 0; corner < flames; corner++) {
                double angle = Math.PI / 4.0D + TAU * corner / 4.0D + k.age() * 0.2D;
                k.point(k.brush("adapt:ember", "minecraft:small_flame"), k.at(Math.cos(angle) * 0.38D, -0.1D + 0.2D * k.random().nextDouble(), Math.sin(angle) * 0.38D),
                        new Vec3(0.0D, 0.02D, 0.0D));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.fire.ambient", 0.5D, 1.0D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.fire.extinguish", 0.5D, 1.3D);
            }
        });
        cues.cue("swarm_call", 12, (CueKit k) -> {
            if (k.every(2)) {
                for (int bee = 0; bee < k.count(3); bee++) {
                    double angle = k.age() * 0.55D + bee * TAU / 3.0D;
                    Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
                    k.point(k.brush("adapt:pollen", "minecraft:angry_villager").tint(new Rgb(242, 194, 48)), k.anchor().add(spoke.multiply(0.5D)),
                            new Vec3(-spoke.z() * 0.08D, 0.0D, spoke.x() * 0.08D));
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.bee.loop_aggressive", 0.7D, 1.1D);
            }
        });
        cues.cue("trophy_treats", 12, (CueKit k) -> {
            if (k.every(4) && k.age() <= 8) {
                k.scatter(k.brush("adapt:bark", "minecraft:heart").tint(new Rgb(138, 74, 42)), k.at(0.0D, -0.25D, 0.0D), 2, 0.12D, 0.03D);
                k.sound("minecraft:entity.generic.eat", k.at(0) ? 0.5D : 0.4D, k.at(0) ? 1.1D : 1.2D);
            }
            if (k.at(10)) {
                k.sound("minecraft:entity.wolf.ambient", 0.5D, 1.2D);
            }
        });
        cues.cue("tusk_guard", 8, (CueKit k) -> {
            Vec3 feet = k.at(0.0D, -1.55D, 0.0D);
            if (k.at(0)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:crit").tint(new Rgb(200, 200, 200)), feet, Vec3.ZERO);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.at(0.0D, -0.3D, 0.0D).add(k.heading().multiply(0.5D)), k.heading(), 50.0D, 10, 0.2D, 0.4D);
                k.sound("minecraft:item.shield.block", 0.9D, 0.6D);
                k.sound("minecraft:block.anvil.land", 0.35D, 0.7D);
            }
            if (k.at(1)) {
                k.sound("minecraft:entity.ravager.step", 0.5D, 0.8D);
            }
        });
        cues.cue("snare_alarm", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bell.use", 0.9D, 1.2D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.bell.resonate", 0.4D, 1.4D);
            }
        });
    }

    private static void trails(CueSet cues) {
        cues.cue("bleeding_kin", 12, (CueKit k) -> {
            Vec3 from = k.vector("from", k.anchor());
            bloodArc(k, 0, from, k.anchor(), 0.8D, Shells.ease((k.age() + 1.0D) / 6.0D), Looks.strength(k, 1.0D, 5.0D));
            if (k.at(0)) {
                k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.5D, 0.9D);
            }
            if (k.at(6)) {
                k.scatter(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.anchor(), 2, 0.15D, 0.03D);
                k.sound("minecraft:entity.player.attack.sweep", 0.3D, 1.6D);
            }
        });
        cues.cue("bleeding_snare", 10, (CueKit k) -> {
            Vec3 to = k.vector("to", k.anchor());
            bloodArc(k, 0, k.anchor(), to, 0.6D, Shells.ease((k.age() + 1.0D) / 7.0D), Looks.strength(k, 1.0D, 4.0D));
            if (k.at(0)) {
                k.sound("minecraft:block.pointed_dripstone.drip_lava", 0.5D, 1.3D);
            }
            if (k.at(7)) {
                k.sound(Id.minecraft("block.pointed_dripstone.land"), to, 0.3D, 1.5D);
            }
        });
        cues.cue("blood_in_the_water", 10, (CueKit k) -> {
            ElementLooks.ring(k, 0, k.at(0.0D, 0.4D, 0.0D), Vec3.UP, 0.2D, 0.8D, BLOOD.packed());
            if (k.at(0)) {
                k.sound("minecraft:ambient.underwater.enter", 0.4D, 1.2D);
            }
        });
        cues.cue("enchanted_quarry", 12, (CueKit k) -> {
            Vec3 to = k.vector("to", k.anchor());
            if (k.at(0)) {
                k.cone(k.brush("adapt:glyph", "minecraft:enchant"), k.anchor(), Vec3.UP, 30.0D, 3, 0.03D, 0.06D);
                k.sound("minecraft:block.enchantment_table.use", 0.5D, 1.4D);
            }
            if (k.age() >= 8) {
                double after = (k.age() - 7.0D) / 4.0D;
                ElementLooks.ring(k, 0, to, k.look(), 0.15D + 0.35D * Shells.ease(after), 0.12D, Shells.ease(1.0D - after) + 0.1D, 0xA070FF);
            }
            if (k.at(8)) {
                k.sound(Id.minecraft("item.book.put"), to, 0.6D, 1.2D);
            }
        });
        cues.cue("shark_burst", 8, (CueKit k) -> {
            Vec3 forward = k.vector("direction", k.look());
            Vec3 back = (forward.lengthSquared() < 1.0E-6D ? k.look() : forward.normalize()).multiply(-1.0D);
            ElementLooks.ring(k, 0, k.at(0.0D, 0.4D, 0.0D).add(back.multiply(0.2D + k.age() * 0.05D)), back, 0.2D, 0.9D, 0x5FB8E0);
            if (k.at(0)) {
                k.sound("minecraft:entity.dolphin.swim", 0.7D, 1.1D);
                k.sound("minecraft:entity.player.splash.high_speed", 0.4D, 1.4D);
            }
        });
        cues.cue("startle_leap", 10, (CueKit k) -> {
            Vec3 heading = k.heading();
            if (k.at(0)) {
                k.point(k.brush("adapt:dustwave", "minecraft:cloud"), k.at(0.0D, 0.05D, 0.0D), Vec3.ZERO);
                k.cone(k.brush("adapt:gust", "minecraft:cloud"), k.at(0.0D, 0.6D, 0.0D), heading.multiply(-1.0D), 25.0D, 3, 0.15D, 0.3D);
                k.sound("minecraft:entity.rabbit.jump", 0.7D, 0.9D);
                k.sound("minecraft:entity.breeze.jump", 0.4D, 1.3D);
            }
        });
        cues.cue("trail_closer", 8, (CueKit k) -> {
            double mid = k.number("mid", 0.6D);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.4D);
            }
            if (k.at(3)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:damage_indicator").tint(BLOOD), k.at(0.0D, mid, 0.0D), Vec3.ZERO);
            }
        });
        cues.cue("trail_lunge", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:instinct", "minecraft:crit").tint(FOCUS), k.at(0.0D, 1.0D, 0.0D), 2, 0.15D, 0.0D);
                k.sound("minecraft:entity.player.attack.sweep", 0.6D, 1.1D);
                k.sound("minecraft:item.trident.riptide_1", 0.3D, 1.6D);
            }
        });
        cues.cue("trail_pounce", 8, (CueKit k) -> {
            Vec3 heading = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.anchor(), heading, 55.0D, 5, 0.15D, 0.35D);
                k.sound("minecraft:entity.player.attack.strong", 0.5D, 0.9D);
                k.sound("minecraft:entity.slime.squish_small", 0.4D, 0.8D);
            }
        });
        cues.cue("wounded_charge", 8, (CueKit k) -> {
            Vec3 heading = k.vector("direction", k.heading());
            Vec3 unit = heading.lengthSquared() < 1.0E-6D ? k.heading() : heading.normalize();
            if (k.at(0)) {
                k.cone(k.brush("adapt:blood_mote", "minecraft:crit"), k.anchor(), unit, 30.0D, 4, 0.15D, 0.3D);
                k.sound("minecraft:item.trident.hit", 0.5D, 1.2D);
                k.sound("minecraft:item.trident.riptide_1", 0.3D, 1.5D);
            }
        });
        cues.cue("wounded_swing", 6, (CueKit k) -> {
            Vec3 swing = CueKit.side(k.heading());
            double radius = k.number("cone", 1.2D);
            double span = k.number("span", 90.0D);
            Vec3 center = k.anchor().subtract(swing.multiply(radius * 0.8D));
            double sweep = Shells.ease((k.age() + 1.0D) / 3.0D);
            ElementLooks.slash(k, 0, center, Vec3.UP, CueKit.flat(swing), radius, Math.min(0.6D, radius * 0.35D),
                    Math.toRadians(span * (sweep - 0.5D)), Looks.strength(k, 1.0D, 3.0D), 0xE8D0D0);
            if (k.at(0)) {
                k.scatter(k.brush("adapt:blood_drop", "minecraft:crit"), k.anchor(), 2, 0.25D, 0.05D);
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 0.8D);
            }
        });
    }

    private static void signatures(CueSet cues) {
        cues.cue("called_shot", 16, (CueKit k) -> {
            double mid = k.number("mid", 1.0D);
            Vec3 center = k.at(0.0D, mid, 0.0D);
            if (k.at(0)) {
                k.sound("minecraft:item.crossbow.loading_start", 0.4D, 1.6D);
            }
            if (k.at(5)) {
                k.point(k.brush("adapt:ore_glint", "minecraft:glow").tint(new Rgb(255, 255, 255)), center, Vec3.ZERO);
                k.sound("minecraft:block.note_block.bell", 0.6D, 1.4D);
            }
        });
        cues.cue("pack_hunt", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.howl", 0.4D, 1.3D);
            }
            Looks.wave(k, 0, k.at(0.0D, -0.9D, 0.0D), 0.3D, 2.2D, 5, 12, 4, SCENT.packed());
            if (k.at(5)) {
                k.sound("minecraft:entity.wolf.growl", 0.4D, 1.1D);
            }

        });
    }

    private static CueKit.Brush clover(CueKit k) {
        return k.brush("adapt:hunter/clover", "minecraft:happy_villager");
    }

    /** A weak-point glint: one twinkle on the hit point with a high ting. */
    private static void star(CueKit k, Rgb glow, String ting, double tingPitch) {
        if (k.at(0)) {
            k.point(k.brush("adapt:ore_glint", "minecraft:crit").tint(glow), k.anchor(), Vec3.ZERO);
            k.sound(ting, 0.5D, tingPitch);
        }
    }

    /** The trophy pop: one glint over the body and a short burst of {@code chip}. */
    private static void pop(CueKit k, Rgb glint, CueKit.Brush chip) {
        if (k.at(0)) {
            k.point(k.brush("adapt:ore_glint", "minecraft:totem_of_undying").tint(glint), k.at(0.0D, 0.4D, 0.0D), Vec3.ZERO);
            k.cone(chip, k.at(0.0D, 0.4D, 0.0D), Vec3.UP, 40.0D, 4, 0.1D, 0.22D);
        }
    }

    /** The pickup sound with {@code first} when the trophy pops, and {@code burst} a beat later. */
    private static void sounds(CueKit k, String first, double firstVolume, double firstPitch, String burst, double burstVolume,
                               double burstPitch) {
        if (k.at(0)) {
            k.sound("minecraft:entity.item.pickup", 0.6D, 0.85D);
            k.sound(first, firstVolume, firstPitch);
        }
        if (k.at(3)) {
            k.sound(burst, burstVolume, burstPitch);
        }
    }

    /** A rift at the anchor: torn edges spiral in and close when {@code closing}, else open out of a point. */
    private static void rift(CueKit k, boolean closing) {
        Vec3 center = k.at(0.0D, 0.9D, 0.0D);
        if (k.during(0, 2)) {
            double radius = closing ? 0.55D - 0.22D * k.age() : 0.1D + 0.22D * k.age();
            double base = Math.toRadians(36.0D * k.age());
            for (int edge = 0; edge < 3; edge++) {
                double angle = base + TAU * edge / 3.0D;
                Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
                k.point(k.brush("adapt:tear_edge", "minecraft:portal"), center.add(spoke.multiply(radius)), spoke.multiply(closing ? -0.08D : 0.08D));
            }
        }
        if (!closing && k.at(2)) {
            k.point(k.brush("adapt:pocket_rift", "minecraft:portal"), center, Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", closing ? 0.6D : 0.5D, closing ? 1.1D : 1.3D);
        }
    }

    /** A point on the arc from {@code from} to {@code to} raised by {@code lift} at its middle. */
    private static Vec3 arcPoint(Vec3 from, Vec3 to, double lift, double t) {
        return from.add(to.subtract(from).multiply(t)).add(0.0D, lift * 4.0D * t * (1.0D - t), 0.0D);
    }

    /** A cord of blood thrown along a lobbed arc from {@code from}, drawn out to {@code reach} of the way to {@code to}. */
    static void bloodArc(CueKit k, int slot, Vec3 from, Vec3 to, double lift, double reach, double strength) {
        int pieces = 6;
        for (int piece = 0; piece < pieces; piece++) {
            double a = (double) piece / pieces;
            if (a >= reach) {
                return;
            }
            double b = Math.min(reach, (piece + 1.0D) / pieces);
            Looks.tether(k, slot + piece, arcPoint(from, to, lift, a), arcPoint(from, to, lift, b), 0.035D, strength, BLOOD.packed());
        }
    }

    /**
     * Iron jaws round {@code at}: teeth rise leaning out, snap shut between ticks {@code from} and {@code to},
     * hold and sink at the end of the cue.
     */
    static void jaws(CueKit k, int slot, Vec3 at, double radius, double height, int from, int to) {
        double rise = ElementLooks.stand(k, 2.0D, 4.0D);
        double snap = Shells.ease((k.age() - from + 1.0D) / Math.max(1.0D, to - from + 1.0D));
        ElementLooks.spikes(k, slot, at, ElementLooks.TEETH_TEXTURE, radius, height * rise, -0.3D + 0.95D * snap, 0.5D,
                Math.min(1.0D, rise * 2.0D), 0xFFFFFF);
    }


    /**
     * Fire taken as a frenzy hit: scorched ground flares round the feet and a ring of flame closes on the body. For the
     * burning player it stops short of the eyes, far enough out to stay in view.
     */
    static void fireBlooded(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.fire.extinguish", 0.2D, 1.6D);
        }
        double fade = Looks.strength(k, 1.0D, 4.0D);
        ElementLooks.flames(k, 0, k.anchor(), fireRingRadius(k.age(), k.firstPersonActor()), 0.5D * fade, fade, false);
        ElementLooks.scorch(k, 2, k.anchor(), 2.4D, 0.4D, fade * Shells.ease((6.0D - k.age()) / 6.0D));
    }

    /** How far out the fire-blooded flame ring stands at {@code age}; for the burning player's own eyes it stops wide. */
    static double fireRingRadius(int age, boolean ownEyes) {
        double closed = Shells.ease((age + 1.0D) / 10.0D);
        double inner = ownEyes ? 1.8D : 0.5D;
        return 2.4D - (2.4D - inner) * closed;
    }


}
