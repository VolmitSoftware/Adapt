package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.AimArc;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Ranged's coded cues. */
public final class RangedCues {
    private static final Vec3 DOWN = new Vec3(0.0D, -1.0D, 0.0D);
    private static final Rgb SEEKER_RED = new Rgb(200, 30, 50);
    private static final Rgb WARD_VIOLET = new Rgb(170, 110, 255);
    private static final double ARROW_GRAVITY = 0.05D;
    private static final double ARROW_DRAG = 0.99D;
    private static final double FULL_DRAW_SPEED = 3.0D;
    static final double WAKE_CLEARANCE = 2.0D;
    static final double WAKE_FADE = 1.0D;
    static final double WAKE_MAX = 2.5D;
    static final double WAKE_ALPHA = 0.55D;
    static final double FETCH_STRING_REACH = 1.5D;
    static final double DROP_GRAVITY = 0.04D;
    static final double LEAF_GRAVITY = 0.02D;

    private RangedCues() {
    }

    public static void register(CueSet cues) {
        flight(cues);
        impacts(cues);
        returns(cues);
        marks(cues);
        world(cues);
        RangedHitCues.register(cues);
        RangedPairCuesA.register(cues);
        RangedPairCuesB.register(cues);
        RangedPairCuesC.register(cues);
        RangedPairCuesD.register(cues);
        RangedPairCuesE.register(cues);
        RangedPairCuesHerbalism.register(cues);
    }

