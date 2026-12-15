package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.AimArc;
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

    private RangedCues() {
    }

    public static void register(CueSet cues) {
        flight(cues);
        impacts(cues);
        returns(cues);
        marks(cues);
        world(cues);
        RangedHitCues.register(cues);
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
        cues.cue("stormshot", 1, (CueKit k) -> {
            Vec3 back = unit(k.motion(), Vec3.ZERO).multiply(-1.0D);
            if (k.at(0)) {
                k.sound("minecraft:entity.lightning_bolt.thunder", 0.1D, 1.8D);
            }
            if (back.lengthSquared() < 1.0E-6D) {
                return;
            }
            jagged(k, 0, k.anchor(), k.anchor().add(back.multiply(1.2D)), 3, 0.15D, 0.9D);
        });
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
        cues.cue("replayed_shot", 20, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.set_spawn", 0.4D, 1.8D);
            }
        });
        cues.cue("bash_shot", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.5D, 1.6D);
                k.sound("minecraft:entity.arrow.shoot", 0.6D, 0.8D);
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
        cues.cue("running_release", 8, (CueKit k) -> {
        });
        cues.cue("scarecrow_stance", 10, (CueKit k) -> {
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

    private static void impacts(CueSet cues) {
        cues.cue("force_hit", 14, (CueKit k) -> {
            int distance = k.integer("distance", 30);
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xF0F4FF, k.anchor(), 0.2D, 1.4D, 0, 9);
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.pling", 0.5D, Math.min(2.0D, 1.2D + (distance / 100.0D)));
            }
        });
        cues.cue("piercing", 10, (CueKit k) -> {
            Vec3 exit = k.vector("exit", k.anchor());
            int hits = Math.max(2, k.integer("hits", 2));
            Vec3 dir = unit(exit.subtract(k.anchor()), k.look());
            if (k.at(0)) {
                k.sound("minecraft:entity.arrow.hit", 0.8D, Math.min(2.0D, 1.0D + (0.12D * hits)));
            }
            if (k.at(1)) {
                k.cone(k.brush("adapt:ranged/splinter", "minecraft:crit"), exit, dir, 30.0D, 4, 0.12D, 0.3D);
                k.sound(Id.minecraft("block.wood.break"), exit, 0.4D, 1.6D);
            }
        });
        cues.cue("ricochet", 8, (CueKit k) -> {
            Vec3 dir = unit(k.vector("velocity", Vec3.ZERO), k.look());
            int bounce = Math.max(1, k.integer("bounce", 1));
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), dir, 40.0D, 4, 0.15D, 0.4D);
                k.sound("minecraft:entity.arrow.hit", 0.7D, Math.min(2.0D, 1.2D + (0.1D * bounce)));
            }
        });
        cues.cue("stormshot_hit", 10, (CueKit k) -> {
            double strength = GearMeshes.flare(GearMeshes.window(k, 0, 8));
            for (int i = 0; i < 3; i++) {
                Vec3 out = CueKit.turn(new Vec3(0.9D, 0.35D * (i - 1), 0.0D), i * 120.0D + 30.0D);
                jagged(k, i * 3, k.anchor(), k.anchor().add(out), 3, 0.12D, k.age() < 8 ? strength : 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.lightning_bolt.impact", 0.3D, 1.8D);
            }
        });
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
        cues.cue("bank_shot_walls", 10, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", Vec3.ZERO), Vec3.UP);
            int bounces = Math.max(1, k.integer("bounces", 1));
            if (k.at(0)) {
                k.cone(k.brush("adapt:rock_chip", "minecraft:white_ash"), k.anchor(), dir, 45.0D, 4, 0.1D, 0.25D);
                k.sound("minecraft:block.stone.hit", 0.7D, 1.4D);
                k.sound("minecraft:entity.arrow.hit", 0.5D, Math.min(2.0D, 1.2D + (0.15D * bounces)));
            }
        });
        cues.cue("golem_ricochet", 10, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", Vec3.ZERO), k.look());
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), dir, 50.0D, 5, 0.2D, 0.45D);
                k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:entity.iron_golem.hurt", 0.5D, 1.6D);
                k.sound("minecraft:block.anvil.land", 0.3D, 2.0D);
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
                k.scatter(k.brush("adapt:steel_spark", "minecraft:crit"), k.at(0.0D, 1.0D, 0.0D), 5, 0.15D, 0.3D);
                k.sound("minecraft:block.anvil.land", 0.45D, 1.7D);
            }
            if (k.at(2)) {
                k.sound("minecraft:block.anvil.place", 0.35D, 1.9D);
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
            k.sound("minecraft:block.chain.break", 0.4D, 0.9D + (0.1D * Math.min(5, k.integer("stacks", 1))));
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
            k.sound("minecraft:entity.slime.squish_small", 0.4D, 0.8D);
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
        cues.cue("trip_shot", 6, (CueKit k) -> {
            jagged(k, 0, k.anchor(), k.anchor().add(0.3D, 0.7D, 0.2D), 3, 0.1D, GearMeshes.flare(GearMeshes.window(k, 0, 6)));
            if (k.at(0)) {
                k.sound("minecraft:block.tripwire.click_on", 0.6D, 1.4D);
            }
        });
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
        cues.cue("fetch", 12, (CueKit k) -> {
            Vec3 to = k.vector("to", k.anchor().add(0.0D, 1.0D, 0.0D));
            Vec3 span = to.subtract(k.anchor());
            if (k.during(0, 5)) {
                Vec3 bead = k.anchor().add(span.multiply(k.age() / 8.0D));
                k.point(k.brush("adapt:ranged/fletch", "minecraft:crit"), bead, unit(span, Vec3.UP).multiply(0.3D));
            }
            if (k.at(0)) {
                k.sound("adapt:ranged.recover", 0.6D, 1.2D);
            }
        });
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
        cues.cue("unspent_quiver", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.charge", 0.4D, 1.6D);
            }
            if (k.at(10)) {
                k.sound("minecraft:item.armor.equip_leather", 0.5D, 1.4D);
            }
        });
        cues.cue("soft_landing_recovery", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.rooted_dirt.break", 0.5D, 1.3D);
            }
            if (k.at(2)) {
                k.sound("minecraft:entity.item.pickup", 0.3D, 1.6D);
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
        cues.cue("floaters", 40, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.phantom.flap", 0.4D, 1.6D);
            }
        });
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
        cues.cue("bash_lift", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bell.use", 0.7D, 1.4D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.bell.resonate", 0.3D, 1.6D);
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
        cues.cue("nailed_down", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.at(0.0D, 0.05D, 0.0D), Vec3.ZERO);
                k.cone(k.brush("adapt:rock_chip", "minecraft:white_ash"), k.anchor(), Vec3.UP, 70.0D, 4, 0.1D, 0.2D);
                k.sound("minecraft:block.anvil.place", 0.4D, 0.6D);
                k.sound("minecraft:entity.arrow.hit", 0.7D, 0.5D);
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
        cues.cue("air_draw", 16, (CueKit k) -> {
            for (int pip = 0; pip < 3; pip++) {
                int lit = 2 + (3 * pip);
                double angle = Math.toRadians(90.0D + ((pip - 1) * 35.0D));
                Vec3 at = k.at(Math.cos(angle) * 0.45D, 2.2D, Math.sin(angle) * 0.45D);
                if (k.at(lit)) {
                    k.sound(Id.minecraft("block.amethyst_block.chime"), at, 0.6D, 1.4D + (0.2D * pip));
                }
            }
        });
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
        cues.cue("ladder_arrow", 18, (CueKit k) -> {
            int rungs = Math.max(1, k.integer("rungs", 4));
            if (k.age() < rungs) {
                Vec3 rung = k.at(0.0D, -k.age(), 0.0D);
                k.scatter(k.brush("adapt:woodchip", "minecraft:composter"), rung, 2, 0.2D, 0.05D);
                k.sound(Id.minecraft(k.flag("scaffold") ? "block.scaffolding.place" : "block.ladder.place"), rung, 0.6D,
                        0.9D + (0.03D * k.age()));
            }
        });
        cues.cue("pavise_archer", 8, (CueKit k) -> {
            Vec3 dir = CueKit.flat(unit(k.vector("direction", Vec3.ZERO), k.look())).normalize();
            if (k.at(0)) {
                Vec3 shield = k.anchor().add(dir.multiply(1.0D)).add(0.0D, -0.3D, 0.0D);
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), shield, dir, 60.0D, 5, 0.2D, 0.45D);
                k.sound("minecraft:item.shield.block", 0.8D, 1.2D);
                k.sound("minecraft:block.anvil.land", 0.3D, 2.0D);
            }
        });
        cues.cue("pollen_arrow", 30, (CueKit k) -> {
            double radius = k.number("radius", 1.0D);
            if (k.at(0)) {
                k.cone(k.brush("adapt:pollen", "minecraft:spore_blossom_air"), k.at(0.0D, 0.3D, 0.0D), Vec3.UP, 70.0D, 6, 0.02D, 0.08D);
                k.sound("minecraft:block.azalea.place", 0.6D, 1.4D);
            }
            GearMeshes.shock(k, 0, GearMeshes.STRAND, 0xF8D850, k.at(0.0D, 0.1D, 0.0D), 0.2D, radius * 0.8D, 4, 14);
            if (k.at(6)) {
                k.sound("minecraft:entity.bee.pollinate", 0.5D, 1.2D);
            }
        });
        cues.cue("pollen_grow", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("adapt:sprout", "minecraft:happy_villager"), k.at(k.gauss(0.15D), 0.0D, k.gauss(0.15D)),
                        new Vec3(0.0D, 0.05D, 0.0D));
                k.sound("minecraft:item.bone_meal.use", 0.3D, 1.3D);
            }
        });
        cues.cue("shattering_shot", 18, (CueKit k) -> {
            double radius = k.number("radius", 1.0D);
            if (k.at(0)) {
                k.scatter(k.brush("adapt:ranged/glass_crack", "minecraft:crit"), k.anchor(), 6, 0.1D, 0.3D);
                k.sound("minecraft:entity.splash_potion.break", 0.8D, 1.0D);
                k.sound("minecraft:block.glass.break", 0.5D, 1.6D);
            }
            GearMeshes.shock(k, 0, GearMeshes.RIPPLE, k.color("color", Rgb.of(0xB8A0E0)).packed(), k.anchor(), radius * 0.2D, radius, 2, 14);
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
        cues.cue("kick_shot", 10, (CueKit k) -> {
            if (k.at(0)) {
                Vec3 look = k.look();
                Vec3 wall = k.at(0.0D, 1.0D, 0.0D).add(look.multiply(0.5D));
                k.cone(k.brush("adapt:rock_chip", "minecraft:white_ash"), wall, look.multiply(-1.0D), 50.0D, 4, 0.1D, 0.2D);
                k.sound("minecraft:item.crossbow.shoot", 0.7D, 1.6D);
                k.sound("minecraft:block.stone.step", 0.6D, 0.8D);
            }
        });
        cues.cue("brush_shot", 14, (CueKit k) -> {
            if (k.at(0) || k.at(3) || k.at(6)) {
                k.sound("minecraft:item.brush.brushing.generic", 0.6D, 1.0D + (0.05D * k.age()));
            }
            GearMeshes.glint(k, 0, 0xFFE8A0, k.at(0.0D, 0.6D, 0.0D), 0.5D, 9, 5);
            if (k.at(9)) {
                k.sound("minecraft:block.suspicious_sand.break", 0.7D, 1.0D);
            }
        });
        cues.cue("digging_shot", 10, (CueKit k) -> {
            int dug = Math.max(1, k.integer("dug", 3));
            if (k.at(0)) {
                k.cone(k.brush("adapt:dirt_clod", "minecraft:composter"), k.anchor(), Vec3.UP, 70.0D, Math.min(6, dug + 3), 0.1D, 0.25D);
                k.sound("minecraft:block.gravel.break", 0.7D, 0.9D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.rooted_dirt.break", 0.5D, 1.2D);
            }
        });
        cues.cue("mining_arrow", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:rock_chip", "minecraft:white_ash"), k.anchor(), 4, 0.1D, 0.2D);
            }
            if (k.at(0) || k.at(2) || k.at(4)) {
                k.sound("minecraft:block.stone.hit", 0.6D, 1.2D - (0.05D * k.age()));
            }
        });
        cues.cue("spray_ricochet", 10, (CueKit k) -> {
            Vec3 dir = unit(k.vector("direction", Vec3.ZERO), Vec3.UP);
            if (k.at(0)) {
                k.cone(k.block(k.id("block", null)), k.anchor(), dir.add(Vec3.UP).normalize(), 45.0D, 6, 0.15D, 0.35D);
                k.sound("minecraft:block.rooted_dirt.break", 0.6D, 1.0D);
                k.sound("minecraft:entity.arrow.hit", 0.5D, 1.5D);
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

    /** A crooked arc of {@code segments} pieces between two points, each joint pushed sideways by up to {@code jitter}. */
    private static void jagged(CueKit k, int slot, Vec3 from, Vec3 to, int segments, double jitter, double alpha) {
        Vec3 previous = from;
        Vec3 side = CueKit.side(to.subtract(from));
        for (int s = 1; s <= segments; s++) {
            Vec3 joint = from.add(to.subtract(from).multiply((double) s / segments));
            if (s < segments) {
                joint = joint.add(side.multiply(jitter * Math.sin(k.age() * 0.7D + s * 2.1D))).add(0.0D, jitter * Math.cos(k.age() * 0.5D + s), 0.0D);
            }
            GearMeshes.strand(k, slot + s - 1, GearMeshes.STRAND, 0xBFE4FF, previous, joint, 0.045D, alpha, 0.0D);
            previous = joint;
        }
    }

    private static Vec3 unit(Vec3 vector, Vec3 fallback) {
        return vector == null || vector.lengthSquared() < 1.0E-9D ? fallback : vector.normalize();
    }
}
