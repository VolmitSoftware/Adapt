package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Swords's coded cues. */
public final class SwordsCues {
    private static final Rgb GOLD = Rgb.of(0xFFC94A);
    private static final Rgb STEEL = Rgb.of(0xDFE6EE);
    private static final Rgb ASH = Rgb.of(0x2A2A35);
    private static final Rgb VENOM = Rgb.of(0x6EDB4C);
    private static final Rgb FOCUS = Rgb.of(0x59C0FF);
    private static final Rgb IRON = Rgb.of(0xB8C0C8);
    private static final Rgb SOUL = Rgb.of(0x7FE8F0);

    private SwordsCues() {
    }

    public static void register(CueSet cues) {
        blades(cues);
        wounds(cues);
        guards(cues);
        duels(cues);
        movement(cues);
        harvest(cues);
        trophies(cues);
        SwordsHitCues.register(cues);
    }

    private static void blades(CueSet cues) {
        cues.cue("machete", 4, (CueKit k) -> {
            Vec3 facing = k.heading();
            double radius = k.number("radius", 1.8D);
            Vec3 center = k.anchor().subtract(facing.multiply(radius * 0.8D));
            sweep(k, slash(k), center, facing, radius, 170.0D, 0, 4, 4, 0.0D, 0.0D);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 1.0D, 0.75D);
            }
            if (k.at(1)) {
                k.sound("minecraft:item.axe.strip", 0.35D, 1.4D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.grass.break", 0.5D, 1.3D);
            }
        });
        cues.cue("crescent", 5, (CueKit k) -> {
            Vec3 facing = k.heading();
            CueKit.Brush crescent = k.brush("adapt:swords/crescent", "minecraft:sweep_attack").tint(STEEL);
            if (k.during(0, 5)) {
                double turn = -110.0D + 44.0D * k.age();
                Vec3 spoke = CueKit.turn(facing, turn);
                k.arc(crescent, k.at(0.0D, 0.1D * k.age(), 0.0D), spoke, 1.15D, 44.0D, 3, 0.0D, 0.0D);
                k.arc(k.brush("adapt:steel_spark", "minecraft:crit"), k.at(0.0D, 0.1D * k.age(), 0.0D), spoke, 1.2D, 30.0D, 3, 0.06D, 0.08D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.totem.use", 0.3D, 1.7D);
            }
        });
        cues.cue("whet", 11, (CueKit k) -> {
            Vec3 facing = k.heading();
            Vec3 contact = k.anchor().add(facing.multiply(0.6D)).add(0.0D, 1.0D, 0.0D);
            int sparks = Math.max(4, k.integer("sparks", 8));
            if (k.during(0, 9)) {
                Vec3 throwing = CueKit.turn(facing, 70.0D).add(0.0D, 0.3D, 0.0D);
                k.cone(k.brush("adapt:forge_spark", "minecraft:crit"), contact, throwing, 22.0D, Math.max(2, sparks / 3), 0.2D, 0.42D);
            }
            if (k.every(4) && k.age() <= 8) {
                k.sound("minecraft:block.grindstone.use", 0.6D, 1.1D + 0.05D * k.age());
            }
            if (k.at(10)) {
                k.sound("minecraft:block.anvil.land", 0.25D, 1.9D);
            }
        });
        cues.cue("flow_break", 1, (CueKit k) -> {
            Vec3 center = k.anchor();
            CueKit.Brush shard = k.brush("adapt:swords/shard", "minecraft:crit");
            if (k.at(0)) {
                k.ring(shard, center, 0.4D, 12, 0.28D, 0.12D);
                k.sphere(k.brush("adapt:steel_spark", "minecraft:crit"), center, 0.2D, 10, 0.18D, false);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.break", 0.5D, 0.7D);
                k.sound("minecraft:block.chain.break", 0.4D, 1.4D);
            }
        });
        cues.cue("flow_stack", 1, (CueKit k) -> {
        });
        cues.cue("broken_blade", 6, (CueKit k) -> {
            Vec3 facing = k.heading();
            Vec3 hand = k.anchor().add(CueKit.side(facing).multiply(0.35D)).add(facing.multiply(0.4D));
            if (k.at(0)) {
                k.cone(k.brush("adapt:swords/shard", "minecraft:crit"), hand, facing.add(0.0D, 0.4D, 0.0D), 55.0D, 12, 0.15D, 0.45D);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), hand, facing, 30.0D, 8, 0.2D, 0.5D);
                k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), hand, Vec3.ZERO);
                k.sound("minecraft:entity.item.break", 0.9D, 0.9D);
                k.sound("minecraft:block.anvil.land", 0.3D, 1.7D);
            }
            if (k.at(5)) {
                k.sound("minecraft:block.chain.fall", 0.5D, 1.3D);
            }
        });
        cues.cue("honed_knuckles", 1, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("adapt:knuckle_spark", "minecraft:crit"), k.anchor(), facing, 35.0D, 7, 0.2D, 0.45D);
                k.sound("minecraft:entity.player.attack.crit", 0.6D, 1.6D);
                k.sound("minecraft:block.grindstone.use", 0.25D, 1.9D);
            }
        });
        cues.cue("pommel_strike", 1, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), facing.multiply(-1.0D), 40.0D, 5, 0.12D, 0.25D);
                k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.knockback", 0.8D, 0.6D);
                k.sound("minecraft:block.wood.hit", 0.7D, 0.5D);
            }
        });
        cues.cue("guardbreaker", 5, (CueKit k) -> {
            Vec3 facing = k.heading();
            Vec3 shield = k.anchor();
            if (k.at(4)) {
                k.cone(k.brush("adapt:woodchip", "minecraft:crit"), shield, facing, 45.0D, 12, 0.15D, 0.4D);
                k.cone(k.brush("adapt:swords/shard", "minecraft:crit"), shield, facing, 35.0D, 8, 0.2D, 0.5D);
                k.disc(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), shield, facing, 0.1D, 1, 0.0D, 0.0D);
                k.sound("minecraft:item.shield.break", 0.9D, 1.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.4D);
                k.sound("minecraft:block.wood.hit", 0.6D, 0.7D);
            }
        });
    }

    private static void wounds(CueSet cues) {
        cues.cue("bleed", 1, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(0)) {
                CueKit.Brush blood = k.brush("adapt:blood_drop", "minecraft:damage_indicator");
                Vec3 nick = k.anchor().subtract(CueKit.flat(facing).multiply(0.35D));
                Vec3 across = CueKit.side(facing).multiply(0.15D);
                k.line(blood, nick.add(across).add(0.0D, 0.1D, 0.0D), nick.subtract(across).add(0.0D, -0.1D, 0.0D), 4, new Vec3(0.0D, -0.02D, 0.0D));
                k.cone(blood, nick, facing.add(0.0D, 0.3D, 0.0D), 30.0D, 5, 0.08D, 0.2D);
                k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.8D);
            }
        });
        cues.cue("bleed_out", 1, (CueKit k) -> {
        });
        cues.cue("hamstring", 5, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.anchor(), CueKit.side(facing).add(0.0D, 0.2D, 0.0D), 40.0D, 6, 0.1D, 0.22D);
                k.sound("minecraft:entity.player.attack.sweep", 0.4D, 0.7D);
                k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.6D, 0.8D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.honey_block.slide", 0.5D, 0.7D);
            }
        });
        cues.cue("poison", 1, (CueKit k) -> {
            Vec3 facing = k.heading();
            CueKit.Brush drip = k.brush("adapt:swords/drip", "minecraft:sneeze").tint(VENOM);
            if (k.at(0)) {
                k.line(k.brush("adapt:swords/glint", "minecraft:crit").tint(VENOM), k.anchor().subtract(facing.multiply(0.6D)), k.anchor(), 4, Vec3.ZERO);
                k.cone(drip, k.anchor(), facing.add(0.0D, 0.5D, 0.0D), 35.0D, 5, 0.08D, 0.18D);
                k.sound("minecraft:entity.bee.sting", 0.5D, 1.3D);
            }
        });
        cues.cue("poison_out", 1, (CueKit k) -> {
        });
        cues.cue("coated_edge", 1, (CueKit k) -> {
            Rgb color = k.color("color", VENOM);
            CueKit.Brush drip = k.brush("adapt:swords/drip", "minecraft:witch").tint(color);
            if (k.at(0)) {
                k.cone(drip, k.anchor(), k.heading().add(0.0D, 0.4D, 0.0D), 35.0D, 6, 0.08D, 0.2D);
                k.sound("minecraft:item.bottle.empty", 0.4D, 1.5D);
            }
        });
        cues.cue("execute", 14, (CueKit k) -> {
            Vec3 facing = k.heading();
            Rgb tint = k.color("tint", null);
            int stop = Math.max(1, k.integer("hitstop_ticks", 3));
            if (k.at(0)) {
                CueKit.Brush frozen = k.brush("adapt:swords/glint", "minecraft:crit").tint(tint == null ? STEEL : tint);
                k.sphere(frozen, k.anchor(), 0.7D, 10, 0.0D, false);
                if (tint != null) {
                    k.scatter(k.brush("adapt:swords/mist", "minecraft:smoke").tint(tint), k.anchor(), 6, 0.35D, 0.01D);
                }
                k.sound("minecraft:entity.player.attack.crit", 1.0D, 0.6D);
                k.sound("minecraft:block.anvil.land", 0.3D, 1.6D);
            }
            if (k.at(stop)) {
                Vec3 side = CueKit.side(facing);
                Vec3 high = k.anchor().add(side.multiply(-0.8D)).add(0.0D, 0.7D, 0.0D);
                Vec3 low = k.anchor().add(side.multiply(0.8D)).add(0.0D, -0.6D, 0.0D);
                k.line(k.brush("adapt:swords/execute_slash", "minecraft:sweep_attack"), high, low, 3, Vec3.ZERO);
                k.line(k.brush("adapt:swords/glint", "minecraft:crit").tint(Rgb.of(0xFFFFFF)), high, low, 8, Vec3.ZERO);
                k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.anchor(), facing.add(0.0D, 0.3D, 0.0D), 28.0D, 10, 0.15D, 0.38D);
                k.sound("minecraft:entity.player.attack.sweep", 0.9D, 0.5D);
            }
            if (k.flag("lethal") && k.during(stop + 2, stop + 8)) {
                double t = (k.age() - stop - 2) / 6.0D;
                double radius = 1.5D * (1.0D - t) + 0.1D;
                k.ring(k.brush("adapt:soul_wisp", "minecraft:soul").tint(SOUL), k.at(0.0D, -0.7D, 0.0D), radius, 12, -0.04D, 0.0D);
                if (k.at(stop + 2)) {
                    k.sound("minecraft:item.trident.return", 0.5D, 0.6D);
                }
                if (k.at(stop + 8)) {
                    k.spiral(k.brush("adapt:soul_wisp", "minecraft:soul"), k.at(0.0D, -0.7D, 0.0D), Vec3.UP, 0.15D, 1.6D, 1.5D, 10, 0.0D, 0.05D, 0.0D);
                    k.sound("minecraft:particle.soul_escape", 0.9D, 0.8D);
                }
            }
        });
        cues.cue("witherblade", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.wither.hurt", 0.25D, 1.8D);
            }
        });
        cues.cue("unseen_blade", 1, (CueKit k) -> {
            Vec3 facing = k.heading();
            CueKit.Brush drip = k.brush("adapt:swords/drip", "minecraft:damage_indicator").tint(ASH);
            if (k.at(0)) {
                k.cone(drip, k.anchor(), facing.add(0.0D, 0.2D, 0.0D), 35.0D, 10, 0.1D, 0.28D);
                k.sphere(k.brush("adapt:shade", "minecraft:smoke"), k.anchor(), 0.9D, 12, -0.06D, false);
                k.sound("minecraft:entity.player.attack.crit", 0.8D, 0.5D);
                k.sound("minecraft:block.sculk.break", 0.5D, 0.6D);
            }
        });
        cues.cue("unseen_vanish", 8, (CueKit k) -> {
            if (k.at(7)) {
                k.sphere(k.brush("adapt:umbra_wisp", "minecraft:squid_ink"), k.anchor(), 0.3D, 10, 0.12D, false);
                k.sound("minecraft:entity.illusioner.mirror_move", 0.6D, 1.3D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.sculk.spread", 0.6D, 0.8D);
            }
        });
        cues.cue("blaze_heirloom", 1, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), facing, 30.0D, 8, 0.1D, 0.3D);
                k.sound("minecraft:item.firecharge.use", 0.5D, 1.3D);
            }
        });
    }

    private static void guards(CueSet cues) {
        cues.cue("riposte", 40, (CueKit k) -> {
            int window = Math.max(4, k.integer("window_ticks", 12));
            if (k.age() > window) {
                return;
            }
            double t = (double) k.age() / window;
            double radius = 1.35D * (1.0D - t) + 0.15D;
            CueKit.Brush glint = k.brush("adapt:swords/glint", "minecraft:wax_on").tint(GOLD);
            if (k.every(3)) {
                k.ring(glint, k.at(0.0D, -0.1D, 0.0D), radius, 6, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.ring(k.brush("adapt:swords/closing_ring", "minecraft:crit").tint(GOLD), k.anchor(), 0.01D, 1, 0.0D, 0.0D);
                k.sound("minecraft:item.shield.block", 0.6D, 0.9D);
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.2D);
            }
            if (k.age() == window) {
                k.sound("minecraft:block.amethyst_block.resonate", 0.3D, 0.6D);
            }
        });
        cues.cue("riposte_landed", 3, (CueKit k) -> {
            Vec3 facing = k.heading();
            sweep(k, k.brush("adapt:swords/crescent", "minecraft:sweep_attack").tint(GOLD), k.anchor(), facing, 1.3D, 150.0D, 0, 3, 3, 0.0D, 0.0D);
            if (k.at(1)) {
                k.cone(k.brush("adapt:swords/spark", "minecraft:crit").tint(GOLD), k.anchor().add(facing.multiply(1.1D)), facing, 30.0D, 12, 0.2D, 0.5D);
                k.disc(k.brush("adapt:impact_ring", "minecraft:sweep_attack").tint(GOLD), k.anchor().add(facing.multiply(1.1D)), facing, 0.05D, 1, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.7D, 1.6D);
                k.sound("minecraft:entity.player.attack.crit", 0.8D, 1.2D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.anvil.land", 0.25D, 1.8D);
            }
        });
        cues.cue("pet_riposte", 8, (CueKit k) -> {
            Vec3 pet = k.vector("pet", k.anchor());
            if (k.during(3, 7)) {
                double t = (k.age() - 3) / 4.0D;
                k.point(k.brush("adapt:swords/spark", "minecraft:crit").tint(GOLD), pet.add(k.anchor().subtract(pet).multiply(t)), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound(Id.minecraft("item.shield.block"), pet, 0.5D, 1.3D);
            }
            if (k.at(7)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.3D);
            }
        });
        cues.cue("brick_parry", 7, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(6)) {
                k.cone(k.brush("adapt:rock_chip", "minecraft:white_ash"), k.anchor(), facing.multiply(-1.0D), 40.0D, 8, 0.15D, 0.3D);
                k.sound("minecraft:item.shield.block", 0.5D, 0.7D);
            }
        });
        cues.cue("brine_riposte", 10, (CueKit k) -> {
            if (k.at(9)) {
                k.sphere(k.brush("adapt:tide_glint", "minecraft:glow"), k.anchor(), 0.5D, 8, 0.0D, false);
                k.sound("minecraft:entity.generic.drink", 0.4D, 1.4D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.splash", 0.4D, 1.4D);
            }
        });
        cues.cue("crescent_mend", 7, (CueKit k) -> {
            Vec3 facing = k.heading();
            Vec3 shield = k.anchor().add(CueKit.side(facing).multiply(-0.45D)).add(facing.multiply(0.3D));
            if (k.at(6)) {
                k.disc(k.brush("adapt:swords/closing_ring", "minecraft:wax_on").tint(IRON), shield, CueKit.side(facing), 0.05D, 1, 0.0D, 0.0D);
                k.scatter(k.brush("adapt:swords/glint", "minecraft:wax_on").tint(IRON), shield, 5, 0.25D, 0.0D);
                k.sound("minecraft:block.anvil.use", 0.35D, 1.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.totem.use", 0.2D, 1.9D);
            }
        });
        cues.cue("focused_plating", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_iron", 0.6D, 1.2D);
            }
        });
        cues.cue("hewn_guard", 9, (CueKit k) -> {
            if (k.at(8)) {
                k.ring(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor(), 0.4D, 8, 0.1D, 0.1D);
                k.sound("minecraft:block.wood.place", 0.7D, 0.8D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.axe.strip", 0.4D, 0.9D);
            }
        });
        cues.cue("deep_kill", 9, (CueKit k) -> {
            int chips = Math.max(1, k.integer("chips", 2));
            Id stone = Id.minecraft("deepslate");
            if (k.at(0)) {
                k.ring(k.brush("adapt:dustwave", "minecraft:poof"), k.at(0.0D, -0.95D, 0.0D), 0.1D, 1, 0.0D, 0.0D);
                k.sound("minecraft:block.deepslate.place", 0.6D, 0.8D);
            }
            if (k.at(8)) {
                k.scatter(k.brush("adapt:rock_chip", "minecraft:white_ash"), k.anchor(), chips * 2, 0.4D, 0.05D);
                k.sound("minecraft:block.stone.hit", 0.6D, 1.2D);
            }
        });
        cues.cue("duelists_space", 5, (CueKit k) -> {
            Vec3 facing = k.heading();
            double radius = k.number("radius", 1.6D);
            if (k.at(4)) {
                k.ring(k.brush("adapt:swords/glint", "minecraft:crit").tint(FOCUS), k.at(0.0D, -0.4D, 0.0D), radius, 18, 0.0D, 0.03D);
                k.cone(k.brush("adapt:gust", "minecraft:cloud"), k.anchor().add(facing.multiply(radius * 0.6D)), facing, 25.0D, 8, 0.2D, 0.4D);
                k.sound("minecraft:entity.player.attack.knockback", 0.7D, 1.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 0.8D);
            }
        });
        cues.cue("deflecting_edge", 1, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(0)) {
                k.disc(k.brush("adapt:swords/slash", "minecraft:sweep_attack"), k.anchor(), Vec3.UP, 0.4D, 2, 0.0D, 0.0D);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), facing, 25.0D, 10, 0.25D, 0.6D);
                k.sound("minecraft:item.trident.hit", 0.7D, 1.4D);
                k.sound("minecraft:block.anvil.land", 0.25D, 2.0D);
            }
        });
        cues.cue("arrow_riposte", 1, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(0)) {
                Vec3 side = CueKit.side(facing);
                k.line(k.brush("adapt:swords/crescent", "minecraft:sweep_attack").tint(GOLD), k.anchor().add(side.multiply(0.5D)).add(0.0D, 0.5D, 0.0D),
                        k.anchor().add(side.multiply(-0.5D)).add(0.0D, -0.5D, 0.0D), 2, Vec3.ZERO);
                k.line(k.brush("adapt:swords/crescent", "minecraft:sweep_attack").tint(GOLD), k.anchor().add(side.multiply(-0.5D)).add(0.0D, 0.5D, 0.0D),
                        k.anchor().add(side.multiply(0.5D)).add(0.0D, -0.5D, 0.0D), 2, Vec3.ZERO);
                k.cone(k.brush("adapt:swords/spark", "minecraft:crit").tint(GOLD), k.anchor(), facing, 30.0D, 10, 0.15D, 0.4D);
                k.sound("minecraft:entity.arrow.hit", 0.7D, 1.3D);
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.6D);
            }
        });
    }

    private static void duels(CueSet cues) {
        cues.cue("focus", 5, (CueKit k) -> {
            if (k.at(4)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.6D);
            }
        });
        cues.cue("focus_guard", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.4D, 1.4D);
            }
        });
        cues.cue("dual_wield", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.35D, 1.3D);
            }
        });
        cues.cue("duel_notes", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.6D, 1.3D);
            }
        });
        cues.cue("duelists_draught", 7, (CueKit k) -> {
            if (k.at(6)) {
                k.ring(k.brush("adapt:chrono_ring", "minecraft:enchant"), k.anchor(), 0.1D, 1, 0.0D, 0.0D);
                k.ring(k.brush("adapt:clock_tick", "minecraft:enchant"), k.anchor(), 0.7D, 8, 0.0D, 0.0D);
                k.sound("minecraft:block.note_block.hat", 0.5D, 0.6D);
                k.sound("minecraft:block.glass.place", 0.3D, 1.6D);
            }
        });
        cues.cue("excluded_foe", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.step", 0.4D, 0.7D);
            }
        });
        cues.cue("read_the_duel", 5, (CueKit k) -> {
            Vec3 foe = k.vector("foe", k.anchor().add(k.heading().multiply(1.5D)));
            Vec3 toward = k.anchor().subtract(foe);
            Vec3 facing = toward.lengthSquared() < 1.0E-4D ? k.heading() : CueKit.flat(toward).normalize();
            if (k.at(4)) {
                sweep(k, k.brush("adapt:swords/crescent", "minecraft:crit").tint(Rgb.of(0xC8B4FF)), foe, facing, 0.9D, 120.0D, 4, 1, 3, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.illusioner.cast_spell", 0.3D, 1.6D);
            }
        });
        cues.cue("riposte_focus", 10, (CueKit k) -> {
            Vec3 to = k.vector("to", k.anchor().add(0.0D, 1.0D, 0.0D));
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.crit", 0.6D, 1.2D);
            }
            if (k.during(1, 8)) {
                double t = k.age() / 8.0D;
                k.point(k.brush("adapt:instinct", "minecraft:crit"), k.anchor().add(to.subtract(k.anchor()).multiply(t)), Vec3.ZERO);
                k.point(k.brush("adapt:swords/glint", "minecraft:crit").tint(GOLD), k.anchor().add(to.subtract(k.anchor()).multiply(t * 0.9D)), Vec3.ZERO);
            }
            if (k.at(9)) {
                k.ring(k.brush("adapt:instinct", "minecraft:crit"), to, 0.5D, 8, -0.03D, 0.0D);
                k.sound("minecraft:entity.wolf.growl", 0.3D, 1.5D);
            }
        });
    }

    private static void movement(CueSet cues) {
        cues.cue("lunge", 8, (CueKit k) -> {
            Vec3 facing = k.vector("direction", null) == null ? k.heading() : k.vector("direction", Vec3.ZERO).normalize();
            Vec3 tip = k.anchor();
            if (k.during(0, 3)) {
                Vec3 back = tip.subtract(facing.multiply(0.6D * (k.age() + 1)));
                k.line(k.brush("adapt:speedline", "minecraft:crit"), back, back.subtract(facing.multiply(0.8D)), 4, facing.multiply(0.05D));
            }
            if (k.at(1)) {
                k.disc(k.brush("adapt:swords/slash", "minecraft:sweep_attack"), tip, facing, 0.2D, 1, 0.0D, 0.0D);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), tip, facing, 25.0D, 6, 0.2D, 0.45D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.7D, 1.3D);
                k.sound("minecraft:item.trident.riptide_1", 0.4D, 1.5D);
            }
        });
        cues.cue("verdict", 10, (CueKit k) -> {
            Vec3 facing = k.vector("direction", null) == null ? k.heading() : k.vector("direction", Vec3.ZERO).normalize();
            double distance = k.number("distance", 3.0D);
            if (k.during(0, 4)) {
                double from = distance * k.age() / 5.0D;
                double to = distance * (k.age() + 1) / 5.0D;
                k.line(k.brush("adapt:speedline", "minecraft:crit"), k.anchor().add(facing.multiply(from)), k.anchor().add(facing.multiply(to)), 4, Vec3.ZERO);
                k.line(k.brush("adapt:swords/glint", "minecraft:crit").tint(GOLD), k.anchor().add(facing.multiply(from)), k.anchor().add(facing.multiply(to)), 2, Vec3.ZERO);
            }
            if (k.at(5)) {
                Vec3 end = k.anchor().add(facing.multiply(distance));
                k.disc(k.brush("adapt:swords/slash", "minecraft:sweep_attack"), end, facing, 0.3D, 2, 0.0D, 0.0D);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), end, facing, 30.0D, 8, 0.2D, 0.5D);
                k.sound(Id.minecraft("entity.player.attack.strong"), end, 0.6D, 1.2D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.trident.riptide_1", 0.5D, 1.4D);
            }
        });
        cues.cue("verdict_strike", 12, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.during(0, 2)) {
                sweep(k, k.brush("adapt:swords/crescent", "minecraft:sweep_attack").tint(GOLD), k.anchor(), CueKit.turn(facing, 180.0D), 0.9D, 180.0D, 0, 3, 3, 0.0D, 0.0D);
            }
            if (k.at(3)) {
                k.ring(k.brush("adapt:swords/closing_ring", "minecraft:crit").tint(GOLD), k.anchor(), 0.01D, 1, 0.0D, 0.0D);
                k.scatter(k.brush("adapt:swords/spark", "minecraft:crit").tint(GOLD), k.anchor(), 8, 0.3D, 0.12D);
                k.sound("minecraft:block.anvil.land", 0.3D, 1.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.6D, 1.1D);
            }
        });
        cues.cue("rift_streak", 5, (CueKit k) -> {
            Vec3 facing = k.vector("direction", null) == null ? k.heading() : k.vector("direction", Vec3.ZERO).normalize();
            double distance = k.number("distance", 2.5D);
            Vec3 tear = k.anchor();
            if (k.during(0, 3)) {
                double from = distance * k.age() / 4.0D;
                double to = distance * (k.age() + 1) / 4.0D;
                k.line(k.brush("adapt:tear_edge", "minecraft:portal"), tear.add(facing.multiply(from)), tear.add(facing.multiply(to)), 5, Vec3.ZERO);
            }
            if (k.at(4)) {
                k.disc(k.brush("adapt:pocket_rift", "minecraft:reverse_portal"), tear.add(facing.multiply(distance)), facing, 0.15D, 8, 0.08D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.7D, 1.3D);
            }
        });
        cues.cue("rift_arrival", 5, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(4)) {
                k.disc(k.brush("adapt:tear_edge", "minecraft:portal"), k.anchor(), facing, 0.8D, 12, -0.08D, 0.0D);
                sweep(k, k.brush("adapt:swords/slash", "minecraft:sweep_attack"), k.anchor(), facing, 1.0D, 120.0D, 4, 1, 3, 0.0D, 0.0D);
                k.sound("minecraft:entity.player.attack.sweep", 0.7D, 1.2D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.portal.trigger", 0.2D, 1.8D);
            }
        });
        cues.cue("killing_step", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.charge", 0.4D, 1.6D);
            }
        });
        cues.cue("lava_stride", 5, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(0)) {
                k.line(k.brush("adapt:speedline", "minecraft:crit"), k.anchor().add(0.0D, 0.9D, 0.0D), k.anchor().add(0.0D, 0.9D, 0.0D).subtract(facing.multiply(1.6D)), 5, Vec3.ZERO);
                k.sound("minecraft:block.lava.pop", 0.7D, 1.2D);
                k.sound("minecraft:item.trident.riptide_1", 0.4D, 1.6D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.fire.extinguish", 0.3D, 1.6D);
            }
        });
        cues.cue("rising_lunge", 3, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("adapt:dustwave", "minecraft:cloud"), k.anchor(), 0.2D, 1, 0.0D, 0.0D);
                k.ring(k.brush("adapt:gust", "minecraft:cloud"), k.anchor(), 0.5D, 10, 0.15D, 0.02D);
                k.sound("minecraft:entity.breeze.jump", 0.7D, 1.2D);
            }
            if (k.at(2)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.6D, 1.4D);
            }
        });
        cues.cue("sky_duel", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("adapt:swords/closing_ring", "minecraft:cloud").tint(STEEL), k.anchor(), 0.01D, 1, 0.0D, 0.0D);
                k.ring(k.brush("adapt:gust", "minecraft:cloud"), k.anchor(), 0.3D, 10, 0.18D, -0.02D);
                k.sound("minecraft:entity.phantom.flap", 0.5D, 1.4D);
            }
        });
        cues.cue("sky_refill", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.crit", 0.5D, 1.5D);
            }
        });
        cues.cue("stone_splitter", 3, (CueKit k) -> {
            Vec3 facing = k.heading();
            Id type = k.id("block", Id.minecraft("stone"));
            if (k.at(0)) {
                k.disc(k.block(type), k.anchor(), facing, 0.5D, 10, 0.12D, 0.15D);
                k.cone(k.brush("adapt:rock_chip", "minecraft:white_ash"), k.anchor(), facing, 35.0D, 10, 0.2D, 0.45D);
                k.sound("minecraft:block.stone.break", 0.9D, 0.8D);
            }
            if (k.at(2)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.2D);
            }
        });
        cues.cue("paired_lunge", 1, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(0)) {
                k.disc(k.brush("adapt:swords/slash", "minecraft:sweep_attack"), k.anchor(), facing, 0.25D, 1, 0.0D, 0.0D);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), facing, 30.0D, 6, 0.2D, 0.4D);
                k.sound("minecraft:entity.player.attack.strong", 0.6D, 1.2D);
            }
        });
        cues.cue("shared_crescent", 8, (CueKit k) -> {
            Vec3 from = k.vector("from", k.anchor());
            Vec3 path = k.anchor().subtract(from);
            Vec3 facing = path.lengthSquared() < 1.0E-4D ? k.heading() : CueKit.flat(path).normalize();
            if (k.during(0, 7)) {
                double t = k.age() / 7.0D;
                Vec3 at = from.add(path.multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.6D, 0.0D);
                k.arc(k.brush("adapt:swords/crescent", "minecraft:sweep_attack").tint(STEEL), at, facing, 0.4D, 120.0D, 3, 0.0D, 0.0D);
                k.point(k.brush("adapt:steel_spark", "minecraft:crit"), at, Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.6D);
            }
        });
    }

    private static void harvest(CueSet cues) {
        cues.cue("fed_furrows", 20, (CueKit k) -> {
            double radius = Math.max(1.0D, k.number("radius", 3.0D));
            int steps = 8;
            if (k.during(0, steps)) {
                double reach = radius * (k.age() + 1) / (steps + 1);
                k.ring(k.brush("adapt:sprout", "minecraft:happy_villager"), k.at(0.0D, -0.4D, 0.0D), reach, (int) Math.round(6 + reach * 4), 0.0D, 0.02D);
                if (k.every(2)) {
                    k.ring(k.brush("adapt:dustwave", "minecraft:poof"), k.at(0.0D, -0.45D, 0.0D), reach, 6, 0.0D, 0.0D);
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:item.bone_meal.use", 0.6D, 1.0D);
            }
            if (k.at(steps)) {
                k.sound("minecraft:block.azalea.place", 0.5D, 1.3D);
            }
        });
        cues.cue("herb_cutter", 12, (CueKit k) -> flock(k, k.brush("adapt:spore", "minecraft:witch"), k.brush("adapt:pollen", "minecraft:witch"),
                "minecraft:entity.item.pickup", 1.3D));
        cues.cue("weavers_machete", 12, (CueKit k) -> flock(k, k.brush("adapt:thread", "minecraft:wax_on"), k.brush("adapt:sawdust", "minecraft:wax_on"),
                "minecraft:entity.item.pickup", 1.6D));
        cues.cue("jungle_path", 14, (CueKit k) -> flock(k, k.brush("adapt:leaf_fall", "minecraft:composter"), k.brush("adapt:leaf_fall", "minecraft:composter"),
                "minecraft:block.azalea_leaves.break", 1.1D));
        cues.cue("clearing_cut", 12, (CueKit k) -> flock(k, k.brush("adapt:dirt_clod", "minecraft:crit"), k.brush("adapt:swords/glint", "minecraft:crit").tint(STEEL),
                "minecraft:entity.item.pickup", 0.9D));
        cues.cue("trench_machete", 5, (CueKit k) -> {
            if (k.at(4)) {
                k.sound("minecraft:block.rooted_dirt.break", 0.7D, 0.9D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.shovel.flatten", 0.5D, 1.1D);
            }
        });
        cues.cue("kelp_machete", 4, (CueKit k) -> {
            Vec3 facing = k.heading();
            sweep(k, k.brush("adapt:bubble_stream", "minecraft:bubble"), k.anchor(), facing, 1.6D, 160.0D, 0, 4, 5, 0.0D, 0.06D);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.swim", 0.5D, 1.3D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.bubble_column.upwards_inside", 0.5D, 1.2D);
            }
        });
        cues.cue("reaping_machete", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.hoe.till", 0.5D, 1.3D);
            }
            if (k.at(6)) {
                k.sound("minecraft:item.crop.plant", 0.6D, 1.1D);
            }
        });
        cues.cue("flower_oil", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.flowering_azalea.break", 0.5D, 1.3D);
            }
        });
        cues.cue("ruin_whetstone", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.5D, 0.8D);
            }
        });
        cues.cue("storied_blade", 1, (CueKit k) -> {
        });
        cues.cue("heirloom", 16, (CueKit k) -> {
            Vec3 facing = k.heading();
            int notches = Math.max(1, Math.min(10, k.integer("notches", 5)));
            Vec3 hilt = k.anchor().add(CueKit.side(facing).multiply(0.35D));
            Vec3 tip = hilt.add(facing.multiply(1.1D)).add(0.0D, 0.25D, 0.0D);
            if (k.age() < notches) {
                double t = (k.age() + 0.5D) / notches;
                k.point(k.brush("adapt:swords/glint", "minecraft:wax_on").tint(GOLD), hilt.add(tip.subtract(hilt).multiply(t)), Vec3.ZERO);
                k.sound("minecraft:block.note_block.hat", 0.3D, 1.6D + 0.04D * k.age());
            }
        });
        cues.cue("marrow_flow", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bone_block.place", 0.6D, 1.2D);
            }
        });
        cues.cue("stolen_second", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.hat", 0.6D, 1.9D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.note_block.hat", 0.5D, 1.6D);
            }
            if (k.at(7)) {
                k.sound("minecraft:block.note_block.bell", 0.4D, 1.8D);
            }
        });
        cues.cue("rooting_hamstring", 8, (CueKit k) -> {
            if (k.at(7)) {
                k.ring(k.brush("adapt:chrono_ring", "minecraft:reverse_portal"), k.anchor(), 0.1D, 1, 0.0D, 0.0D);
                k.ring(k.brush("adapt:swords/glint", "minecraft:reverse_portal").tint(Rgb.of(0xC8B4FF)), k.anchor(), 0.4D, 8, 0.0D, 0.0D);
                k.sound("minecraft:block.chain.place", 0.6D, 0.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.hat", 0.5D, 0.6D);
            }
        });
    }

    private static void trophies(CueSet cues) {
        cues.cue("pulled_shafts", 9, (CueKit k) -> {
            Vec3 from = k.vector("from", k.anchor());
            int arrows = Math.max(1, Math.min(6, k.integer("arrows", 2)));
            if (k.during(0, 8)) {
                double t = k.age() / 8.0D;
                for (int i = 0; i < arrows; i++) {
                    Vec3 start = from.add(Math.cos(i * 2.1D) * 0.3D, 0.2D * i - 0.2D, Math.sin(i * 2.1D) * 0.3D);
                    Vec3 at = start.add(k.anchor().subtract(start).multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.7D, 0.0D);
                    k.point(k.brush("adapt:fletch", "minecraft:crit"), at, Vec3.ZERO);
                }
            }
            if (k.at(0)) {
                k.sound(Id.minecraft("entity.arrow.hit"), from, 0.5D, 0.6D);
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.item.pickup", 0.5D, 1.2D);
            }
        });
        cues.cue("strip_the_fallen", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_chain", 0.7D, 0.8D);
            }
            if (k.at(9)) {
                k.sound("minecraft:entity.item.pickup", 0.5D, 1.0D);
            }
        });
        cues.cue("trophy_edge", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.player.levelup", 0.3D, 1.8D);
            }
            if (k.at(11)) {
                k.sound("minecraft:item.armor.equip_leather", 0.6D, 1.3D);
            }
        });
        cues.cue("headsmans_due", 3, (CueKit k) -> {
            Vec3 facing = k.heading();
            sweep(k, k.brush("adapt:swords/execute_slash", "minecraft:sweep_attack"), k.anchor(), facing, 0.6D, 160.0D, 0, 2, 2, 0.0D, 0.0D);
            if (k.at(2)) {
                k.sound("minecraft:entity.skeleton.hurt", 0.5D, 0.7D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.7D, 0.6D);
            }
        });
        cues.cue("bleeding_track", 1, (CueKit k) -> {
            Vec3 facing = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("adapt:blood_drop", "minecraft:crit"), k.anchor(), facing, 25.0D, 8, 0.15D, 0.35D);
                k.sound("minecraft:entity.player.attack.strong", 0.5D, 0.9D);
            }
        });
        cues.cue("blood_scent", 11, (CueKit k) -> {
            if (k.at(10)) {
                k.sound("minecraft:entity.wolf.sniff", 0.6D, 1.0D);
            }
        });
        cues.cue("reaping_cyclone", 13, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("adapt:bone_dust", "minecraft:soul"), k.anchor(), 0.4D, 8, 0.05D, 0.02D);
                k.sound("minecraft:block.soul_sand.break", 0.6D, 0.7D);
            }
            if (k.at(12)) {
                k.sound("minecraft:entity.skeleton.ambient", 0.7D, 0.8D);
            }
        });
        cues.cue("cyclone", 12, (CueKit k) -> {
            double radius = Math.max(1.0D, k.number("radius", 3.0D));
            int variant = k.integer("variant", 0);
            int ticks = 8;
            if (k.during(0, ticks - 1)) {
                double reach = radius * (k.age() + 1) / ticks;
                double spin = 50.0D * k.age();
                CueKit.Brush ribbon = variant == 2 ? k.brush("adapt:bubble_stream", "minecraft:bubble") : k.brush("adapt:swords/slash", "minecraft:sweep_attack");
                CueKit.Brush shed = variant == 1 ? k.brush("adapt:ember", "minecraft:flame")
                        : variant == 2 ? k.brush("adapt:tide_glint", "minecraft:splash") : k.brush("adapt:blood_mote", "minecraft:crimson_spore");
                for (int arm = 0; arm < 3; arm++) {
                    Vec3 spoke = CueKit.turn(new Vec3(0.0D, 0.0D, 1.0D), spin + 120.0D * arm);
                    Vec3 tangent = CueKit.turn(spoke, 90.0D);
                    Vec3 edge = k.anchor().add(spoke.multiply(reach)).add(0.0D, 0.9D, 0.0D);
                    k.arc(ribbon, k.at(0.0D, 0.9D, 0.0D), spoke, reach, 35.0D, 2, 0.0D, 0.0D);
                    k.point(shed, edge.subtract(tangent.multiply(0.4D)), tangent.multiply(-0.05D).add(0.0D, variant == 1 ? 0.04D : -0.02D, 0.0D));
                    if (variant == 2) {
                        k.point(k.brush("adapt:bubble_stream", "minecraft:bubble"), edge, spoke.multiply(-0.12D));
                    }
                }
            }
            if (variant == 1 && k.during(2, 10) && k.every(2)) {
                k.ring(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), radius * 0.8D, 10, 0.0D, 0.06D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 1.0D, 0.6D);
            }
            if (k.at(2)) {
                k.sound(variant == 2 ? "minecraft:entity.dolphin.splash" : "minecraft:entity.ender_dragon.flap", 0.5D, 1.2D);
            }
            if (k.at(4)) {
                k.sound(variant == 1 ? "minecraft:item.firecharge.use" : "minecraft:entity.wither.hurt", 0.5D, 1.45D);
            }
        });
    }

    /** Herb, thread or leaf sprites lifting off the cut at {@code from} and streaming to {@code to}, the player. */
    private static void flock(CueKit k, CueKit.Brush first, CueKit.Brush second, String sound, double pitch) {
        Vec3 from = k.vector("from", k.anchor());
        Vec3 to = k.vector("to", k.anchor());
        if (k.at(0)) {
            k.scatter(first, from, 4, 0.4D, 0.04D);
        }
        if (k.during(1, 8)) {
            double t = k.age() / 8.0D;
            for (int i = 0; i < 2; i++) {
                Vec3 start = from.add(Math.cos(i * 3.1D + 0.7D) * 0.4D, 0.0D, Math.sin(i * 3.1D + 0.7D) * 0.4D);
                Vec3 at = start.add(to.subtract(start).multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.5D, 0.0D);
                k.point(i == 0 ? first : second, at, Vec3.ZERO);
            }
        }
        if (k.at(8)) {
            k.sound(Id.parseAdapt(sound), to, 0.4D, pitch);
        }
    }

    private static CueKit.Brush slash(CueKit k) {
        return k.brush("adapt:swords/slash", "minecraft:sweep_attack");
    }

    /** The slice of a left-to-right blade arc that tick {@code age - from} of {@code ticks} reaches. */
    private static void sweep(CueKit k, CueKit.Brush brush, Vec3 center, Vec3 facing, double radius, double span, int from, int ticks,
                              int points, double outward, double up) {
        int index = k.age() - from;
        if (index < 0 || index >= ticks) {
            return;
        }
        double step = span / ticks;
        Vec3 middle = CueKit.turn(CueKit.flat(facing), -span / 2.0D + step * (index + 0.5D));
        k.arc(brush, center, middle, radius, step, points, outward, up);
    }
}
