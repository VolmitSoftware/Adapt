package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.BloodThread;
import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** TragOul's coded cues. */
public final class TragOulCues {
    private static final int SOUL_CORD = 0x5EC8D0;
    private static final int GROWTH = 0x7FC850;
    private static final int EARTH = 0x8A6A48;

    private static final Rgb BLOOD = new Rgb(150, 8, 16);
    private static final Rgb DARK_BLOOD = new Rgb(70, 0, 8);
    private static final Rgb WITHER = new Rgb(28, 24, 30);
    private static final Rgb PLAGUE = new Rgb(96, 128, 40);
    /** How far a stream into the player runs before it stops short of the camera. */
    private static final double SHORT = 0.65D;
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
            if (k.age() >= 3) {
                Looks.shell(k, 0, k.anchor(), 0.2D + 0.2D * Shells.ease((k.age() - 2.0D) / 3.0D), false, Shells.ease((9.0D - k.age()) / 4.0D),
                        tint.packed());
            }
            if (k.at(3)) {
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
            Vec3 toward = k.anchor().subtract(chest);
            double rise = ElementLooks.stand(k, 2.0D, 4.0D);
            ElementLooks.spikes(k, 0, chest, toward.lengthSquared() > 1.0E-4D ? toward : k.look(), ElementLooks.BONE_TEXTURE, 0.45D,
                    0.4D * rise, -0.5D, 0.9D, Math.min(1.0D, rise * 2.0D), 0xF0E8D8);
            if (k.at(0)) {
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
                ElementLooks.ring(k, 0, k.anchor(), Vec3.UP, 0.45D, 0.15D, SOUL_CORD);
                if (k.at(0)) {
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
            Vec3 reach = k.anchor().add(to.subtract(k.anchor()).multiply(Shells.ease((k.age() + 1.0D) / 4.0D)));
            Looks.tether(k, 0, k.anchor(), reach, 0.07D, Looks.strength(k, 1.0D, 4.0D), SOUL_CORD);
            if (k.at(2)) {
                k.point(k.brush("adapt:soul_wisp", "minecraft:soul"), reach, Vec3.ZERO);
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
            Vec3 facing = rift.subtract(k.anchor());
            double open = Math.min(Shells.ease((k.age() + 1.0D) / 2.0D), Shells.ease((10.0D - k.age()) / 3.0D));
            ElementLooks.ring(k, 0, rift, facing.lengthSquared() > 1.0E-4D ? facing : k.look(), Math.max(0.06D, 0.35D * open), 0.1D, open, 0xA060D8);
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
            double rise = ElementLooks.stand(k, 2.0D, 5.0D);
            ElementLooks.flames(k, 4, k.at(0.0D, -height * 0.5D, 0.0D), 0.45D, height * 0.6D * rise, rise, false);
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
                Looks.wave(k, 0, k.at(0.0D, -0.9D, 0.0D), 0.2D, 1.1D, 0x8A0A14);
                if (k.at(0)) {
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
            if (k.age() <= 6) {
                double close = Shells.ease((k.age() + 1.0D) / 6.0D);
                ElementLooks.ring(k, 2, k.anchor(), Vec3.UP, Math.max(0.1D, 1.3D * (1.0D - close)), 0.2D, Math.min(1.0D, 1.6D - close), 0xA060D8);
            }
            if (k.age() >= 5) {
                Looks.shell(k, 3, k.anchor(), 0.15D + 0.25D * Shells.ease((k.age() - 4.0D) / 3.0D), false, Shells.ease((10.0D - k.age()) / 4.0D), 0x8A4BD0);
            }
            if (k.at(5)) {
                k.sound("minecraft:entity.enderman.teleport", 0.7D, 0.7D);
            }
            if (exit != null && k.age() >= 4) {
                double strength = Math.min(Shells.ease((k.age() - 3.0D) / 2.0D), Shells.ease((10.0D - k.age()) / 3.0D));
                Looks.tether(k, 0, k.anchor().add(0.0D, 0.6D, 0.0D), exit.add(0.0D, 0.6D, 0.0D), 0.06D, strength, SOUL_CORD);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.deplete", 0.5D, 0.8D);
            }
        });
    }

    private static void bursts(CueSet cues) {
        cues.cue("nova", 14, TragOulCues::nova);
        cues.cue("golem_nova", 12, (CueKit k) -> {
            double radius = k.number("radius", 4.0D);
            if (k.at(0)) {
                k.scatter(k.block(null), k.anchor(), 6, 0.3D, 0.2D);
                k.scatter(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), 4, 0.3D, 0.2D);
                k.sound("minecraft:entity.iron_golem.damage", 0.6D, 0.6D);
                k.sound("minecraft:block.bone_block.break", 0.9D, 0.6D);
            }
            Looks.wave(k, 0, k.at(0.0D, -0.4D, 0.0D), 0.3D, radius, 1, 7, 4, 0xB4B0A8);
            if (k.at(7)) {
                k.sound("minecraft:block.stone.break", 0.8D, 0.7D);
            }
        });
        cues.cue("hit_flash", 5, TragOulCues::novaHit);
        cues.cue("wither_blood", 14, (CueKit k) -> {
            double radius = k.number("radius", 5.0D);
            Vec3 floor = k.at(0.0D, 0.1D, 0.0D);
            if (k.age() < 6) {
                Looks.shell(k, 2, k.anchor(), 0.3D + 0.2D * Shells.ease((k.age() + 1.0D) / 3.0D), false, Shells.ease((6.0D - k.age()) / 4.0D), 0x4A3C5A);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.wither.shoot", 0.5D, 0.6D);
            }

            Looks.wave(k, 0, floor.add(0.0D, -0.1D, 0.0D), 0.3D, radius, 1, 9, 4, 0x2A2236);
            if (k.at(3)) {
                k.sound("minecraft:entity.wither.ambient", 0.25D, 1.4D);
            }
        });
        cues.cue("plague_jump", 16, (CueKit k) -> {
            int count = k.integer("count", 0);
            if (k.age() < 8) {
                Looks.swirl(k, 0, k.at(0.0D, -0.6D, 0.0D), 0.35D, 1.2D, k.age() * 0.08D, Shells.ease((8.0D - k.age()) / 5.0D), PLAGUE.packed());
            }
            for (int index = 0; index < Math.min(count, 8); index++) {
                Vec3 host = k.vector("h" + index, null);
                if (host != null) {
                    arcReel(k, k.brush("adapt:plague", "minecraft:witch"), k.anchor(), host, 2 + index, 8, 1.4D, 2);
                    int land = 10 + index;
                    if (k.age() >= land) {
                        double after = (k.age() - land + 1.0D) / Math.max(1.0D, k.lifetime() - land);
                        ElementLooks.ring(k, 4 + index, host.add(0.0D, -0.9D, 0.0D), Vec3.UP, 0.2D + 0.25D * Shells.ease(after), 0.12D,
                                Shells.ease(1.0D - after) + 0.15D, PLAGUE.packed());
                    }
                }
            }
            int generation = Math.max(1, Math.min(4, k.integer("generation", 1)));
            Looks.wave(k, 2, k.at(0.0D, -0.7D, 0.0D), 0.2D, 0.4D + generation * 0.3D, 1, 6, 6, PLAGUE.packed());
            if (k.at(1)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.5D, 0.6D);
            }

            if (k.at(4)) {
                k.sound("minecraft:entity.slime.squish_small", 0.6D, 0.6D);
            }
        });
        cues.cue("blood_wave", BloodThread.TICKS, TragOulCues::bloodWave);
        cues.cue("growth_wave", 14, (CueKit k) -> {
            double radius = k.number("radius", 4.0D);
            Looks.wave(k, 0, k.at(0.0D, -0.3D, 0.0D), 0.3D, radius, 0, 10, 3, GROWTH);
            if (k.at(4) || k.at(8)) {
                k.scatter(k.brush("adapt:sprout", "minecraft:happy_villager"), k.at(0.0D, -0.2D, 0.0D), 3, radius * 0.5D, 0.02D);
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

    static void bloodWave(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.wither.shoot", .22, 1.6);
            k.sound("minecraft:block.respawn_anchor.charge", .25, .9);
        }
        for (int i = 0; i < Math.min(8, k.integer("count", 0)); i++) {
            Vec3 mob = k.entity("t" + i);
            if (mob == null) continue;
            Vec3 span = mob.add(0, 1, 0).subtract(k.anchor());
            if (span.lengthSquared() < .01 || span.lengthSquared() > 80 * 80) continue;
            BloodThread thread = new BloodThread(span, i, k.number("d" + i, 1));
            double tick = k.age() + 1;
            if (thread.width(tick) <= 0) continue;
            Vec3[] knots = new Vec3[17];
            for (int part = 0; part < knots.length; part++) {
                knots[part] = thread.point(part / 16.0, tick);
            }
            MeshArt.taper(k, i, 0xAB2339, thread.width(tick), .88, knots);
        }
    }

    // Two uneven hooked splinters peel away from the body and fall back into the ground.
    static void nova(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.bone_block.break", .55, .65);
            k.sound("minecraft:block.respawn_anchor.deplete", .3, .85);
        }
        double spread = Math.clamp(k.number("radius", 4) * .19, .48, 1.32);
        for (int i = 0; i < 2; i++) {
            double t = (k.age() + 1 - i * 2) / 10.0;
            if (t <= 0 || t >= 1) continue;
            double lift = 4 * t * (1 - t);
            double bend = (i == 0 ? -1 : .72) * spread * Shells.ease(t * 1.7);
            double height = (i == 0 ? .79 : 1.17) * lift;
            MeshArt.taper(k, i, i == 0 ? k.color("tint", BLOOD).packed() : 0xE7D3B0, .10, lift,
                    new Vec3(.12 * bend, .06, -.08),
                    new Vec3(.63 * bend, .10 + .18 * height, -.21),
                    new Vec3(bend, .09 + .54 * height, .03),
                    new Vec3(.94 * bend, .06 + .82 * height, .17),
                    new Vec3(.61 * bend, .06 + height, .24));
        }
    }

    static void novaHit(CueKit k) {
        double t = k.age() / 4.0;
        MeshArt.taper(k, 0, k.color("tint", BLOOD).packed(), .055, 1 - t,
                new Vec3(-.41, .13 - .21 * t, .12), new Vec3(-.29, -.15 - .21 * t, .30),
                new Vec3(.04, -.18 - .21 * t, .4), new Vec3(.26, -.09 - .21 * t, .31));
    }

    private static void servants(CueSet cues) {
        cues.cue("rise", 22, (CueKit k) -> {
            int ticks = Math.max(4, Math.min(22, k.integer("ticks", 20)));
            if (k.age() <= ticks) {
                double rise = Math.min(Shells.ease((k.age() + 1.0D) / 4.0D), Shells.ease((ticks + 1.0D - k.age()) / 5.0D));
                ElementLooks.spikes(k, 0, k.anchor(), ElementLooks.BONE_TEXTURE, 0.6D, 0.75D * rise, 0.35D, 1.1D, Math.min(1.0D, rise * 2.0D),
                        0xE8E0CC);
                if (k.every(4)) {
                    k.scatter(k.block(null), k.at(0.0D, 0.05D, 0.0D), 2, 0.4D, 0.08D);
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
            Looks.gather(k, 0, k.anchor(), 1.3D, 2.0D, 0xE8E0CC);
            if (k.at(13)) {
                k.scatter(k.brush("adapt:soul_wisp", "minecraft:soul"), k.at(0.0D, 1.0D, 0.0D), 3, 0.3D, 0.02D);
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
            Looks.swirl(k, 0, k.anchor(), 0.5D, 0.4D + 1.6D * Shells.ease((k.age() + 1.0D) / 5.0D), k.age() * 0.08D, Looks.strength(k, 1.0D, 3.0D),
                    0xE8E0CC);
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
            if (k.at(0)) {
                k.point(k.brush("minecraft:enchanted_hit"), k.at(0, 0.5, 0), new Vec3(0, 0.04, 0));
            }
        });
        cues.cue("servant_blight", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:ash"), k.at(0, 0.5, 0), new Vec3(0, 0.04, 0));
            }
        });
        cues.cue("servant_mend", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:crimson_spore"), k.at(0, 0.5, 0), new Vec3(0, 0.04, 0));
            }
        });
        cues.cue("servant_threat", 5, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.skeleton.ambient", 0.3D, 1.6D);
            }
        });
        cues.cue("servant_crumble", 12, (CueKit k) -> {
            double fall = Shells.ease((k.age() + 1.0D) / k.lifetime());
            ElementLooks.spikes(k, 0, k.at(0.0D, -0.95D, 0.0D), ElementLooks.BONE_TEXTURE, 0.3D + 0.3D * fall, 0.7D * (1.0D - fall), -0.3D - 0.6D * fall,
                    1.0D, Shells.ease((k.lifetime() - k.age()) / 5.0D), 0xE8E0CC);
            Looks.wave(k, 1, k.at(0.0D, -0.95D, 0.0D), 0.2D, 0.8D, 4, 9, 3, 0xD8D0C0);
            if (k.at(0)) {
                k.scatter(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), 4, 0.25D, 0.1D);
                k.sound("minecraft:entity.skeleton.death", 0.7D, 1.3D);
                k.sound("minecraft:block.bone_block.break", 0.4D, 0.9D);
            }
        });
        cues.cue("sea_rise", 10, (CueKit k) -> {
            double life = (k.age() + 1.0D) / k.lifetime();
            ElementLooks.splash(k, 0, k.at(0.0D, -0.9D, 0.0D), 0.7D + 0.3D * life, 1.6D * Math.sin(Math.PI * Math.min(1.0D, life * 1.2D)),
                    Shells.ease((k.lifetime() - k.age()) / 4.0D));
            if (k.at(0)) {
                k.sound("minecraft:entity.player.splash", 0.7D, 0.8D);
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
            Looks.shell(k, 0, k.anchor(), 0.25D + 0.2D * Shells.ease((k.age() + 1.0D) / 3.0D), false, Shells.ease((6.0D - k.age()) / 4.0D), 0x4A3C5A);
            if (k.at(0)) {
                k.sound("minecraft:entity.wither.hurt", 0.3D, 1.6D);
            }
        });
        cues.cue("dark_slash", 6, (CueKit k) -> {
            Vec3 body = k.at(0.0D, 1.1D, 0.0D);
            Vec3 heading = CueKit.flat(k.heading());
            Vec3 side = CueKit.side(heading);
            double fade = Looks.strength(k, 1.0D, 4.0D);
            double swing = Shells.ease((k.age() + 1.0D) / 3.0D);
            ElementLooks.slash(k, 0, body, Vec3.UP.add(side.multiply(0.6D)), heading, 0.9D, 0.35D, Math.toRadians(-50.0D + 100.0D * swing), fade, 0x7A5AA0);
            if (k.age() >= 1) {
                double back = Shells.ease(k.age() / 3.0D);
                ElementLooks.slash(k, 1, body, Vec3.UP.subtract(side.multiply(0.6D)), heading, 0.9D, 0.35D, Math.toRadians(50.0D - 100.0D * back), fade, 0x7A5AA0);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.5D, 0.6D);
            }
            if (k.at(1)) {
                k.sound("minecraft:entity.phantom.bite", 0.4D, 0.7D);
            }
        });
        cues.cue("owner_trail", 1, (CueKit k) -> {
        });
        cues.cue("ghost_bow", 9, (CueKit k) -> {
            Vec3 aim = target(k, k.anchor()).subtract(k.anchor());
            Vec3 facing = aim.lengthSquared() > 1.0E-4D ? aim.normalize() : k.heading();
            double draw = 0.45D * Shells.ease((Math.min(3, k.age()) + 1.0D) / 4.0D);
            double fade = Looks.strength(k, 1.0D, 5.0D);
            Vec3 side = CueKit.side(facing);
            Vec3 up = side.cross(facing).normalize();
            Vec3 grip = k.anchor().subtract(facing.multiply(0.2D));
            ElementLooks.slash(k, 0, grip.subtract(facing.multiply(0.6D)), side, facing, 0.7D, 0.07D, 0.0D, fade, SOUL_CORD);
            Vec3 tipA = grip.subtract(facing.multiply(0.6D)).add(facing.multiply(0.7D * Math.cos(Math.toRadians(60.0D)))).add(up.multiply(0.7D * Math.sin(Math.toRadians(60.0D))));
            Vec3 tipB = grip.subtract(facing.multiply(0.6D)).add(facing.multiply(0.7D * Math.cos(Math.toRadians(60.0D)))).subtract(up.multiply(0.7D * Math.sin(Math.toRadians(60.0D))));
            Vec3 nock = grip.subtract(facing.multiply(draw));
            double string = k.age() < 3 ? fade : fade * 0.6D;
            Looks.tether(k, 1, tipA, nock, 0.012D, string, SOUL_CORD);
            Looks.tether(k, 2, nock, tipB, 0.012D, string, SOUL_CORD);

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
            Looks.wave(k, 0, k.anchor(), 0.1D, 0.55D, 5, 7, 1, 0xE8E0CC);
            if (k.at(5)) {
                k.sound("minecraft:block.bone_block.fall", 0.5D, 1.1D);
            }
        });
        cues.cue("bone_block_crack", 9, (CueKit k) -> {
            double burst = Shells.ease((k.age() + 1.0D) / 3.0D);
            ElementLooks.spikes(k, 0, k.at(0.0D, -0.9D, 0.0D), ElementLooks.BONE_TEXTURE, 0.3D + 0.3D * burst, 0.55D * burst, -0.5D, 0.9D,
                    Shells.ease((k.lifetime() - k.age()) / 5.0D), 0xF0E8D8);
            if (k.at(0)) {
                k.scatter(k.block(null), k.at(0.0D, -0.9D, 0.0D), 4, 0.3D, 0.1D);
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
            Looks.shell(k, 0, k.anchor(), 0.3D - 0.15D * Shells.ease((k.age() + 1.0D) / k.lifetime()), false,
                    Shells.ease((k.lifetime() - k.age()) / 5.0D), tint.packed());
            if (k.at(0)) {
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
            Looks.gather(k, 0, k.at(0.0D, -0.8D, 0.0D), 0.5D, 1.4D, 0xC0202C);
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

    /** Pull loose threads from the ground to the ribs, each arriving a little later. */
    static void pactThreads(CueKit k, Vec3 feet, int count) {
        for (int strand = 0; strand < count; strand++) {
            double age = k.age() - strand * 1.5;
            if (age < 0) {
                continue;
            }
            double side = strand == 1 ? -1 : 1;
            double reach = strand == 2 ? 0.58 : 1.0;
            double head = Shells.ease((age + 1) / 7);
            double tail = Shells.ease((age - 3) / 7);
            Vec3[] points = new Vec3[11];
            double[] widths = new double[points.length];
            for (int i = 0; i < points.length; i++) {
                double along = i / 10.0;
                double t = tail + (head - tail) * along;
                double loose = 1 - t;
                points[i] = new Vec3(side * (0.18 + reach * loose * (0.82 + 0.27 * Math.sin(t * 8 + strand))),
                        0.06 + t * t * (1.15 + 0.09 * strand),
                        loose * (0.41 * Math.cos(t * 7 + strand) - 0.18 * strand));
                widths[i] = 0.001 + 0.085 * Math.sin(along * Math.PI) * (head - tail);
            }
            k.mesh(strand, WorldMeshes.ribbon(MeshArt.BAND, feet, points, widths)
                    .tint(strand == 1 ? 0x791123 : 0xC42B36).alpha(k.envelope(2, 4)));
        }
    }

    private static void curses(CueSet cues) {
        cues.cue("curse", 14, (CueKit k) -> {
            double close = Shells.ease((k.age() + 1.0D) / 8.0D);
            Vec3 tip = k.at(0.66D - 0.22D * close, 2.52D - 0.62D * close, 0.14D);
            k.mesh(0, MeshArt.stroke(BrushPath.WISP, Shells.texture("line"), tip, new Vec3(-0.04, -1, 0.19),
                    0.64D - 0.18D * close, 0.09D, k.progress()).tint(0xB02030).alpha(k.envelope(2, 5)));
            if (k.at(6)) {
                k.point(k.dust(DARK_BLOOD, 0.65F), tip, new Vec3(-0.025, -0.08, 0.013));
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
            if (k.age() >= 6) {
                double after = (k.age() - 5.0D) / 4.0D;
                ElementLooks.ring(k, 0, k.at(0.0D, -0.4D, 0.0D), Vec3.UP, 0.15D + 0.3D * Shells.ease(after), 0.12D, Shells.ease(1.0D - after) + 0.1D,
                        tint.packed());
            }
            if (k.at(6)) {
                k.scatter(k.brush("adapt:plague", "minecraft:witch").tint(tint), k.anchor(), 5, 0.2D, 0.02D);
                k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.4D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.witch.throw", 0.4D, 0.8D);
            }
        });
        cues.cue("plague_mark", 8, (CueKit k) -> {
            Looks.swirl(k, 0, k.at(0.0D, -0.3D, 0.0D), 0.3D, 0.6D, k.age() * 0.08D, Looks.strength(k, 1.0D, 5.0D) * 0.8D, PLAGUE.packed());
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
            pactThreads(k, k.anchor(), 2);
            if (k.at(1)) {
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
            if (k.age() <= 16) {
                double out = Shells.ease((k.age() + 1.0D) / 9.0D);
                double strength = Math.min(Shells.ease((k.age() + 1.0D) / 2.0D), Shells.ease((16.0D - k.age()) / 7.0D));
                Looks.wave(k, 0, k.anchor(), 0.3D + (radius - 0.3D) * out, 0.6D, strength, SOUL_CORD);
            }
            if (k.at(5)) {
                k.scatter(k.brush("adapt:soul_wisp", "minecraft:soul"), k.at(0.0D, 0.5D, 0.0D), 3, radius * 0.4D, 0.02D);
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
            if (closing) {
                Looks.gather(k, 0, k.anchor(), 1.1D, 2.0D, EARTH);
            } else {
                Looks.wave(k, 0, k.anchor(), 0.4D, 1.5D, 0, 6, 3, EARTH);
            }
            if (k.at(0)) {
                k.scatter(k.block(k.id("earth", null)), k.at(0.0D, 0.3D, 0.0D), 4, 0.5D, 0.1D);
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
                k.cone(k.brush("adapt:dirt_clod", "minecraft:ash"), k.anchor(), Vec3.UP, 60.0D, 6, 0.1D, 0.22D);
                k.sound("minecraft:block.rooted_dirt.place", 0.7D, 0.7D);
            }
            Looks.wave(k, 0, k.at(0.0D, -0.45D, 0.0D), 0.2D, 0.9D, 0, 4, 4, EARTH);
            if (k.at(4)) {
                k.point(k.brush("adapt:bone_shard", "minecraft:crit"), k.at(0.1D, -0.2D, 0.0D), new Vec3(0.0D, 0.06D, 0.0D));
                k.sound("minecraft:block.gravel.break", 0.6D, 0.6D);
            }
        });
        cues.cue("bone_wall", 9, (CueKit k) -> {
            double height = Math.max(1.0D, k.integer("height", 2));
            Looks.wave(k, 0, k.at(0.0D, -0.45D, 0.0D), 0.3D, 1.0D, 0, 4, 3, 0xD8D0C0);
            double grow = Shells.ease((k.age() + 1.0D) / 5.0D);
            ElementLooks.spikes(k, 1, k.at(0.0D, -0.5D, 0.0D), ElementLooks.BONE_TEXTURE, 0.55D, height * grow, 0.3D, 1.1D,
                    Shells.ease((k.lifetime() - k.age()) / 3.0D), 0xE8E0CC);
            if (k.during(0, 4)) {
                double top = -0.5D + height * (k.age() + 1) / 5.0D;
                k.scatter(k.brush("adapt:bone_shard", "minecraft:crit"), k.at(0.0D, top, 0.0D), 1, 0.3D, 0.05D);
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
            if (k.age() <= 5) {
                double close = Shells.ease((k.age() + 1.0D) / 5.0D);
                ElementLooks.ring(k, 0, k.anchor(), Vec3.UP, Math.max(0.1D, 1.1D * (1.0D - close)), 0.2D, Math.min(1.0D, 1.6D - close), 0xA060D8);
            }
            if (k.age() >= 5) {
                double after = (k.age() - 4.0D) / 7.0D;
                Looks.swirl(k, 1, k.at(0.0D, -0.5D, 0.0D), 0.5D, 1.8D * Shells.ease(after * 1.5D), k.age() * 0.06D, Shells.ease(1.0D - after) + 0.05D, SOUL_CORD);
            }
            if (k.at(5)) {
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
            double swing = Shells.ease((k.age() + 1.0D) / 5.0D);
            ElementLooks.slash(k, 0, k.at(0.0D, 1.0D, 0.0D), Vec3.UP, heading, radius, Math.min(1.2D, radius * 0.35D),
                    Math.toRadians(-300.0D * swing), Looks.strength(k, 1.0D, 4.0D), 0xC0303A);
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
            double reach = Shells.ease((k.age() + 1.0D) / 3.0D);
            Looks.tether(k, 0, from, from.add(flight.multiply(reach)), 0.04D, Looks.strength(k, 1.0D, 4.0D), 0xE8E0CC);
            if (k.at(0)) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), flight, 25.0D, 5, 0.25D, 0.45D);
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
