package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** TragOul's coded cues. */
public final class TragOulCues {
    private static final Rgb BLOOD = new Rgb(150, 8, 16);
    private static final Rgb DARK_BLOOD = new Rgb(70, 0, 8);
    private static final Rgb WITHER = new Rgb(28, 24, 30);
    private static final Rgb PLAGUE = new Rgb(96, 128, 40);
    /** How far a stream into the player runs before it stops short of the camera. */
    private static final double SHORT = 0.65D;
    private static final int GLOBE_LIFE = 24;
    private static final Id GLOBE_FLESH = Shells.texture("blood_globe");
    private static final Id GLOBE_DRIP = Shells.texture("blood_drip");

    private TragOulCues() {
    }

    public static void register(CueSet cues) {
        thorns(cues);
        drains(cues);
        bursts(cues);
        servants(cues);
        marrow(cues);
        lances(cues);
        curses(cues);
        graves(cues);
        trails(cues);
        TragOulHitCues.register(cues);
    }

    private static void thorns(CueSet cues) {
        cues.cue("thorns", 8, (CueKit k) -> {
            Vec3 hit = k.anchor().add(0.0D, 1.0D, 0.0D);
            Vec3 chest = target(k, hit);
            spikes(k, k.brush("adapt:bone_shard", "minecraft:crit"), chest, hit, 3);
            if (k.at(3)) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), hit, hit.subtract(chest), 50.0D, 6, 0.15D, 0.35D);
                k.sound("adapt:tragoul.thorns", 0.7D, k.flag("lethal") ? 0.8D : 1.3D);
            }
            if (k.at(4) && k.flag("lethal")) {
                k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), hit, Vec3.UP, 60.0D, 5, 0.1D, 0.25D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.crit", 0.4D, 1.4D);
            }
        });
        cues.cue("stone_thorns", 8, (CueKit k) -> {
            Vec3 chest = target(k, k.anchor());
            spikes(k, k.brush("adapt:rock_chip", "minecraft:crit"), chest, k.anchor(), 3);
            if (k.at(3)) {
                k.cone(k.block(null), k.anchor(), k.anchor().subtract(chest), 45.0D, 10, 0.12D, 0.3D);
                k.sound("minecraft:block.stone.break", 0.8D, 0.8D);
                k.sound("adapt:tragoul.thorns", 0.5D, 0.9D);
            }
        });
        cues.cue("briar_thorns", 8, (CueKit k) -> {
            Vec3 chest = target(k, k.anchor());
            spikes(k, k.brush("adapt:bone_shard", "minecraft:crit"), chest, k.anchor(), 3);
            if (k.at(0)) {
                k.sound("minecraft:block.sweet_berry_bush.break", 0.6D, 1.2D);
            }
            if (k.at(3)) {
                k.cone(k.brush("adapt:leaf_fall", "minecraft:falling_spore_blossom"), k.anchor(), k.anchor().subtract(chest), 50.0D, 6, 0.1D, 0.25D);
                k.sound("adapt:tragoul.thorns", 0.6D, 1.1D);
            }
        });
        cues.cue("sickness_thorns", 9, (CueKit k) -> {
            Rgb tint = k.color("tint", PLAGUE);
            Vec3 chest = target(k, k.anchor());
            spikes(k, k.brush("adapt:plague", "minecraft:witch").tint(tint), chest, k.anchor(), 3);
            if (k.at(3)) {
                k.sphere(k.brush("adapt:plague", "minecraft:witch").tint(tint), k.anchor(), 0.25D, 8, 0.12D, false);
                k.sound("adapt:tragoul.thorns", 0.5D, 1.1D);
                k.sound("minecraft:block.brewing_stand.brew", 0.4D, 1.6D);
            }
        });
        cues.cue("pain_plating", 8, (CueKit k) -> {
            if (k.at(4)) {
                k.sound("minecraft:item.armor.equip_iron", 0.6D, 0.8D);
            }
            if (k.at(0)) {
                k.sound("adapt:tragoul.thorns", 0.4D, 1.6D);
            }
        });
        cues.cue("rim_spikes", 7, (CueKit k) -> {
            Vec3 chest = target(k, k.anchor());
            if (k.at(0)) {
                k.disc(k.brush("adapt:bone_shard", "minecraft:crit"), chest, k.anchor().subtract(chest), 0.55D, 10, 0.08D, 0.05D);
                k.sound("minecraft:item.shield.block", 0.5D, 1.2D);
            }
            spikes(k, k.brush("adapt:bone_shard", "minecraft:crit"), chest, k.anchor(), 3);
            if (k.at(4)) {
                k.sound("adapt:tragoul.thorns", 0.6D, 1.4D);
            }
        });
        cues.cue("barb_return", 8, (CueKit k) -> {
            Vec3 chest = target(k, k.anchor());
            spikes(k, k.brush("adapt:bone_shard", "minecraft:crit"), chest, k.anchor(), 4);
            if (k.at(0)) {
                k.sound("minecraft:entity.arrow.shoot", 0.4D, 0.6D);
            }
            if (k.at(4)) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), k.anchor().subtract(chest), 40.0D, 6, 0.15D, 0.3D);
                k.sound("adapt:tragoul.thorns", 0.6D, 1.2D);
            }
        });
    }

    private static void drains(CueSet cues) {
        cues.cue("drain", 10, (CueKit k) -> {
            Vec3 chest = k.at(0.0D, 1.1D, 0.0D);
            Vec3 source = k.vector("from", target(k, chest));
            Vec3 stop = shortOf(source, chest, SHORT);
            double amount = Math.min(1.0D, 0.35D + k.number("amount", 1.0D) * 0.15D);
            reel(k, k.brush("adapt:blood_mote", "minecraft:dust"), source, stop, 0, 6, k.count(3, amount), 0.08D);
            ribbon(k, k.dust(BLOOD, (float) (0.6D + amount)), source, stop, 0, 6, 8, 0.12D);
            if (k.at(7)) {
                k.sound("minecraft:block.respawn_anchor.charge", 0.25D, 1.7D);
            }
            if (k.at(0)) {
                k.sound("adapt:tragoul.drain", 0.5D, 1.2D);
            }
        });
        cues.cue("siphon", 9, (CueKit k) -> {
            if (k.flag("capped")) {
                if (k.at(0)) {
                    k.ring(k.brush("adapt:soul_wisp", "minecraft:soul"), k.anchor(), 0.4D, 6, -0.04D, 0.02D);
                    k.sound("minecraft:block.fire.extinguish", 0.15D, 1.4D);
                }
                return;
            }
            Vec3 to = target(k, k.anchor());
            Vec3 live = k.entity("to");
            if (live != null) {
                to = live.add(0.0D, 1.2D, 0.0D);
            }
            to = shortOf(k.anchor(), to, SHORT);
            if (k.during(0, 6)) {
                Vec3 axis = to.subtract(k.anchor());
                double turns = Math.max(1.0D, axis.length() * 0.6D);
                k.spiral(k.brush("adapt:soul_wisp", "minecraft:soul"), k.anchor(), axis, 0.18D, axis.length() * k.progress(),
                        turns * k.progress(), k.count(3), k.age() * 40.0D, 0.0D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.4D, 1.4D);
            }
        });
        cues.cue("siphon_link", 9, (CueKit k) -> {
            if (k.at(6)) {
                k.sound("minecraft:entity.wolf.pant", 0.4D, 1.3D);
            }
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.4D, 1.4D);
            }
        });
        cues.cue("blood_mortar", 12, (CueKit k) -> {
            Vec3 player = target(k, k.anchor());
            Vec3 live = k.entity("from");
            if (live != null) {
                player = live.add(0.0D, 1.0D, 0.0D);
            }
            arcReel(k, k.dust(BLOOD, 1.2F), player, k.anchor(), 0, 7, 1.0D, 4);
            if (k.at(8)) {
                k.cone(k.block(null), k.anchor(), Vec3.UP, 80.0D, 8, 0.05D, 0.12D);
                k.sound("minecraft:entity.iron_golem.repair", 0.6D, 1.1D);
            }
            if (k.at(0)) {
                k.sound("adapt:tragoul.drain", 0.4D, 1.0D);
            }
        });
        cues.cue("rift_drain", 10, (CueKit k) -> {
            Vec3 rift = target(k, k.anchor());
            if (k.during(0, 9)) {
                Vec3 facing = rift.subtract(k.anchor());
                k.disc(k.brush("adapt:tear_edge", "minecraft:reverse_portal"), rift, facing, 0.35D * k.envelope(2, 3), k.count(5), -0.02D, 0.0D);
            }
            reel(k, k.brush("adapt:blood_mote", "minecraft:dust"), k.anchor(), rift, 1, 7, 3, 0.06D);
            if (k.at(7)) {
                k.scatter(k.brush("adapt:pocket_rift", "minecraft:portal"), rift, 6, 0.1D, 0.04D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.portal.ambient", 0.25D, 1.8D);
                k.sound("adapt:tragoul.drain", 0.4D, 0.9D);
            }
        });
        cues.cue("fed_flames", 10, (CueKit k) -> {
            Vec3 player = target(k, k.anchor());
            double height = k.number("height", 2.0D);
            reel(k, k.brush("adapt:ember", "minecraft:flame"), k.anchor(), shortOf(k.anchor(), player, SHORT), 0, 6, 2, 0.08D);
            if (k.during(0, 5)) {
                k.spiral(k.brush("adapt:ember", "minecraft:flame"), k.at(0.0D, -height * 0.5D, 0.0D), Vec3.UP, 0.45D, height,
                        1.5D, k.count(6, k.envelope(1, 2)), k.age() * 60.0D, 0.08D, 0.03D);
            }
            if (k.at(2)) {
                k.cone(k.brush("adapt:brimstone", "minecraft:lava"), k.anchor(), Vec3.UP, 25.0D, 4, 0.15D, 0.3D);
                k.sound("minecraft:item.firecharge.use", 0.4D, 1.4D);
            }
            if (k.at(0)) {
                k.sound("adapt:tragoul.drain", 0.4D, 0.9D);
            }
        });
        cues.cue("counter_lash", 8, (CueKit k) -> {
            Vec3 mob = target(k, k.anchor());
            whip(k, k.dust(BLOOD, 1.1F), k.anchor(), mob, 0, 4);
            if (k.at(4)) {
                k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), mob, mob.subtract(k.anchor()), 40.0D, 8, 0.08D, 0.2D);
                k.point(k.brush("adapt:impact_ring", "minecraft:crit"), mob, Vec3.ZERO);
                k.sound("adapt:tragoul.thorns", 0.4D, 1.5D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.3D);
            }
        });
        cues.cue("pet_link", 9, (CueKit k) -> {
            if (k.at(6)) {
                k.sound("minecraft:entity.wolf.growl", 0.35D, 1.4D);
            }
        });
        cues.cue("soul_soil", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.soul_sand.step", 0.5D, 0.8D);
            }
        });
        cues.cue("heal_pulse", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.charge", 0.25D, 1.6D);
            }
        });
        cues.cue("blood_knuckles", 9, (CueKit k) -> {
            if (k.flag("finisher")) {
                if (k.at(0)) {
                    k.ring(k.dust(DARK_BLOOD, 1.1F), k.at(0.0D, -0.9D, 0.0D), 0.6D, 14, 0.18D, 0.0D);
                    k.sound("minecraft:entity.player.attack.strong", 0.5D, 0.8D);
                    k.sound("adapt:tragoul.drain", 0.5D, 1.5D);
                }
                return;
            }
            Vec3 fist = target(k, k.anchor());
            Vec3 live = k.entity("to");
            if (live != null) {
                fist = live.add(0.0D, 1.0D, 0.0D);
            }
            reel(k, k.brush("adapt:blood_mote", "minecraft:dust"), k.anchor(), shortOf(k.anchor(), fist, 0.5D), 0, 3, 2, 0.05D);
            if (k.at(0)) {
                k.sound("adapt:tragoul.drain", 0.35D, 1.6D);
            }
        });
        cues.cue("void_rites", 10, (CueKit k) -> {
            Vec3 exit = k.vector("exit", null);
            if (k.during(0, 5)) {
                double radius = 1.3D - k.age() * 0.2D;
                k.disc(k.brush("adapt:tear_edge", "minecraft:reverse_portal"), k.anchor(), Vec3.UP, radius, k.count(14), -0.1D, 0.0D);
            }
            if (k.at(5)) {
                k.sphere(k.brush("adapt:pocket_rift", "minecraft:portal"), k.anchor(), 0.2D, 14, 0.2D, false);
                k.sound("minecraft:entity.enderman.teleport", 0.7D, 0.7D);
            }
            if (exit != null && k.during(4, 9)) {
                k.line(k.brush("adapt:soul_wisp", "minecraft:soul"), k.anchor(), exit, k.count(6), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.deplete", 0.5D, 0.8D);
            }
        });
    }

    private static void bursts(CueSet cues) {
        cues.cue("nova", 14, (CueKit k) -> {
            Rgb tint = k.color("tint", BLOOD);
            double radius = k.number("radius", 4.0D);
            Vec3 core = k.at(0.0D, 0.5D, 0.0D);
            if (k.at(2)) {
                k.sphere(k.brush("adapt:bone_shard", "minecraft:crit"), core, 0.2D, 16, 0.45D, false);
                k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), core, Vec3.UP, 75.0D, 6, 0.2D, 0.4D);
                k.sound("minecraft:block.bone_block.break", 1.0D, 0.6D);
                k.sound("minecraft:entity.generic.explode", 0.35D, 1.6D);
            }
            if (k.during(2, 8)) {
                double t = (k.age() - 2) / 6.0D;
                k.ring(k.dust(tint, 1.4F), k.at(0.0D, 0.1D, 0.0D), radius * t, k.count(18 + (int) (radius * 6 * t)), 0.05D, 0.01D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.skeleton.hurt", 0.5D, 0.5D);
            }
        });
        cues.cue("golem_nova", 12, (CueKit k) -> {
            double radius = k.number("radius", 4.0D);
            if (k.at(0)) {
                k.sphere(k.block(null), k.anchor(), 0.3D, 20, 0.35D, false);
                k.sphere(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), 0.3D, 14, 0.4D, false);
                k.sound("minecraft:entity.iron_golem.damage", 0.6D, 0.6D);
                k.sound("minecraft:block.bone_block.break", 0.9D, 0.6D);
            }
            if (k.during(1, 7)) {
                double t = k.age() / 7.0D;
                k.ring(k.brush("adapt:rock_chip", "minecraft:crit"), k.at(0.0D, -0.4D, 0.0D), radius * t, k.count(10 + (int) (radius * 4 * t)), 0.08D, 0.1D);
            }
            if (k.at(7)) {
                k.sound("minecraft:block.stone.break", 0.8D, 0.7D);
            }
        });
        cues.cue("hit_flash", 5, (CueKit k) -> {
            Rgb tint = k.color("tint", BLOOD);
            Vec3 body = k.at(0.0D, 1.0D, 0.0D);
            if (k.at(0)) {
                k.sphere(k.dust(tint, 1.3F), body, 0.45D, 10, 0.04D, false);
            }
        });
        cues.cue("wither_blood", 14, (CueKit k) -> {
            double radius = k.number("radius", 5.0D);
            Vec3 floor = k.at(0.0D, 0.1D, 0.0D);
            if (k.at(0)) {
                k.sphere(k.brush("adapt:shade", "minecraft:smoke"), k.anchor(), 0.4D, 18, 0.06D, false);
                k.sound("minecraft:entity.wither.shoot", 0.5D, 0.6D);
            }
            if (k.during(1, 9)) {
                double t = k.age() / 9.0D;
                k.ring(k.brush("adapt:umbra_wisp", "minecraft:smoke"), floor, radius * t, k.count(12 + (int) (radius * 5 * t)), 0.04D, 0.06D);
            }
            if (k.at(3)) {
                k.sound("minecraft:entity.wither.ambient", 0.25D, 1.4D);
            }
        });
        cues.cue("plague_jump", 16, (CueKit k) -> {
            int count = k.integer("count", 0);
            if (k.during(0, 2)) {
                k.spiral(k.brush("adapt:plague", "minecraft:witch"), k.at(0.0D, -0.6D, 0.0D), Vec3.UP, 0.35D, 1.2D, 1.0D, k.count(8),
                        k.age() * 90.0D, 0.04D, 0.0D);
            }
            for (int index = 0; index < count; index++) {
                Vec3 host = k.vector("h" + index, null);
                if (host != null) {
                    arcReel(k, k.brush("adapt:plague", "minecraft:witch"), k.anchor(), host, 2 + index, 8, 1.4D, 2);
                    if (k.at(10 + index)) {
                        k.ring(k.dust(PLAGUE, 1.1F), host.add(0.0D, -0.9D, 0.0D), 0.25D, 8, 0.08D, 0.0D);
                    }
                }
            }
            int generation = Math.max(1, Math.min(4, k.integer("generation", 1)));
            if (k.at(1)) {
                for (int ring = 0; ring < generation; ring++) {
                    k.ring(k.dust(PLAGUE, 1.0F), k.at(0.0D, -0.7D + ring * 0.15D, 0.0D), 0.3D + ring * 0.2D, 8, 0.02D, 0.0D);
                }
                k.sound("minecraft:block.brewing_stand.brew", 0.5D, 0.6D);
            }
            if (k.at(4)) {
                k.sound("minecraft:entity.slime.squish_small", 0.6D, 0.6D);
            }
        });
        cues.cue("blood_wave", GLOBE_LIFE, TragOulCues::bloodGlobe);
        cues.cue("growth_wave", 14, (CueKit k) -> {
            double radius = k.number("radius", 4.0D);
            if (k.during(0, 10)) {
                double t = k.age() / 10.0D;
                k.ring(k.brush("adapt:sprout", "minecraft:happy_villager"), k.at(0.0D, -0.3D, 0.0D), radius * t,
                        k.count(6 + (int) (radius * 4 * t)), 0.0D, 0.1D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.bone_meal.use", 0.8D, 0.8D);
            }
            if (k.at(9)) {
                k.sound("minecraft:block.azalea_leaves.place", 0.6D, 0.9D);
            }
        });
        cues.cue("flight_response", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.player.big_fall", 0.35D, 1.6D);
            }
        });
    }

    /**
     * The globe of shared pain: a shell of veined flesh swells out from the player to the ability's range, holds and
     * thins away with blood running down it, and a small clot of the same flesh beats once on every mob that took a share.
     */
    private static void bloodGlobe(CueKit k) {
        int age = k.age();
        double range = Math.max(1.0D, k.number("range", 6.0D));
        double grown = Shells.ease((age + 1.0D) / 6.0D);
        double strength = Math.min(Shells.ease((age + 1.0D) / 4.0D), Shells.ease((GLOBE_LIFE - age) / 9.0D));
        Vec3 center = k.anchor();
        double radius = range * (0.3D + 0.7D * grown);
        k.mesh(0, Shells.sphere(GLOBE_FLESH, center, radius, range).scroll(0.0D, -age * 0.004D).alpha(0.8D * strength));
        k.mesh(1, Shells.sphere(GLOBE_DRIP, center, radius * 0.985D, range).scroll(0.0D, -age * 0.03D).alpha(0.9D * strength));
        int count = Math.min(8, k.integer("count", 0));
        for (int index = 0; index < count; index++) {
            Vec3 mob = k.entity("t" + index);
            if (mob == null) {
                continue;
            }
            double beat = Shells.ease((age - index + 1.0D) / 4.0D) * Shells.ease((GLOBE_LIFE - age) / 7.0D);
            double size = Math.min(0.65D, 0.35D + k.number("d" + index, 1.0D) * 0.03D);
            k.mesh(2 + index, WorldMeshes.sphere(GLOBE_FLESH, mob.add(0.0D, 1.0D, 0.0D), size * (0.6D + 0.4D * beat), 8, 0.0D, 1.0D)
                    .segments(12).turn(age * 0.08D).alpha(0.95D * beat));
            if (k.at(index + 4)) {
                k.scatter(k.dust(BLOOD, 0.9F), mob.add(0.0D, 1.0D, 0.0D), 3, 0.15D, 0.03D);
            }
        }
        if (k.at(0)) {
            k.sound("adapt:tragoul.drain", 0.5D, 0.8D);
        }
    }

    private static void servants(CueSet cues) {
        cues.cue("rise", 22, (CueKit k) -> {
            int ticks = Math.max(1, k.integer("ticks", 20));
            if (k.during(0, ticks)) {
                double strength = k.envelope(3, 4);
                if (k.every(2)) {
                    k.ring(k.block(null), k.at(0.0D, 0.05D, 0.0D), 0.55D, k.count(5, strength), 0.05D, 0.12D);
                }
            }
            if (k.every(4) && k.during(2, ticks)) {
                k.sound("minecraft:block.rooted_dirt.break", 0.4D, 0.7D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.skeleton.ambient", 0.6D, 0.5D);
            }
        });
        cues.cue("reassemble", 20, (CueKit k) -> {
            if (k.during(0, 12) && k.every(2)) {
                double radius = 1.3D * (1.0D - k.age() / 13.0D);
                k.ring(k.brush("adapt:bone_shard", "minecraft:crit"), k.at(0.0D, 0.1D + k.age() * 0.1D, 0.0D), radius, k.count(8), -0.12D, 0.04D);
            }
            if (k.at(13)) {
                k.spiral(k.brush("adapt:soul_wisp", "minecraft:soul"), k.anchor(), Vec3.UP, 0.4D, 2.0D, 2.0D, 16, 0.0D, 0.03D, 0.0D);
                k.sound("minecraft:entity.skeleton.ambient", 0.7D, 0.7D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.skeleton.step", 0.5D, 0.6D);
            }
            if (k.at(6)) {
                k.sound("minecraft:block.bone_block.place", 0.5D, 0.9D);
            }
        });
        cues.cue("bone_scatter", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), Vec3.UP, 85.0D, 10, 0.15D, 0.35D);
                k.sound("minecraft:entity.skeleton.death", 0.6D, 0.8D);
                k.sound("minecraft:block.bone_block.break", 0.6D, 0.9D);
            }
        });
        cues.cue("bone_regather", 12, (CueKit k) -> {
            if (k.at(7)) {
                k.sound("minecraft:entity.skeleton.ambient", 0.8D, 0.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.bone_block.place", 0.6D, 0.7D);
            }
        });
        cues.cue("role_switch", 7, (CueKit k) -> {
            if (k.during(0, 4)) {
                k.spiral(k.brush("adapt:bone_dust", "minecraft:white_ash"), k.at(0.0D, 0.2D + k.age() * 0.35D, 0.0D), Vec3.UP, 0.5D, 0.3D,
                        0.5D, k.count(4), k.age() * 72.0D, 0.0D, -0.02D);
            }
            if (k.at(5)) {
                k.point(k.brush("adapt:rune_line", "minecraft:enchant"), k.at(0.0D, 2.3D, 0.0D), Vec3.ZERO);
                k.sound("minecraft:item.armor.equip_chain", 0.6D, 1.1D);
            }
        });
        cues.cue("armed", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_iron", 0.7D, 1.2D);
            }
        });
        cues.cue("inscribe", 12, (CueKit k) -> {
            if (k.at(9)) {
                k.sound("minecraft:block.enchantment_table.use", 0.6D, 1.2D);
            }
        });
        cues.cue("sentinel_post", 1, (CueKit k) -> {
        });
        cues.cue("servant_ward", 1, (CueKit k) -> {
        });
        cues.cue("servant_blight", 1, (CueKit k) -> {
        });
        cues.cue("servant_mend", 1, (CueKit k) -> {
        });
        cues.cue("servant_threat", 5, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.skeleton.ambient", 0.3D, 1.6D);
            }
        });
        cues.cue("servant_crumble", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), 0.3D, 10, 0.12D, false);
                k.sound("minecraft:entity.skeleton.death", 0.7D, 1.3D);
                k.sound("minecraft:block.bone_block.break", 0.4D, 0.9D);
            }
            if (k.at(6)) {
                k.ring(k.brush("adapt:bone_dust", "minecraft:white_ash"), k.at(0.0D, -0.95D, 0.0D), 0.3D, 8, 0.1D, 0.0D);
            }
        });
        cues.cue("sea_rise", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.at(0.0D, -0.9D, 0.0D), 0.9D, 14, -0.04D, 0.12D);
                k.sound("minecraft:entity.player.splash", 0.7D, 0.8D);
            }
            if (k.during(1, 6)) {
                k.spiral(k.brush("adapt:bubble_stream", "minecraft:bubble"), k.at(0.0D, -1.0D, 0.0D), Vec3.UP, 0.5D, 2.2D, 1.0D, k.count(5),
                        k.age() * 60.0D, 0.06D, 0.0D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.conduit.ambient.short", 0.5D, 1.0D);
            }
        });
        cues.cue("skull_crown", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.wither_skeleton.hurt", 0.7D, 0.7D);
            }
        });
        cues.cue("skull_ember", 1, (CueKit k) -> {
        });
        cues.cue("wither_smoke", 1, (CueKit k) -> {
        });
        cues.cue("wither_flash", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sphere(k.dust(WITHER, 1.3F), k.anchor(), 0.3D, 8, 0.14D, false);
                k.sound("minecraft:entity.wither.hurt", 0.3D, 1.6D);
            }
        });
        cues.cue("dark_slash", 6, (CueKit k) -> {
            Vec3 body = k.at(0.0D, 1.1D, 0.0D);
            Vec3 heading = k.heading();
            if (k.at(0)) {
                k.arc(k.brush("adapt:shade_ribbon", "minecraft:sweep_attack"), body.add(0.0D, 0.25D, 0.0D), heading, 0.7D, 130.0D, 12, 0.05D, -0.06D);
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 0.6D);
            }
            if (k.at(1)) {
                k.arc(k.brush("adapt:shade_ribbon", "minecraft:sweep_attack"), body.add(0.0D, -0.25D, 0.0D), CueKit.turn(heading, 180.0D), 0.7D,
                        130.0D, 12, 0.05D, 0.06D);
                k.sound("minecraft:entity.phantom.bite", 0.4D, 0.7D);
            }
        });
        cues.cue("owner_trail", 1, (CueKit k) -> {
        });
        cues.cue("ghost_bow", 9, (CueKit k) -> {
            Vec3 aim = target(k, k.anchor()).subtract(k.anchor());
            Vec3 facing = aim.lengthSquared() > 1.0E-4D ? aim.normalize() : k.heading();
            if (k.during(0, 3)) {
                double draw = 0.15D * k.age();
                k.arc(k.brush("adapt:soul_wisp", "minecraft:soul"), k.anchor().subtract(CueKit.flat(facing).multiply(draw)), facing, 0.7D,
                        120.0D, k.count(10), 0.0D, 0.0D);
            }
            if (k.at(3)) {
                k.cone(k.brush("adapt:umbra_wisp", "minecraft:sculk_soul"), k.anchor(), facing, 20.0D, 8, 0.15D, 0.35D);
                k.sound("minecraft:entity.arrow.shoot", 0.7D, 0.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.crossbow.loading_middle", 0.4D, 0.6D);
            }
        });
        cues.cue("soul_arrow", 1, (CueKit k) -> {
        });
    }

    private static void marrow(CueSet cues) {
        cues.cue("marrow_crack", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bone_block.break", 0.6D, 1.3D);
            }
            if (k.at(5)) {
                k.ring(k.brush("adapt:bone_dust", "minecraft:white_ash"), k.at(0.0D, 0.05D, 0.0D), 0.3D, 6, 0.06D, 0.0D);
                k.sound("minecraft:block.bone_block.fall", 0.5D, 1.1D);
            }
        });
        cues.cue("bone_block_crack", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.ring(k.block(null), k.at(0.0D, -0.9D, 0.0D), 0.45D, 12, 0.12D, 0.1D);
                k.sound("minecraft:block.bone_block.break", 0.9D, 0.7D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.bone_block.fall", 0.6D, 0.8D);
            }
        });
        cues.cue("marrow_empty", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bone_block.hit", 0.3D, 0.5D);
            }
        });
        cues.cue("marrow_jab", 6, (CueKit k) -> {
            Vec3 heading = k.heading();
            if (k.at(0)) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), heading, 40.0D, 8, 0.2D, 0.4D);
                k.point(k.brush("adapt:impact_ring", "minecraft:crit"), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:block.bone_block.break", 0.8D, 0.9D);
                k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.9D);
            }
        });
        cues.cue("fish_scales", 8, (CueKit k) -> {
            if (k.at(1)) {
                k.sound("minecraft:block.bone_block.hit", 0.6D, 1.4D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.cod.flop", 0.7D, 1.2D);
            }
        });
        cues.cue("fossil", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.brush.brushing.gravel", 0.6D, 1.0D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.bone_block.hit", 0.5D, 1.5D);
            }
        });
        cues.cue("bottling", 8, (CueKit k) -> {
            if (k.at(5)) {
                k.sound("minecraft:item.bottle.fill", 0.6D, 0.8D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.4D, 1.3D);
            }
        });
        cues.cue("marrow_lapis", 9, (CueKit k) -> {
            if (k.at(7)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.2D);
            }
        });
        cues.cue("globe_drop", 8, (CueKit k) -> {
            Rgb tint = k.color("tint", BLOOD);
            if (k.at(0)) {
                k.sphere(k.dust(tint, 1.0F), k.anchor(), 0.25D, 8, -0.02D, false);
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, k.number("pitch", 1.0D));
            }
        });
        cues.cue("globe_fade", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.fire.extinguish", 0.2D, 1.5D);
            }
        });
        cues.cue("bone_boon", 9, (CueKit k) -> {
            if (k.at(4)) {
                k.sound("minecraft:entity.experience_orb.pickup", 0.5D, 1.2D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.skeleton.hurt", 0.5D, 1.2D);
            }
        });
        cues.cue("reservoir", 1, (CueKit k) -> {
        });
        cues.cue("ballast", 1, (CueKit k) -> {
        });
    }

    private static void lances(CueSet cues) {
        cues.cue("lance_hit", 7, (CueKit k) -> {
            Vec3 body = k.anchor().add(0.0D, 0.6D, 0.0D);
            if (k.at(0)) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), body, k.heading().multiply(-1.0D), 45.0D, 8, 0.15D, 0.3D);
                k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), body, Vec3.UP, 60.0D, 4, 0.08D, 0.2D);
                k.sound("minecraft:item.trident.hit", 0.7D, k.number("pitch", 1.0D));
                k.sound("adapt:tragoul.thorns", 0.4D, 1.4D);
            }
        });
        cues.cue("lance_launch", 7, (CueKit k) -> {
            if (k.during(0, 3)) {
                k.ring(k.dust(BLOOD, 1.0F), k.at(0.0D, -0.8D + k.age() * 0.4D, 0.0D), 0.5D - k.age() * 0.1D, k.count(8), -0.05D, 0.08D);
            }
            if (k.at(3)) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), Vec3.UP, 15.0D, 6, 0.3D, 0.5D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.trident.riptide_1", 0.5D, 1.3D);
                k.sound("minecraft:entity.wither.shoot", 0.25D, 1.8D);
            }
        });
        cues.cue("blood_lance", 1, (CueKit k) -> {
        });
        cues.cue("fist_lance", 1, (CueKit k) -> {
        });
        cues.cue("tracking_lance", 1, (CueKit k) -> {
        });
        cues.cue("bleed_drips", 22, (CueKit k) -> {
        });
        cues.cue("frailty_drips", 24, (CueKit k) -> {
        });
    }

    private static void curses(CueSet cues) {
        cues.cue("curse", 14, (CueKit k) -> {
            Vec3 glyph = k.at(0.0D, 2.3D, 0.0D);
            double strength = k.envelope(2, 5);
            if (k.during(0, 3)) {
                k.ring(k.brush("adapt:rune_line", "minecraft:enchant"), glyph, 0.55D - k.age() * 0.08D, k.count(8), -0.03D, 0.0D);
            }
            if (k.every(4) && strength > 0.2D) {
                k.point(k.brush("adapt:glyph", "minecraft:enchant"), glyph.add(k.gauss(0.08D), 0.0D, k.gauss(0.08D)), Vec3.ZERO);
            }
            if (k.flag("heavy") && k.at(3)) {
                k.cone(k.brush("adapt:plague", "minecraft:witch"), k.at(0.0D, 1.0D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D), 50.0D, 6, 0.04D, 0.1D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.bone_block.hit", 0.6D, 0.6D);
                k.sound("minecraft:entity.wither.ambient", 0.2D, 1.8D);
            }
        });
        cues.cue("curse_glyphs", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.4D, 0.6D);
            }
        });
        cues.cue("plague_vintner", 10, (CueKit k) -> {
            Rgb tint = k.color("tint", PLAGUE);
            Vec3 source = target(k, k.anchor());
            arcReel(k, k.dust(tint, 1.2F), source, k.anchor(), 0, 6, 1.3D, 3);
            if (k.at(6)) {
                k.ring(k.dust(tint, 1.0F), k.at(0.0D, -0.4D, 0.0D), 0.2D, 10, 0.1D, 0.0D);
                k.scatter(k.brush("adapt:plague", "minecraft:witch").tint(tint), k.anchor(), 5, 0.2D, 0.02D);
                k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.4D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.witch.throw", 0.4D, 0.8D);
            }
        });
        cues.cue("plague_mark", 4, (CueKit k) -> {
            if (k.at(0)) {
                k.spiral(k.brush("adapt:plague", "minecraft:witch"), k.at(0.0D, -0.3D, 0.0D), Vec3.UP, 0.3D, 0.6D, 1.0D, 4, k.random().nextDouble() * 360.0D,
                        0.02D, 0.0D);
            }
        });
        cues.cue("plague_spent", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.fire.extinguish", 0.15D, 1.6D);
            }
        });
        cues.cue("whiff", 6, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.nodamage", 0.6D, 0.6D);
            }
        });
        cues.cue("stolen_seconds", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.3D);
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 1.8D);
            }
        });
        cues.cue("pact", 12, (CueKit k) -> {
            if (k.flag("buff")) {
                int index = k.integer("index", 0);
                Vec3 spoke = CueKit.turn(new Vec3(0.6D, 0.0D, 0.0D), index * 72.0D);
                if (k.during(0, 8) && k.every(2)) {
                    k.point(k.dust(BLOOD, 1.0F), k.anchor().add(spoke).add(0.0D, 0.1D + k.age() * 0.15D, 0.0D), new Vec3(0.0D, 0.02D, 0.0D));
                }
                return;
            }
            double strength = k.envelope(2, 4);
            if (k.at(1) || k.at(6)) {
                k.ring(k.brush("adapt:rune_line", "minecraft:enchant"), k.at(0.0D, 0.05D, 0.0D), 1.2D, k.count(16, strength), 0.0D, 0.0D);
            }
            if (k.at(1)) {
                for (int star = 0; star < 5; star++) {
                    Vec3 a = CueKit.turn(new Vec3(1.2D, 0.0D, 0.0D), star * 144.0D);
                    Vec3 b = CueKit.turn(new Vec3(1.2D, 0.0D, 0.0D), (star + 1) * 144.0D);
                    k.line(k.dust(BLOOD, 0.9F), k.anchor().add(a).add(0.0D, 0.05D, 0.0D), k.anchor().add(b).add(0.0D, 0.05D, 0.0D), 6, Vec3.ZERO);
                }
                k.sound("minecraft:block.respawn_anchor.charge", 0.5D, 0.7D);
            }
        });
        cues.cue("pact_shield", 9, (CueKit k) -> {
            if (k.at(4)) {
                k.sound("minecraft:block.respawn_anchor.charge", 0.3D, 1.5D);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.6D, 0.7D);
            }
        });
        cues.cue("pact_boon", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.3D, 1.5D);
            }
        });
    }

    private static void graves(CueSet cues) {
        cues.cue("spirit_save", 30, (CueKit k) -> {
            double radius = k.number("radius", 4.0D);
            if (k.during(0, 6)) {
                double t = (k.age() + 1) / 7.0D;
                k.ring(k.brush("adapt:soul_wisp", "minecraft:soul"), k.anchor(), radius * t, k.count(10 + (int) (radius * 4 * t)), 0.06D, 0.02D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.conduit.deactivate", 0.6D, 1.2D);
            }
            if (k.at(6)) {
                k.sound("minecraft:particle.soul_escape", 0.7D, 0.8D);
            }
        });
        cues.cue("spirit_exit", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.deplete", 0.4D, 1.2D);
            }
        });
        cues.cue("burial", 9, (CueKit k) -> {
            boolean closing = k.flag("closing");
            if (k.during(0, 3)) {
                double y = closing ? 2.0D - k.age() * 0.5D : 0.2D + k.age() * 0.5D;
                double radius = closing ? 1.1D - k.age() * 0.25D : 0.4D + k.age() * 0.25D;
                k.ring(k.block(k.id("earth", null)), k.at(0.0D, y, 0.0D), radius, k.count(10), closing ? -0.08D : 0.08D, closing ? -0.1D : 0.12D);
            }
            if (k.at(4)) {
                k.cone(k.brush("adapt:dirt_clod", "minecraft:ash"), k.at(0.0D, 0.2D, 0.0D), Vec3.UP, 70.0D, 8, 0.08D, 0.18D);
                k.sound("minecraft:block.gravel.fall", 0.8D, 0.6D);
            }
            if (k.at(0)) {
                k.sound(closing ? "minecraft:block.rooted_dirt.place" : "minecraft:block.rooted_dirt.break", 0.8D, 0.7D);
            }
        });
        cues.cue("shallow_grave", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:dirt_clod", "minecraft:ash"), k.anchor(), Vec3.UP, 60.0D, 10, 0.1D, 0.22D);
                k.ring(k.block(null), k.at(0.0D, -0.45D, 0.0D), 0.5D, 10, 0.08D, 0.06D);
                k.sound("minecraft:block.rooted_dirt.place", 0.7D, 0.7D);
            }
            if (k.at(4)) {
                k.point(k.brush("adapt:bone_shard", "minecraft:crit"), k.at(0.1D, -0.2D, 0.0D), new Vec3(0.0D, 0.06D, 0.0D));
                k.sound("minecraft:block.gravel.break", 0.6D, 0.6D);
            }
        });
        cues.cue("bone_wall", 9, (CueKit k) -> {
            double height = Math.max(1.0D, k.integer("height", 2));
            if (k.at(0)) {
                k.ring(k.brush("adapt:dustwave", "minecraft:cloud"), k.at(0.0D, -0.45D, 0.0D), 0.7D, 12, 0.08D, 0.0D);
            }
            if (k.during(0, 4)) {
                double top = -0.5D + height * (k.age() + 1) / 5.0D;
                k.ring(k.block(null), k.at(0.0D, top, 0.0D), 0.5D, k.count(8), 0.1D, 0.08D);
                k.scatter(k.brush("adapt:bone_shard", "minecraft:crit"), k.at(0.0D, top, 0.0D), 2, 0.3D, 0.05D);
                k.sound("minecraft:block.bone_block.place", 0.7D, 0.6D + k.age() * 0.15D);
            }
        });
        cues.cue("grave_page", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.7D, 0.8D);
            }
        });
        cues.cue("pearl_grave", 1, (CueKit k) -> {
        });
        cues.cue("pearl_landing", 12, (CueKit k) -> {
            if (k.during(0, 4)) {
                k.disc(k.brush("adapt:tear_edge", "minecraft:reverse_portal"), k.anchor(), Vec3.UP, 1.1D - k.age() * 0.2D, k.count(12), -0.08D, 0.0D);
            }
            if (k.at(5)) {
                k.sphere(k.brush("adapt:pocket_rift", "minecraft:portal"), k.anchor(), 0.2D, 12, 0.18D, false);
                k.spiral(k.brush("adapt:soul_wisp", "minecraft:soul"), k.at(0.0D, -0.5D, 0.0D), Vec3.UP, 0.5D, 1.8D, 1.5D, 12, 0.0D, 0.04D, 0.0D);
                k.sound("minecraft:entity.skeleton.ambient", 0.5D, 0.6D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.7D, 0.6D);
            }
        });
        cues.cue("seep_stain", 40, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.honey_block.slide", 0.4D, 0.6D);
            }
        });
        cues.cue("blood_trail", 1, (CueKit k) -> {
        });
        cues.cue("tide_ward", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.conduit.activate", 0.4D, 1.5D);
            }
        });
        cues.cue("sense_pulse", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("adapt:tragoul.heartbeat", 0.25D, k.number("pitch", 0.8D));
            }
        });
    }

    private static void trails(CueSet cues) {
        cues.cue("death_swing", 8, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            Vec3 heading = CueKit.flat(Vec3.fromRotation((float) k.number("yaw", 0.0D), 0.0F));
            if (k.during(0, 3)) {
                Vec3 facing = CueKit.turn(heading, -k.age() * 90.0D);
                k.arc(k.dust(BLOOD, 1.5F), k.at(0.0D, 1.0D, 0.0D), facing, radius, 95.0D, k.count(14), 0.08D, 0.0D);
            }
            int count = k.integer("count", 0);
            for (int index = 0; index < count; index++) {
                Vec3 mob = k.entity("t" + index);
                if (mob != null) {
                    Vec3 from = mob.add(0.0D, 1.0D, 0.0D);
                    reel(k, k.brush("adapt:blood_mote", "minecraft:dust"), from, shortOf(from, k.at(0.0D, 1.1D, 0.0D), SHORT), 2, 7, 2, 0.06D);
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.8D, 0.6D);
            }
            if (k.at(2)) {
                k.sound("minecraft:item.axe.strip", 0.5D, 0.6D);
            }
            if (k.at(6)) {
                k.sound("adapt:tragoul.drain", 0.4D, 1.3D);
            }
        });
        cues.cue("splinters", 8, (CueKit k) -> {
            Vec3 from = target(k, k.anchor());
            Vec3 flight = k.anchor().subtract(from);
            if (k.at(0)) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), flight, 25.0D, 8, 0.25D, 0.45D);
                k.line(k.brush("adapt:bone_shard", "minecraft:crit"), from, k.anchor(), 6, flight.lengthSquared() > 1.0E-4D
                        ? flight.normalize().multiply(0.2D) : Vec3.ZERO);
                k.sound("minecraft:block.bone_block.break", 0.6D, 1.4D);
            }
        });
        cues.cue("bone_dig", 7, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.stone.break", 0.7D, 0.9D);
            }
            if (k.at(2)) {
                k.sound("minecraft:entity.skeleton.step", 0.5D, 0.7D);
            }
        });
    }

    /** The point {@code share} of the way from {@code from} to {@code to}, so a stream into the player ends short of the camera. */
    private static Vec3 shortOf(Vec3 from, Vec3 to, double share) {
        return from.add(to.subtract(from).multiply(share));
    }

    /** Where the cue's dx, dy and dz offset points from the anchor, or {@code fallback} without one. */
    private static Vec3 target(CueKit kit, Vec3 fallback) {
        if (!kit.args().has("dx")) {
            return fallback;
        }
        return kit.anchor().add(kit.number("dx", 0.0D), kit.number("dy", 0.0D), kit.number("dz", 0.0D));
    }

    /** A few particles travelling from {@code from} to {@code to} between two ticks, moving along the path. */
    private static void reel(CueKit kit, CueKit.Brush brush, Vec3 from, Vec3 to, int start, int end, int count, double spread) {
        if (!kit.during(start, end)) {
            return;
        }
        Vec3 path = to.subtract(from);
        double t = end == start ? 1.0D : (double) (kit.age() - start) / (end - start);
        Vec3 head = from.add(path.multiply(t));
        Vec3 velocity = path.multiply(1.0D / Math.max(1, end - start + 1)).multiply(0.5D);
        int total = kit.count(count);
        for (int k = 0; k < total; k++) {
            kit.point(brush, head.add(kit.gauss(spread), kit.gauss(spread), kit.gauss(spread)), velocity);
        }
    }

    /** A wavering ribbon drawn from {@code from} toward {@code to}, its tip advancing until {@code end}. */
    private static void ribbon(CueKit kit, CueKit.Brush brush, Vec3 from, Vec3 to, int start, int end, int points, double sway) {
        if (!kit.during(start, end)) {
            return;
        }
        double reach = end == start ? 1.0D : Math.min(1.0D, (kit.age() - start + 1.0D) / (end - start + 1.0D));
        Vec3 path = to.subtract(from);
        Vec3 side = CueKit.side(path);
        int total = kit.count(points);
        for (int k = 0; k < total; k++) {
            double t = total == 1 ? reach : reach * k / (total - 1);
            double wave = Math.sin(t * Math.PI * 3.0D + kit.age() * 0.9D) * sway * Math.sin(t * Math.PI);
            kit.point(brush, from.add(path.multiply(t)).add(side.multiply(wave)).add(0.0D, wave * 0.5D, 0.0D), Vec3.ZERO);
        }
    }

    /** Particles thrown along a lobbed arc from {@code from} to {@code to}, landing at {@code end}. */
    private static void arcReel(CueKit kit, CueKit.Brush brush, Vec3 from, Vec3 to, int start, int end, double lift, int count) {
        if (!kit.during(start, end)) {
            return;
        }
        double t = end == start ? 1.0D : (double) (kit.age() - start) / (end - start);
        Vec3 head = from.add(to.subtract(from).multiply(t)).add(0.0D, Math.sin(t * Math.PI) * lift, 0.0D);
        int total = kit.count(count);
        for (int k = 0; k < total; k++) {
            kit.point(brush, head.add(kit.gauss(0.05D), kit.gauss(0.05D), kit.gauss(0.05D)), Vec3.ZERO);
        }
    }

    /** A lash that snaps from {@code from} to {@code to}: the line draws in, then whips with a sideways kick. */
    private static void whip(CueKit kit, CueKit.Brush brush, Vec3 from, Vec3 to, int start, int end) {
        ribbon(kit, brush, from, to, start, end, 12, 0.25D);
    }

    /** Spikes punching out of {@code chest} toward {@code hit}: beads racing down the line over {@code ticks}. */
    private static void spikes(CueKit kit, CueKit.Brush brush, Vec3 chest, Vec3 hit, int ticks) {
        if (!kit.during(0, ticks - 1)) {
            return;
        }
        Vec3 path = hit.subtract(chest);
        double t = (kit.age() + 1.0D) / ticks;
        Vec3 velocity = path.multiply(0.35D / ticks);
        kit.point(brush, chest.add(path.multiply(t)), velocity);
        kit.point(brush, chest.add(path.multiply(Math.max(0.0D, t - 0.15D))), velocity);
        kit.point(brush, chest.add(path.multiply(Math.max(0.0D, t - 0.3D))), velocity);
    }
}