    private static void flight(CueSet cues) {
        cues.cue("force_wake", 1, (CueKit k) -> {
            Vec3 back = unit(k.motion(), Vec3.ZERO).multiply(-1.0D);
            if (back.lengthSquared() < 1.0E-6D) {
                return;
            }
            double length = Math.min(2.5D, k.number("length", 1.5D));
            GearMeshes.strand(k, 0, GearMeshes.SWIRL, GearMeshes.WHITE, k.anchor().add(back.multiply(length)), k.anchor(), 0.18D, 0.6D, k.age() * 0.3D);
        });
        cues.cue("stormshot", 1, RangedCues::stormshot);
        cues.cue("lunge_shot", 10, (CueKit k) -> {
            if (!k.firstPersonActor()) {
                GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xF0F0F0, k.anchor(), 0.3D, 1.2D, 0, 7);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.crossbow.shoot", 0.8D, 1.9D);
            }
        });
        cues.cue("heavy_release", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.crossbow.loading_end", 0.35D, 0.5D);
                k.sound("minecraft:item.crossbow.shoot", 0.4D, 0.6D);
            }
        });
        cues.cue("heartseeker_release", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.flute", 0.7D, 1.8D);
                k.sound("minecraft:entity.arrow.shoot", 0.6D, 0.7D);
            }
        });
        cues.cue("bundled_volley", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bundle.drop_contents", 0.6D, 1.4D);
                k.sound("minecraft:item.armor.equip_leather", 0.6D, 1.8D);
            }
        });
        cues.cue("horse_archer", 8, (CueKit k) -> {
        });
        cues.cue("wet_fletching", 10, (CueKit k) -> {
        });
        cues.cue("marrow_loose", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.skeleton.shoot", 0.6D, 1.3D);
            }
        });
        cues.cue("trajectory_sight", 1, RangedCues::trajectorySight);
    }

    /** Trajectory Sight: keeps the aim arc up from the archer's own eyes, for the archer alone. */
    static void trajectorySight(CueKit k) {
        if (!k.followsSelf()) {
            return;
        }
        double thrown = k.number("speed", -1.0D);
        double arrow = FULL_DRAW_SPEED * k.number("heavy", 1.0D) * (1.0D + k.number("force", 0.0D));
        AimArc.show(thrown < 0.0D ? arrow : thrown, k.number("drag", ARROW_DRAG),
                k.number("gravity", ARROW_GRAVITY), thrown < 0.0D, k.flag("impact"), k.args());
    }

    /**
     * An arrow passing through a body: a small fletching ring where it went in, a green ring where it came out with two
     * splinters following the arrow on, and, from the second body on, a thin shaft back to where it left the last one.
     */
    static void piercing(CueKit k) {
        Vec3 entry = k.anchor();
        Vec3 exit = k.vector("exit", entry);
        Vec3 from = k.vector("from", null);
        int hits = Math.max(1, k.integer("hits", 1));
        Vec3 dir = unit(exit.subtract(entry), k.look());
        double alpha = 0.9D * GearMeshes.life(k, 1, 8);
        k.mesh(0, WorldMeshes.disc(GearMeshes.SPLAT, entry, 0.03D, 0.09D).axis(dir).segments(12)
                .tint(SkillMaterial.RANGED_FLETCHING.packed()).alpha(alpha));
        k.mesh(1, WorldMeshes.disc(GearMeshes.SPLAT, exit.add(dir.multiply(0.02D)), 0.04D, 0.11D).axis(dir).segments(12)
                .tint(SkillMaterial.RANGED_LIGHT.packed()).alpha(alpha));
        if (from != null) {
            double shaft = 0.75D * Math.max(0.0D, 1.0D - k.age() / 9.0D);
            GearMeshes.strand(k, 2, GearMeshes.STRAND, SkillMaterial.RANGED_FLETCHING.packed(), from, entry, 0.04D, shaft, k.age() * 0.2D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.arrow.hit", 0.8D, Math.min(2.0D, 1.0D + (0.12D * hits)));
        }
        if (k.at(1)) {
            k.cone(k.brush("adapt:ranged/splinter", "minecraft:crit"), exit, dir, 20.0D, 2, 0.06D, 0.12D);
        }
    }

    private static void impacts(CueSet cues) {
        cues.cue("force_hit", 14, (CueKit k) -> {
            int distance = k.integer("distance", 30);
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xF0F4FF, k.anchor(), 0.2D, 1.4D, 0, 9);
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.pling", 0.5D, Math.min(2.0D, 1.2D + (distance / 100.0D)));
            }
        });
        cues.cue("piercing", 14, RangedCues::piercing);
        cues.cue("ricochet", 8, (CueKit k) -> {
            Vec3 dir = unit(k.vector("velocity", Vec3.ZERO), k.look());
            int bounce = Math.max(1, k.integer("bounce", 1));
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), dir, 40.0D, 4, 0.15D, 0.4D);
                k.sound("minecraft:entity.arrow.hit", 0.7D, Math.min(2.0D, 1.2D + (0.1D * bounce)));
            }
        });
        cues.cue("stormshot_hit", 10, RangedCues::stormshotHit);
        cues.cue("heavy_thunk", 12, (CueKit k) -> {
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xD8D0C0, k.anchor(), 0.2D, 0.8D, 0, 8);
            if (k.at(0)) {
                k.sound(Id.adapt("ranged.heavy_thunk"), k.anchor(), 1.0D, 1.0D);

            }
        });
        cues.cue("heartseeker_hit", 14, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", Vec3.ZERO), k.look());
            if (k.at(0)) {
                k.cone(k.dust(SEEKER_RED, 0.8F), k.anchor(), dir, 35.0D, 8, 0.1D, 0.3D);
                k.sound("minecraft:entity.arrow.hit_player", 0.8D, 1.2D);
                k.sound("minecraft:block.amethyst_block.resonate", 0.6D, 0.9D);
            }
        });
        cues.cue("iron_mantlet", 10, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", Vec3.ZERO), k.look());
            Vec3 back = dir.multiply(-1.0D);
            if (k.at(0)) {
                k.cone(k.dust(SkillMaterial.GOLEMANCY_IRON, 0.9F), k.anchor(), back, 55.0D, 6, 0.1D, 0.35D);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), back, 45.0D, 4, 0.2D, 0.45D);
                k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:entity.iron_golem.hurt", 0.7D, 1.4D);
            }
        });
        cues.cue("hot_ricochet", 12, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", Vec3.ZERO), k.look());
            if (k.at(0)) {
                k.cone(k.brush("adapt:ember", "minecraft:small_flame"), k.anchor(), dir, 45.0D, 4, 0.1D, 0.3D);
                k.point(k.brush("adapt:scuff", "minecraft:poof"), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:item.firecharge.use", 0.5D, 1.4D);
                k.sound("minecraft:entity.arrow.hit", 0.5D, 1.3D);
            }
        });
        cues.cue("cleaving_shot", 10, (CueKit k) -> {
            if (k.flag("victim")) {
                if (k.at(0)) {
                    k.cone(k.dust(SkillMaterial.AXES_BARK, 0.9F), k.at(0.0D, 1.0D, 0.0D), Vec3.UP, 70.0D, 4, 0.1D, 0.25D);
                    k.cone(k.brush("adapt:ranged/splinter", "minecraft:crit"), k.at(0.0D, 1.0D, 0.0D), Vec3.UP, 70.0D, 2, 0.1D, 0.2D);
                }
                return;
            }
            Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
            Vec3 from = k.vector("from", k.anchor()).add(0.0D, 1.0D, 0.0D);
            Vec3 dir = unit(chest.subtract(from), k.look());
            if (k.at(0)) {
                k.sound(Id.minecraft("entity.arrow.hit"), from, 0.5D, 1.5D);
            }
            GearMeshes.slash(k, 0, GearMeshes.WHITE, chest, GearMeshes.lean(dir, 30.0D), dir, 0.8D, 100.0D, 90.0D, 2, 7);
            if (k.at(2)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.6D, 1.4D);
            }
        });
        cues.cue("avenging_shot", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.dust(SEEKER_RED, 0.8F), k.at(0.0D, 1.0D, 0.0D), 5, 0.15D, 0.3D);
                k.scatter(k.brush("adapt:steel_spark", "minecraft:crit"), k.at(0.0D, 1.0D, 0.0D), 4, 0.15D, 0.3D);
                k.sound("minecraft:block.anvil.land", 0.45D, 1.7D);
            }
            if (k.flag("mend")) {
                Vec3 golem = k.vector("golem", k.anchor());
                if (k.at(1)) {
                    k.scatter(k.dust(SkillMaterial.GOLEMANCY_IRON, 0.9F), golem.add(0.0D, 0.6D, 0.0D), 4, 0.35D, 0.04D);
                    k.scatter(k.brush("minecraft:heart", "minecraft:heart"), golem.add(0.0D, 0.6D, 0.0D), 3, 0.35D, 0.03D);
                }
                if (k.at(2)) {
                    k.sound(Id.minecraft("entity.iron_golem.repair"), golem, 0.4D, 1.6D);
                }
            }
        });
        cues.cue("bare_draw", 8, (CueKit k) -> {
            if (k.at(0)) {
                double strength = Math.max(0.2D, Math.min(1.0D, k.number("bonus", 0.5D)));
                k.sound("minecraft:block.glass.break", 0.3D + (0.3D * strength), 1.4D + (0.4D * strength));
            }
        });
        cues.cue("disarming_shot", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.at(0.0D, 1.1D, 0.0D), Vec3.UP, 70.0D, 5, 0.15D, 0.35D);
                k.sound("minecraft:block.chain.hit", 0.7D, 1.5D);
            }
            if (k.at(1)) {
                k.sound("minecraft:entity.item.break", 0.4D, 1.6D);
            }
        });
        cues.cue("hamstring_shot", 30, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:ranged/splinter", "minecraft:crit"), k.at(0.0D, 0.4D, 0.0D), DOWN, 70.0D, 4, 0.08D, 0.18D);
                k.sound("minecraft:entity.arrow.hit", 0.6D, 0.7D);
            }
            if (k.at(1)) {
                k.sound("minecraft:entity.player.attack.knockback", 0.4D, 0.6D);
            }
        });
        cues.cue("juggling_shot", 8, (CueKit k) -> {
            Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
            if (k.at(0)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), chest, Vec3.ZERO);
                k.cone(k.brush("adapt:knuckle_spark", "minecraft:crit"), chest, Vec3.UP, 80.0D, 4, 0.1D, 0.25D);
                k.sound("minecraft:entity.player.attack.crit", 0.7D, 1.4D);
                k.sound("minecraft:entity.player.attack.strong", 0.4D, 1.6D);
            }
        });
        cues.cue("weak_spot", 8, (CueKit k) -> {
            Vec3 spot = k.at(0.0D, 1.1D, 0.0D);
            if (k.at(0)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), spot, Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.crit", 0.7D, 1.6D);
                k.sound("minecraft:block.amethyst_block.hit", 0.5D, 1.8D);
            }
        });
        cues.cue("ward_breaker", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:ranged/glass_crack", "minecraft:crit").tint(WARD_VIOLET), k.at(0.0D, 1.0D, 0.0D), 6, 0.2D, 0.2D);
                k.sound("minecraft:block.amethyst_block.break", 0.7D, 1.4D);
            }
        });
        cues.cue("splitting_arrows", 10, (CueKit k) -> {
            if (!k.at(0)) {
                return;
            }
            if (k.flag("shield")) {
                Vec3 side = CueKit.side(k.look());
                Vec3 shield = k.at(0.0D, 1.1D, 0.0D).add(CueKit.flat(k.look()).multiply(0.5D));
                k.cone(k.brush("adapt:ranged/splinter", "minecraft:crit"), shield, side, 25.0D, 4, 0.15D, 0.3D);
                k.cone(k.brush("adapt:ranged/splinter", "minecraft:crit"), shield, side.multiply(-1.0D), 25.0D, 4, 0.15D, 0.3D);
                k.sound("minecraft:item.shield.break", 0.6D, 1.2D);
                return;
            }
            int stacks = Math.min(5, k.integer("stacks", 1));
            Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
            k.cone(k.dust(SkillMaterial.AXES_STEEL, 0.9F), chest, CueKit.flat(k.look()).multiply(-1.0D), 60.0D, 3 + stacks, 0.1D, 0.3D);
            k.cone(k.brush("adapt:ranged/splinter", "minecraft:crit"), chest, Vec3.UP, 50.0D, 1 + stacks, 0.1D, 0.25D);
            k.sound("minecraft:item.armor.equip_iron", 0.6D, 0.7D);
        });
        cues.cue("softening_shot", 10, (CueKit k) -> {
            int stacks = Math.max(1, k.integer("stacks", 2));
            if (!k.at(0)) {
                return;
            }
            if (k.flag("cash")) {
                k.scatter(k.brush("adapt:blood_mote", "minecraft:damage_indicator"), k.at(0.0D, 1.0D, 0.0D), 4, 0.4D, 0.1D);
                k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.8D);
                return;
            }
            for (int i = 0; i < Math.min(5, stacks); i++) {
                k.point(k.brush("adapt:ranged/bruise", "minecraft:witch"),
                        k.at(k.gauss(0.25D), 0.5D + (k.random().nextDouble() * 1.1D), k.gauss(0.25D)), Vec3.ZERO);
            }
            k.sound("minecraft:entity.player.attack.weak", 0.5D, 0.8D);
            k.sound("minecraft:block.wool.hit", 0.4D, 0.9D);
        });
        cues.cue("steady_aim", 10, (CueKit k) -> {
            if (k.at(0)) {
                int stacks = Math.max(1, k.integer("stacks", 1));
                k.sound("minecraft:item.crossbow.loading_end", 0.4D, 1.4D + (0.1D * Math.min(5, stacks)));
            }
        });
        cues.cue("skull_arrow", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:soul_wisp", "minecraft:soul"), k.anchor(), 6, 0.3D, 0.12D);
                k.sound("minecraft:entity.wither.shoot", 0.6D, 1.0D);
                k.sound("minecraft:entity.generic.explode", 0.4D, 1.4D);
            }
        });
        cues.cue("trip_shot", 10, RangedCues::tripShot);
        cues.cue("disenchanting_shot", 18, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.6D, 0.8D);
            }
            if (k.at(14)) {
                k.scatter(k.brush("adapt:glyph", "minecraft:enchant"), k.anchor(), 3, 0.15D, 0.03D);
                k.sound("minecraft:item.book.put", 0.8D, 1.0D);
                k.sound("minecraft:item.book.page_turn", 0.6D, 1.3D);
            }
        });
    }

    private static void returns(CueSet cues) {
        cues.cue("fetch", 6, RangedCues::fetch);
        cues.cue("marrow_arrows", 12, (CueKit k) -> {
            Vec3 source = k.at(0.0D, 1.0D, 0.0D);
            Vec3 drinker = k.entity("drinker");
            if (k.at(0)) {
                k.sound("minecraft:entity.skeleton.hurt", 0.5D, 0.8D);
            }
            if (drinker == null) {
                return;
            }
            Vec3 target = drinker.add(0.0D, 1.0D, 0.0D);
            Vec3 span = target.subtract(source);
            if (k.during(0, 6)) {
                k.point(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), source.add(span.multiply(k.age() / 8.0D)),
                        unit(span, Vec3.UP).multiply(0.25D));
            }
            if (k.at(8)) {
                k.sound(Id.minecraft("entity.generic.drink"), drinker, 0.4D, 1.4D);
            }
        });
        cues.cue("quiver_craft", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.crossbow.loading_middle", 0.5D, 1.4D);
            }
            if (k.at(7)) {
                k.sound("minecraft:entity.villager.work_fletcher", 0.6D, 1.0D);
            }
        });
        cues.cue("rift_fetch", 12, (CueKit k) -> {
            if (k.during(0, 6)) {
                GearMeshes.face(k, 0, GearMeshes.VEIL, 0xA060E0, k.at(0.0D, 0.3D, 0.0D), Vec3.UP, 0.0D, 0.5D * (1.0D - (k.age() / 7.0D)), k.age() * 0.3D, 0.9D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.ender_chest.open", 0.5D, 1.4D);
            }
        });
        cues.cue("rift_side", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.end_portal_frame.fill", 0.4D, 1.6D);
            }
            if (k.at(12)) {
                k.sound("minecraft:block.ender_chest.close", 0.4D, 1.4D);
            }
        });
        cues.cue("stone_recovery", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.hit", 0.6D, 1.6D);
            }
            if (k.at(3)) {
                k.sound("minecraft:entity.item.pickup", 0.3D, 1.6D);
            }
        });
        cues.cue("kept_tips", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.fill", 0.4D, 1.6D);
            }
        });
    }

    private static void marks(CueSet cues) {
        cues.cue("floaters", 24, RangedCues::floaters);
        cues.cue("pin_tether", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.at(0.0D, 0.05D, 0.0D), Vec3.ZERO);
                k.sound("minecraft:block.bell.use", 0.9D, 0.5D);
                k.sound("minecraft:block.chain.place", 0.6D, 0.8D);
            }
        });
        cues.cue("anchor_lodge", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.at(0.0D, 0.05D, 0.0D), Vec3.ZERO);
                k.sound("minecraft:block.chain.place", 0.8D, 0.7D);
            }
            if (k.at(1)) {
                k.sound("minecraft:entity.arrow.hit", 0.6D, 0.6D);
            }
        });
        cues.cue("anchor_shot", 12, (CueKit k) -> {
            Vec3 from = k.vector("from", k.anchor()).add(0.0D, 1.0D, 0.0D);
            Vec3 spot = k.at(0.0D, 1.0D, 0.0D);
            Vec3 pull = unit(spot.subtract(from), Vec3.UP);
            GearMeshes.streak(k, 0, GearMeshes.STRAND, 0x9050D8, from, spot, 0.08D, 0, 8);
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.6D, 0.5D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.chain.hit", 0.7D, 0.8D);
            }
        });
        cues.cue("barbed_arrows", 60, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:blood_mote", "minecraft:damage_indicator"), k.at(0.0D, 1.0D, 0.0D), Vec3.UP, 60.0D, 4, 0.02D, 0.06D);
                k.sound("minecraft:entity.arrow.hit", 0.6D, 0.7D);
            }
            if (k.at(1)) {
                k.sound("minecraft:block.sweet_berry_bush.break", 0.4D, 1.3D);
            }
        });
        cues.cue("marking_shot", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.growl", 0.5D, 1.2D);
                k.sound("minecraft:entity.arrow.hit_player", 0.4D, 1.4D);
            }
        });
        cues.cue("spotted_pin", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.at(0.0D, 0.05D, 0.0D), Vec3.ZERO);
                k.cone(k.brush("adapt:rock_chip", "minecraft:white_ash"), k.anchor(), Vec3.UP, 70.0D, 3, 0.08D, 0.18D);
                k.sound("minecraft:entity.arrow.hit", 0.7D, 0.6D);
                k.sound("minecraft:block.chain.place", 0.5D, 1.2D);
            }
        });
        cues.cue("silent_shot", 8, (CueKit k) -> {
        });
        cues.cue("sinker_arrows", 60, (CueKit k) -> {
            GearMeshes.crown(k, 0, GearMeshes.SPLASH, GearMeshes.WHITE, k.at(0.0D, 0.6D, 0.0D), 0.2D, 0.8D, 0.6D, 0, 9);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.splash", 0.5D, 0.7D);
                k.sound("minecraft:block.bubble_column.whirlpool_inside", 0.4D, 0.8D);
            }
        });
        cues.cue("air_draw", 10, RangedCues::airDraw);
        cues.cue("air_draw_refill", 12, RangedCues::airDrawRefill);
        cues.cue("air_draw_hover", 1, RangedCues::airDrawHover);
    }

    private static void world(CueSet cues) {
        cues.cue("web_splat", 14, (CueKit k) -> {
            CueKit.Brush strand = k.brush("adapt:web_strand", "minecraft:white_ash");
            for (int spoke = 0; spoke < 6; spoke++) {
                Vec3 out = CueKit.turn(new Vec3(0.8D, 0.0D, 0.0D), spoke * 60.0D + 15.0D);
                GearMeshes.streak(k, spoke, GearMeshes.STRAND, 0xF4F4F0, k.at(0.0D, 0.05D, 0.0D), k.at(0.0D, 0.05D, 0.0D).add(out), 0.03D, 0, 14);
            }
            GearMeshes.shock(k, 6, GearMeshes.RIPPLE, 0xF4F4F0, k.anchor(), 0.5D, 0.7D, 0, 14);
            if (k.at(0)) {
                k.cone(strand, k.anchor(), Vec3.UP, 60.0D, 5, 0.08D, 0.2D);
                k.sound("minecraft:block.wool.place", 0.9D, 0.7D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.cobweb.place", 0.7D, 1.0D);
            }
        });
        cues.cue("vial_arrow", 16, (CueKit k) -> {
            double radius = k.number("radius", 2.0D);
            if (k.at(0)) {
                k.scatter(k.brush("adapt:ranged/glass_crack", "minecraft:crit"), k.anchor(), 6, 0.1D, 0.3D);
                k.sound("minecraft:entity.splash_potion.break", 0.8D, 1.0D);
                k.sound("minecraft:block.glass.break", 0.4D, 1.6D);
            }
            GearMeshes.shock(k, 0, GearMeshes.RIPPLE, k.color("color", Rgb.of(0xB8A0E0)).packed(), k.anchor(), radius * 0.2D, radius * 0.7D, 3, 12);
        });
        cues.cue("arrow_pearl", 14, (CueKit k) -> {
            GearMeshes.shock(k, 0, GearMeshes.VEIL, 0x9050D8, k.anchor(), 1.0D, 0.2D, 0, 10);
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.7D, 1.2D);
            }
            if (k.at(4)) {
                k.sound("minecraft:item.chorus_fruit.teleport", 0.5D, 1.5D);
            }
        });
        cues.cue("recoil_hop", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:gust", "minecraft:cloud"), k.anchor(), DOWN, 30.0D, 6, 0.2D, 0.45D);
                k.sound("minecraft:entity.firework_rocket.launch", 0.6D, 1.2D);
                k.sound("minecraft:entity.arrow.shoot", 0.5D, 0.7D);
            }
        });
        cues.cue("brush_shot", 14, RangedCues::brushShot);
        cues.cue("reroll_shot", 12, RangedCues::rerollShot);
        cues.cue("bramble_arrow", 12, RangedCues::brambleArrow);
        cues.cue("ricochet_bolt_bounce", 12, RangedCues::ricochetBounce);
        cues.cue("mining_arrow", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:rock_chip", "minecraft:white_ash"), k.anchor(), 4, 0.1D, 0.2D);
            }
            if (k.at(0) || k.at(2) || k.at(4)) {
                k.sound("minecraft:block.stone.hit", 0.6D, 1.2D - (0.05D * k.age()));
            }
        });
        cues.cue("skipping_shot", 10, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", Vec3.ZERO), k.look());
            if (k.at(0)) {
                k.point(k.brush("adapt:ranged/splash_ring", "minecraft:splash"), k.anchor(), Vec3.ZERO);
                k.cone(k.brush("adapt:spring", "minecraft:splash"), k.anchor(), dir.add(Vec3.UP).normalize(), 30.0D, 4, 0.15D, 0.3D);
                k.sound("minecraft:entity.fishing_bobber.splash", 0.6D, 1.5D);
            }
        });
        cues.cue("golden_catch", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:ranged/weak_glint", "minecraft:wax_off"), k.anchor(), 3, 0.2D, 0.02D);
                k.sound("minecraft:item.armor.equip_gold", 0.7D, 1.2D);
            }
            if (k.at(4)) {
                k.sound("minecraft:entity.piglin.admiring_item", 0.8D, 1.0D);
            }
        });
        cues.cue("golden_shot", 16, (CueKit k) -> {
            GearMeshes.swirl(k, 0, GearMeshes.SWIRL, 0xFFD24A, k.anchor(), Vec3.UP, 0.6D - 0.2D * k.progress(), 2.2D, k.age() * 0.35D,
                    GearMeshes.life(k, 3, 6));
            if (k.at(0)) {
                k.sound("minecraft:entity.piglin.celebrate", 0.7D, 1.0D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.4D);
            }
        });
    }

    /**
     * Stormshot's wake: a long pale strand behind the arrow paling to fletching green at its tail, cut where it comes
     * within {@link #WAKE_CLEARANCE} of this client's camera and faded in over the block after that.
     */
    static void stormshot(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.arrow.shoot", 0.5D, 0.75D);
        }
        Vec3 back = unit(k.motion(), Vec3.ZERO).multiply(-1.0D);
        if (back.lengthSquared() < 1.0E-6D) {
            return;
        }
        Vec3 head = k.anchor();
        Vec3 tail = head.add(back.multiply(wakeLength(k.integer("level", 1))));
        double alpha = WAKE_ALPHA;
        CueKit.Camera camera = k.camera();
        if (camera != null) {
            Vec3 eye = camera.position();
            alpha *= RangedArt.clamp((head.subtract(eye).length() - WAKE_CLEARANCE) / WAKE_FADE);
            tail = RangedArt.clip(head, tail, eye, WAKE_CLEARANCE);
        }
        if (tail == null || alpha <= 0.0D) {
            return;
        }
        RangedArt.twoTone(k, 0, GearMeshes.SWIRL, head, tail, RangedArt.FLETCHING, RangedArt.LIGHT, 0.14D, alpha, k.age() * 0.3D);
    }

    /** Length of Stormshot's wake at {@code level}: 1.6 blocks and 0.2 more a level, at most 2.5. */
    static double wakeLength(int level) {
        return Math.min(WAKE_MAX, 1.6D + 0.2D * Math.max(0, level));
    }

    /**
     * Air punched out of the far side of a body the Stormshot arrow passed through: a ring across the arrow's path that
     * widens as it leaves and a short wake stub, with a hard thud that steps up for each body.
     */
    static void stormshotHit(CueKit k) {
        Vec3 direction = unit(k.vector("direction", Vec3.ZERO), k.look());
        Vec3 exit = k.vector("exit", k.anchor());
        int hits = Math.max(1, k.integer("hits", 1));
        if (k.at(0)) {
            k.sound(Id.minecraft("item.trident.hit"), exit, 0.5D, Math.min(1.6D, 1.0D + 0.1D * hits));
        }
        if (k.age() <= 6) {
            double share = k.age() / 6.0D;
            double radius = 0.15D + 0.45D * share;
            Vec3 center = exit.add(direction.multiply(0.3D * share));
            RangedArt.ring(k, 0, center, direction, Math.max(0.0D, radius - 0.06D), radius, RangedArt.FLETCHING, RangedArt.LIGHT,
                    0.5D * (1.0D - share));
        }
        if (k.age() <= 4) {
            RangedArt.twoTone(k, 2, GearMeshes.SWIRL, exit, exit.add(direction), RangedArt.FLETCHING, RangedArt.LIGHT, 0.1D,
                    0.4D * (1.0D - k.age() / 4.0D), k.age() * 0.3D);
        }
    }

    /** Trip Shot set off: two low smoke tongues spread along the trap's top face and drift up as they thin. */
    static void tripShot(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.tripwire.click_on", 0.6D, 1.4D);
        }
        double strength = 0.4D * Math.min(1.0D, (k.age() + 1.0D)) * RangedArt.clamp((10.0D - k.age()) / 6.0D);
        if (strength <= 0.0D) {
            return;
        }
        Vec3 heading = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), Math.floorMod(k.seed(), 180L));
        double rise = 0.05D * k.progress();
        int tint = GearMeshes.rgb(blend(SkillMaterial.STEALTH_SMOKE, SkillMaterial.STEALTH_WOOL, k.progress()));
        for (int tongue = 0; tongue < 2; tongue++) {
            Vec3 out = heading.multiply(tongue == 0 ? 1.0D : -1.0D);
            Vec3[] points = {Vec3.ZERO, out.multiply(0.18D).add(0.0D, rise * 0.5D, 0.0D), out.multiply(0.35D).add(0.0D, rise, 0.0D)};
            k.mesh(tongue, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, new double[]{0.08D, 0.07D, 0.04D})
                    .tint(tint).alpha(strength));
        }
    }

    /** A fetched drop's line twitching taut: a thin string off the drop toward the archer's hand that reels in short. */
    static void fetch(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.fishing_bobber.retrieve", 0.35D, 1.4D + k.gauss(0.05D));
        }
        Vec3 from = k.anchor();
        Vec3 toward = k.vector("to", from.add(0.0D, 1.0D, 0.0D)).subtract(from);
        double reach = Math.min(FETCH_STRING_REACH, toward.length()) * (1.0D - k.age() / 6.0D);
        if (reach < 0.05D) {
            return;
        }
        GearMeshes.rope(k, 0, from, from.add(unit(toward, Vec3.UP).multiply(reach)), 0.05D, 0.02D,
                0.55D * (1.0D - k.age() / 6.0D), RangedArt.FLETCHING);
    }

    /** Floaters: a pale air ring with a green rim kicked out under the struck body, widening as it lifts. */
    static void floaters(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.phantom.flap", 0.4D, 1.6D);
        }
        if (k.age() > 20) {
            return;
        }
        double share = k.age() / 20.0D;
        double grow = 0.1D * Math.max(0, k.integer("amp", 0));
        double outer = 0.45D + grow + 0.3D * share;
        double drop = 0.05D - 0.15D * Math.min(1.0D, k.age() / 4.0D);
        double alpha = 0.45D * Math.min(1.0D, (k.age() + 1.0D) / 2.0D) * RangedArt.clamp((20.0D - k.age()) / 10.0D);
        RangedArt.ring(k, 0, k.at(0.0D, drop, 0.0D), Vec3.UP, Math.max(0.0D, outer - 0.12D), outer,
                SkillMaterial.AGILITY_AIR.packed(), RangedArt.LIGHT, alpha);
    }

    /** Air Draw's boosted release: a puff of air pressed out flat under the feet. */
    static void airDraw(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.wool.step", 0.4D, 1.3D);
        }
        if (k.age() > 8) {
            return;
        }
        double share = k.age() / 8.0D;
        double alpha = 0.35D * Math.min(1.0D, k.age() + 1.0D) * RangedArt.clamp((8.0D - k.age()) / 6.0D);
        k.mesh(0, WorldMeshes.disc(RangedArt.GUST, k.at(0.0D, 0.05D, 0.0D), 0.0D, 0.4D + 0.4D * share).segments(24)
                .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(alpha));
    }

    /** Skyrunner refilled by an air hit: a small air ring with a leather edge under the feet and two straps flicking out. */
    static void airDrawRefill(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_leather", 0.5D, 1.4D);
        }
        double share = Math.min(1.0D, k.age() / 10.0D);
        double outer = 0.3D + 0.6D * share;
        Vec3 center = k.at(0.0D, 0.05D + 0.2D * share, 0.0D);
        RangedArt.ring(k, 0, center, Vec3.UP, Math.max(0.0D, outer - 0.08D), outer, SkillMaterial.AGILITY_AIR.packed(),
                SkillMaterial.AGILITY_LEATHER.packed(), 0.3D * (1.0D - share));
        if (k.age() <= 10) {
            for (int strap = 0; strap < 2; strap++) {
                Vec3 out = CueKit.turn(k.heading(), strap == 0 ? 90.0D : -90.0D);
                Vec3 at = center.add(out.multiply(outer + 0.05D)).add(0.0D, 0.05D * share, 0.0D);
                k.mesh(2 + strap, WorldMeshes.card(MeshArt.BAND, at, new double[]{0.075D, 0.075D}, new double[]{0.02D, -0.02D}).axis(out).across(Vec3.UP)
                        .tint(SkillMaterial.AGILITY_LEATHER.packed()).alpha(0.8D * (1.0D - share)));
            }
        }
    }

    /** Air Draw's slowed fall: two pale streamers trailing under the feet for as long as the server holds the attach. */
    static void airDrawHover(CueKit k) {
        Vec3 motion = k.motion();
        Vec3 level = CueKit.flat(motion);
        Vec3 trail = level.length() < 0.05D ? new Vec3(0.0D, -1.0D, 0.0D) : unit(level.multiply(-1.0D).add(0.0D, -1.0D, 0.0D), DOWN);
        double alpha = 0.3D * k.envelope(4, 0);
        Vec3 side = CueKit.side(level.lengthSquared() < 1.0E-6D ? k.heading() : level);
        for (int ribbon = 0; ribbon < 2; ribbon++) {
            Vec3 root = side.multiply(ribbon == 0 ? 0.15D : -0.15D);
            double sway = 0.05D * Math.sin(k.age() * 0.5D + ribbon * Math.PI);
            Vec3 middle = root.add(trail.multiply(0.3D)).add(side.multiply(sway * 0.5D));
            Vec3 end = root.add(trail.multiply(0.6D)).add(side.multiply(sway));
            k.mesh(ribbon, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), new Vec3[]{root, middle, end}, new double[]{0.05D, 0.04D, 0.02D})
                    .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(alpha));
        }
    }

    /**
     * A ricochet off a block face: chips of the struck block spit off the face along the reflection and settle, a short
     * streak shows the new heading and a scuff is left on the face, with the block's own hit sound and an arrow hit.
     */
    static void ricochetBounce(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 face = unit(k.vector("face", Vec3.UP), Vec3.UP);
        Vec3 direction = unit(k.vector("direction", face), face);
        Id block = k.id("block", Id.minecraft("stone"));
        int count = Math.max(1, k.integer("count", 1));
        if (k.at(0)) {
            k.sound(k.id("sound", Id.minecraft("block.stone.hit")), at, 0.6D, 1.0D);
            k.sound(Id.minecraft("entity.arrow.hit"), at, 0.5D, Math.min(2.0D, 1.2D + 0.1D * count));
        }
        double floorY = k.ground().y();
        TradeArt.chipsOut(k, 0, at, direction, block, TradeArt.Chips.settle(3, 0.2D, 0.0D, floorY).spread(35.0D)
                .size(0.08D, 0.12D).gravity(DROP_GRAVITY), k.age(), 12);
        if (k.age() <= 4) {
            RangedArt.twoTone(k, 4, GearMeshes.STRAND, at, at.add(direction), RangedArt.FLETCHING, RangedArt.LIGHT, 0.05D,
                    1.0D - k.age() / 4.0D, 0.0D);
        }
        if (k.age() <= 10) {
            k.mesh(6, RangedArt.square(TradeArt.blockTexture(block), at.add(face.multiply(0.01D)), face, 0.25D)
                    .tint(0xB3B3B3).alpha(0.5D * (1.0D - k.age() / 10.0D)));
        }
    }

    /** Brush Shot: the buried block's top is brushed off in skittering grains and one cyan glint marks the find leaving. */
    static void brushShot(CueKit k) {
        Id block = k.id("block", Id.minecraft("sand"));
        boolean gravel = block.path().contains("gravel");
        if (k.at(0) || k.at(3) || k.at(6)) {
            k.sound(gravel ? "minecraft:item.brush.brushing.gravel" : "minecraft:item.brush.brushing.sand", 0.6D, 1.0D + (0.05D * k.age()));
        }
        TradeArt.chipsOut(k, 0, k.anchor(), Vec3.UP, block, TradeArt.Chips.scatter(4, 0.06D, 0.04D, k.anchor().y()), k.age(), 10);
        GearMeshes.glint(k, 4, SkillMaterial.DISCOVERY_GLINT.packed(), k.at(0.0D, 0.15D, 0.0D), 0.3D, 9, 5);
        if (k.at(9)) {
            k.sound(gravel ? "minecraft:block.suspicious_gravel.break" : "minecraft:block.suspicious_sand.break", 0.7D, 1.0D);
        }
    }

    /** Reroll Shot: a ring of violet ink runes turns on the table top and green experience glints lift off the book. */
    static void rerollShot(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.6D, 1.0D);
        }
        if (k.at(3)) {
            k.sound("minecraft:item.book.page_turn", 0.5D, 1.2D);
        }
        if (k.age() <= 10) {
            double share = k.age() / 10.0D;
            double alpha = 0.6D * Math.min(1.0D, (k.age() + 1.0D) / 2.0D) * RangedArt.clamp((10.0D - k.age()) / 5.0D);
            k.mesh(0, WorldMeshes.disc(RangedArt.GLYPH_RING, k.at(0.0D, 0.02D, 0.0D), 0.25D, 0.35D + 0.2D * share).segments(24)
                    .turn(share * Math.PI * 0.5D).tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(alpha));
        }
        for (int glint = 0; glint < 3; glint++) {
            GearMeshes.glint(k, 1 + glint, SkillMaterial.ENCHANTING_EXPERIENCE.packed(),
                    k.at(0.15D * (glint - 1), 0.3D + 0.1D * glint, 0.0D), 0.15D, 2 + 2 * glint, 5);
        }
    }

    /** Bramble Arrow: leaves torn off the bush bursting round the struck legs flutter out and settle on the ground. */
    static void brambleArrow(CueKit k) {
        if (k.at(0) && k.flag("bush")) {
            k.sound("minecraft:block.sweet_berry_bush.place", 0.7D, 0.9D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.grass.place", 0.5D, 1.2D);
        }
        double floorY = k.ground().y();
        double fade = RangedArt.clamp((12.0D - k.age()) / 6.0D);
        for (int leaf = 0; leaf < 4; leaf++) {
            Vec3 out = CueKit.turn(new Vec3(0.08D, 0.12D, 0.0D), leaf * 90.0D + 45.0D);
            Vec3 at = RangedArt.tossed(k.anchor(), out, LEAF_GRAVITY, floorY + 0.01D, k.age());
            k.mesh(leaf, RangedArt.square(RangedArt.LEAVES, at, at.y() <= floorY + 0.011D ? Vec3.UP : CueKit.flat(out).add(Vec3.UP), 0.14D)
                    .tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(0.9D * fade));
        }
    }

    static Rgb blend(Rgb from, Rgb to, double share) {
        double t = RangedArt.clamp(share);
        return new Rgb((int) Math.round(from.red() + (to.red() - from.red()) * t),
                (int) Math.round(from.green() + (to.green() - from.green()) * t),
                (int) Math.round(from.blue() + (to.blue() - from.blue()) * t));
    }

    private static Vec3 unit(Vec3 vector, Vec3 fallback) {
        return vector == null || vector.lengthSquared() < 1.0E-9D ? fallback : vector.normalize();
    }
}
