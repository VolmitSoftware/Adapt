package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues, Air Catch through Pack Brace. */
final class KineticsPairCuesA {
    private static final Rgb BLOOD = new Rgb(150, 18, 24);
    private static final Rgb SCORCH = new Rgb(46, 36, 30);

    private KineticsPairCuesA() {
    }

    static void register(CueSet cues) {
        cues.cue("air_catch", 1, KineticsPairCuesA::airCatch);
        cues.cue("anvil_sparks", 1, KineticsPairCuesA::anvilSparks);
        cues.cue("bone_blast", 8, KineticsPairCuesA::boneBlast);
        cues.cue("braced_recoil", 1, KineticsPairCuesA::bracedRecoil);
        cues.cue("bramble_grow", 11, KineticsPairCuesA::brambleGrow);
        cues.cue("bramble_wither", 1, KineticsPairCuesA::brambleWither);
        cues.cue("brewed_burst", 7, KineticsPairCuesA::brewedBurst);
        cues.cue("burning_lance", 1, KineticsPairCuesA::burningLance);
        cues.cue("carried_fall", 1, KineticsPairCuesA::carriedFall);
        cues.cue("charge_echo", 20, KineticsPairCuesA::chargeEcho);
        cues.cue("charge_rewind", 7, KineticsPairCuesA::chargeRewind);
        cues.cue("coil_unwind", 9, KineticsPairCuesA::coilUnwind);
        cues.cue("crater_smash", 1, KineticsPairCuesA::craterSmash);
        cues.cue("debt_tick", 1, KineticsPairCuesA::debtTick);
        cues.cue("depth_charge", 14, KineticsPairCuesA::depthCharge);
        cues.cue("depth_dive", 1, KineticsPairCuesA::depthDive);
        cues.cue("desperate_zone", 7, KineticsPairCuesA::desperateZone);
        cues.cue("driven_in", 6, KineticsPairCuesA::drivenIn);
        cues.cue("driven_shafts", 3, KineticsPairCuesA::drivenShafts);
        cues.cue("fire_transfer", 9, KineticsPairCuesA::fireTransfer);
        cues.cue("golem_anchor", 1, KineticsPairCuesA::golemAnchor);
        cues.cue("golem_charge", 1, KineticsPairCuesA::golemCharge);
        cues.cue("golem_land", 1, KineticsPairCuesA::golemLand);
        cues.cue("golem_launch", 1, KineticsPairCuesA::golemLaunch);
        cues.cue("guard_stack", 1, KineticsPairCuesA::guardStack);
        cues.cue("hot_ripple", 9, KineticsPairCuesA::hotRipple);
        cues.cue("hunting_mark", 1, KineticsPairCuesA::huntingMark);
        cues.cue("kicked_dust", 40, KineticsPairCuesA::kickedDust);
        cues.cue("lance_drain", 10, KineticsPairCuesA::lanceDrain);
        cues.cue("lance_rally", 1, KineticsPairCuesA::lanceRally);
        cues.cue("long_arm", 5, KineticsPairCuesA::longArm);
        cues.cue("lunge_bore", 4, KineticsPairCuesA::lungeBore);
        cues.cue("lunge_shade", 40, KineticsPairCuesA::lungeShade);
        cues.cue("makers_mark", 1, KineticsPairCuesA::makersMark);
        cues.cue("mapped_skate", 1, KineticsPairCuesA::mappedSkate);
        cues.cue("mount_surge", 1, KineticsPairCuesA::mountSurge);
        cues.cue("pack_brace", 1, KineticsPairCuesA::packBrace);
    }

    private static Vec3 offset(CueKit k, double fallbackY) {
        return new Vec3(k.number("dx", 0.0D), k.number("dy", fallbackY), k.number("dz", 0.0D));
    }

    private static void airCatch(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("mass_mote"), k.anchor(), 0.6D, 14, -0.08D, false);
            k.sound("minecraft:entity.fishing_bobber.retrieve", 0.6D, 1.2D);
            k.sound("minecraft:entity.player.attack.knockback", 0.4D, 1.4D);
        }
    }

    private static void anvilSparks(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("forge_spark"), k.anchor(), heading.add(0.0D, 0.6D, 0.0D), 45.0D, 16, 0.2D, 0.45D);
            k.sound("minecraft:block.anvil.use", 0.5D, 1.6D);
            k.sound("minecraft:block.lava.pop", 0.4D, 1.2D);
        }
    }

    private static void boneBlast(CueKit k) {
        double radius = k.number("radius", 3.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.bone_block.break", 0.9D, 0.7D);
            k.sound("minecraft:entity.skeleton.death", 0.4D, 1.4D);
        }
        if (k.during(1, 8) && k.every(2)) {
            double reach = radius * CueMotifs.easeOut(k.age() / 8.0D);
            k.ring(k.brush("bone_dust"), k.at(0.0D, 0.1D, 0.0D), reach, (int) Math.min(36, 8 + radius * 4), 0.03D, 0.04D);
        }
    }

    private static void bracedRecoil(CueKit k) {
        Vec3 look = k.look();
        if (k.at(0)) {
            k.cone(k.brush("mass_mote"), k.anchor(), look.multiply(-1.0D), 25.0D, 8, 0.1D, 0.2D);
            k.sound("minecraft:item.crossbow.shoot", 0.6D, 0.6D);
        }
    }

    private static void brambleGrow(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.sweet_berry_bush.place", 0.7D, 0.8D);
        }
        if (k.at(10)) {
            k.sound("minecraft:block.azalea_leaves.place", 0.5D, 0.9D);
        }
    }

    private static void brambleWither(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.sweet_berry_bush.break", 0.6D, 0.7D);
        }
    }

    /**
     * Brewed Impact: the potion winds out of the blow as a two-strand corkscrew along {@code direction}, up from the
     * feet for a smash or through the target for a lance hit, and flicks open at its end.
     */
    private static void brewedBurst(CueKit k) {
        Rgb tint = k.color("tint", new Rgb(150, 100, 220));
        Vec3 given = k.vector("direction", Vec3.UP);
        Vec3 axis = given.lengthSquared() > 1.0E-6D ? given.normalize() : Vec3.UP;
        Vec3 first = CueKit.side(axis);
        Vec3 second = axis.cross(first).normalize();
        CueKit.Brush fume = k.dust(tint, 1.2F);
        if (k.age() <= 5) {
            int steps = k.count(3);
            for (int strand = 0; strand < 2; strand++) {
                for (int step = 0; step < steps; step++) {
                    double t = (k.age() + (double) step / steps) / 6.0D;
                    double angle = strand * Math.PI + Math.PI * 3.0D * t;
                    double radius = 0.45D * (1.0D - 0.6D * t);
                    Vec3 spoke = first.multiply(Math.cos(angle) * radius).add(second.multiply(Math.sin(angle) * radius));
                    k.point(fume, k.anchor().add(axis.multiply(1.4D * t)).add(spoke), axis.multiply(0.02D));
                }
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.5D);
        }
        if (k.at(6)) {
            k.disc(fume, k.anchor().add(axis.multiply(1.4D)), axis, 0.15D, 8, 0.12D, 0.04D);
            k.sound("minecraft:entity.splash_potion.break", 0.5D, 1.3D);
        }
    }

    private static void burningLance(CueKit k) {
    }

    private static void carriedFall(CueKit k) {
        if (k.at(0)) {
            k.disc(k.brush("tear_edge"), k.at(0.0D, 2.4D, 0.0D), Vec3.UP, 0.7D, 16, 0.05D, 0.0D);
            k.sound("adapt:agility.phase_through", 0.6D, 0.8D);
        }
    }

    private static void chargeEcho(CueKit k) {
        if (k.every(8)) {
            CueMotifs.silhouette(k, k.brush("afterimage"), k.at(0.0D, -1.0D, 0.0D), 6, Vec3.ZERO);
        }
        if (k.every(10)) {
            k.sound("minecraft:block.note_block.hat", 0.25D, 0.7D);
        }
    }

    private static void chargeRewind(CueKit k) {
        Vec3 offset = offset(k, 0.0D);
        double t = Math.min(1.0D, k.age() / 6.0D);
        if (k.age() <= 6) {
            CueMotifs.silhouette(k, k.brush("afterimage"), k.anchor().add(offset.multiply(1.0D - t)), 5, Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.5D);
            k.sound("minecraft:item.trident.return", 0.5D, 1.4D);
        }
    }

    private static void coilUnwind(CueKit k) {
        int coils = Math.max(1, Math.min(6, k.integer("coils", 1)));
        if (k.age() <= 8) {
            double unwind = k.age() / 8.0D;
            k.spiral(k.brush("spring"), k.at(0.0D, -0.4D, 0.0D), Vec3.UP, 0.3D + 0.5D * unwind, 0.8D, coils, 6 * coils, k.age() * 45.0D,
                    0.0D, 0.1D * unwind);
        }
        if (k.at(0)) {
            k.sound("adapt:kinetics.anvil_thud", 0.6D, 1.0D + 0.1D * coils);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.chain.break", 0.5D, 1.2D);
        }
    }

    private static void craterSmash(CueKit k) {
        if (k.at(0)) {
            CueMotifs.star(k, k.dust(SCORCH, 1.5F), k.at(0.0D, 0.05D, 0.0D), Vec3.UP, 8, 2.0D, 5);
            k.sound("adapt:kinetics.anvil_thud", 0.9D, 0.6D);
            k.sound("minecraft:block.stone.break", 0.7D, 0.6D);
        }
    }

    private static void debtTick(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.4D, 0.6D);
        }
    }

    /**
     * Depth Charge: three shock rings open one after another through the water at the diver's depth, each dragging a
     * wall of bubbles, the blast point boils upward, and where the surface is near a crown of spray breaks on it.
     */
    private static void depthCharge(CueKit k) {
        double radius = k.number("radius", 3.0D);
        double surface = k.number("surface", -1.0D);
        CueKit.Brush bubble = k.brush("bubble_stream", "minecraft:bubble");
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.explode", 0.5D, 0.6D);
            k.sound("minecraft:block.bubble_column.upwards_inside", 0.8D, 0.8D);
        }
        if (k.age() <= 8 && k.every(4)) {
            double reach = radius * (0.4D + 0.3D * (k.age() / 4));
            int points = (int) Math.min(64.0D, 8.0D + reach * 18.0D);
            k.ring(k.brush("tide_glint"), k.at(0.0D, 0.2D, 0.0D), reach, points, 0.0D, 0.0D);
            k.ring(bubble, k.at(0.0D, 0.1D, 0.0D), reach, points / 2, 0.02D, 0.12D);
        }
        if (k.age() <= 6) {
            k.cone(bubble, k.anchor(), Vec3.UP, 18.0D, 4, 0.15D, 0.4D);
        }
        if (surface >= 0.0D && k.at((int) Math.min(12.0D, 2.0D + surface * 1.5D))) {
            Vec3 top = k.at(0.0D, surface + 0.05D, 0.0D);
            k.ring(k.brush("tide_glint"), top, radius * 0.5D, (int) Math.min(48.0D, 8.0D + radius * 9.0D), 0.0D, 0.0D);
            k.ring(k.brush("minecraft:splash"), top, radius * 0.3D, 14, 0.08D, 0.3D);
            k.sound(Id.minecraft("entity.generic.splash"), top, 0.6D, 0.8D);
        }
    }

    private static void depthDive(CueKit k) {
    }

    private static void desperateZone(CueKit k) {
        double yaw = k.number("yaw", 0.0D);
        double span = k.number("span", 60.0D);
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Rgb tint = k.color("tint", new Rgb(220, 60, 50));
        Vec3 facing = Vec3.fromRotation((float) yaw, 0.0F);
        double reach = radius * CueMotifs.easeOut(Math.min(1.0D, (k.age() + 1) / 5.0D));
        if (k.age() <= 6 && k.every(2)) {
            k.arc(k.dust(tint, 1.2F), k.anchor(), facing, reach, span, (int) Math.min(30, 6 + span / 8.0D), 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.knockback", 0.6D, 0.8D);
        }
    }

    private static void drivenIn(CueKit k) {
        Rgb tint = k.color("tint", new Rgb(160, 120, 220));
        if (k.age() <= 5) {
            double ring = 1.0D - k.age() / 5.0D;
            k.ring(k.brush("minecraft:entity_effect").tint(tint), k.at(0.0D, 0.8D * ring, 0.0D), 0.2D + 0.5D * ring, 10, -0.05D, -0.1D);
        }
        if (k.at(5)) {
            k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.7D);
        }
    }

    private static void drivenShafts(CueKit k) {
        int arrows = Math.max(1, Math.min(8, k.integer("arrows", 1)));
        Vec3 heading = k.heading();
        if (k.at(0)) {
            for (int i = 0; i < arrows; i++) {
                Vec3 spot = k.anchor().add(k.gauss(0.25D), k.gauss(0.3D), k.gauss(0.25D));
                k.line(k.brush("fletch"), spot.subtract(heading.multiply(0.4D)), spot, 3, heading.multiply(0.05D));
            }
            k.sound("minecraft:entity.arrow.hit", 0.7D, 0.7D);
        }
        if (k.at(2)) {
            k.sound("minecraft:item.trident.hit", 0.5D, 0.8D);
        }
    }

    /**
     * Burning Lance's fire transfer: embers and sparks run a low arc from the spear hand to the target over four ticks
     * with a lick of flame at their head, then climb the target in a coil as it catches.
     */
    private static void fireTransfer(CueKit k) {
        Vec3 target = k.anchor();
        Vec3 hand = target.add(offset(k, 0.0D));
        Vec3 span = target.subtract(hand);
        Vec3 through = span.lengthSquared() > 1.0E-6D ? span.normalize() : k.heading();
        double bow = 0.35D * Math.min(1.0D, span.length() / 2.0D);
        if (k.at(0)) {
            k.sound("minecraft:item.firecharge.use", 0.6D, 1.1D);
        }
        if (k.age() <= 3) {
            int steps = k.count(6);
            for (int step = 0; step < steps; step++) {
                double t = (k.age() + (double) step / steps) / 4.0D;
                Vec3 spot = hand.add(span.multiply(t)).add(0.0D, Math.sin(Math.PI * t) * bow, 0.0D);
                k.point(k.brush("ember"), spot, new Vec3(k.gauss(0.01D), 0.02D, k.gauss(0.01D)));
                k.point(k.brush("forge_spark"), spot, through.multiply(0.06D).add(k.gauss(0.02D), 0.04D, k.gauss(0.02D)));
                if (step == steps - 1) {
                    k.point(k.brush("minecraft:flame"), spot, Vec3.ZERO);
                }
            }
        }
        if (k.at(4)) {
            k.cone(k.brush("forge_spark"), target, through.add(0.0D, 0.3D, 0.0D), 35.0D, 10, 0.15D, 0.35D);
            k.sound("minecraft:entity.blaze.shoot", 0.3D, 1.5D);
        }
        if (k.during(4, 8)) {
            double climb = (k.age() - 4) / 4.0D;
            Vec3 foot = target.add(0.0D, -0.6D + climb, 0.0D);
            k.spiral(k.brush("ember"), foot, Vec3.UP, 0.42D, 0.25D, 0.4D, 5, k.age() * 80.0D, 0.05D, 0.0D);
            k.spiral(k.brush("forge_spark"), foot, Vec3.UP, 0.42D, 0.25D, 0.4D, 4, k.age() * 80.0D + 180.0D, 0.08D, 0.02D);
            if (k.every(2)) {
                k.spiral(k.brush("minecraft:flame"), foot, Vec3.UP, 0.42D, 0.25D, 0.4D, 1, k.age() * 80.0D + 90.0D, 0.03D, 0.0D);
            }
        }
    }

    private static void golemAnchor(CueKit k) {
        if (k.at(0)) {
            CueMotifs.star(k, k.brush("rock_chip"), k.at(0.0D, 0.03D, 0.0D), Vec3.UP, 4, 0.5D, 2);
            k.sound("adapt:kinetics.chain_tension", 0.6D, 0.8D);
            k.sound("minecraft:entity.iron_golem.step", 0.5D, 1.3D);
        }
    }

    private static void golemCharge(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.at(0.0D, 0.1D, 0.0D), heading.multiply(-1.0D).add(0.0D, 0.4D, 0.0D), 35.0D, 8, 0.1D, 0.25D);
            k.sound("minecraft:entity.iron_golem.attack", 0.5D, 1.4D);
        }
    }

    private static void golemLand(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("dustwave"), k.anchor(), 0.3D, 16, 0.25D);
            k.sound("minecraft:entity.iron_golem.damage", 0.5D, 1.5D);
            k.sound("adapt:kinetics.anvil_thud", 0.5D, 1.3D);
        }
    }

    private static void golemLaunch(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("gust"), k.anchor(), 0.3D, 12, 0.2D);
            k.sound("minecraft:entity.iron_golem.attack", 0.6D, 1.6D);
        }
    }

    private static void guardStack(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.hit", 0.5D, 1.5D);
        }
    }

    /**
     * Hot Landing: the slam scorches a star into the floor, then a thin front of skipping sparks runs out along the
     * ground to where the fire ring lights, a few flames riding its edge and embers rising behind it.
     */
    private static void hotRipple(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Vec3 floor = k.anchor();
        if (k.at(0)) {
            CueMotifs.star(k, k.dust(SCORCH, 1.5F), floor.add(0.0D, -0.07D, 0.0D), Vec3.UP, 7, Math.min(radius, 1.6D), 5);
            k.sound("minecraft:item.firecharge.use", 0.8D, 0.7D);
        }
        if (k.during(1, 8)) {
            double reach = radius * CueMotifs.easeOut(k.age() / 8.0D);
            int points = (int) Math.min(48.0D, 10.0D + reach * 8.0D);
            k.ring(k.brush("forge_spark"), floor, reach, points, 0.1D, 0.1D);
            k.ring(k.brush("ember"), floor, reach * 0.9D, points / 2, 0.0D, 0.04D);
            if (k.every(2)) {
                k.ring(k.brush("minecraft:flame"), floor, reach, 5, 0.0D, 0.02D);
            }
        }
        if (k.at(8)) {
            k.ring(k.brush("brimstone"), floor, radius, (int) Math.min(12.0D, 3.0D + radius * 1.5D), 0.0D, 0.03D);
            k.sound("minecraft:block.fire.ambient", 0.6D, 1.0D);
        }
    }

    private static void huntingMark(CueKit k) {
        if (k.at(0)) {
            k.ring(k.dust(new Rgb(200, 50, 40), 1.0F), k.anchor(), 0.6D, 12, -0.04D, 0.0D);
            k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 0.5D);
        }
    }

    private static void kickedDust(CueKit k) {
        double radius = k.number("radius", 2.0D);
        double strength = k.envelope(4, 14);
        if (k.at(0)) {
            k.sound("minecraft:block.sand.break", 0.8D, 0.7D);
        }
        if (k.every(3)) {
            for (int i = 0; i < k.count(5, strength); i++) {
                Vec3 spot = k.at(k.gauss(radius * 0.5D), 0.3D + k.random().nextDouble() * 1.6D, k.gauss(radius * 0.5D));
                k.point(k.dust(new Rgb(150, 128, 96), 2.2F), spot, new Vec3(k.gauss(0.01D), 0.01D, k.gauss(0.01D)));
            }
        }
    }

    private static void lanceDrain(CueKit k) {
        Vec3 toPlayer = new Vec3(k.number("dx", 0.0D), 0.4D, k.number("dz", 0.0D));
        if (k.age() <= 10) {
            double t = Math.min(1.0D, (k.age() + 1) / 8.0D);
            Vec3 head = k.anchor().add(toPlayer.multiply(t));
            k.line(k.dust(BLOOD, 1.0F), k.anchor().add(toPlayer.multiply(Math.max(0.0D, t - 0.35D))), head, 5, Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.wither.hurt", 0.3D, 1.8D);
        }
    }

    private static void lanceRally(CueKit k) {
        if (k.at(0)) {
            k.ring(k.dust(new Rgb(230, 190, 70), 1.0F), k.at(0.0D, 0.2D, 0.0D), 0.5D, 12, -0.03D, 0.0D);
            k.sound("minecraft:event.raid.horn", 0.25D, 1.8D);
        }
    }

    private static void longArm(CueKit k) {
        Vec3 reach = offset(k, 0.0D);
        double t = Math.min(1.0D, (k.age() + 1) / 4.0D);
        if (k.age() <= 4) {
            k.line(k.brush("rune_line"), k.anchor().add(reach.multiply(0.2D)), k.anchor().add(reach.multiply(t)), 6, Vec3.ZERO);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.enchantment_table.use", 0.5D, 1.5D);
        }
    }

    private static void lungeBore(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("rock_chip"), k.anchor(), heading.multiply(-1.0D), 40.0D, 14, 0.15D, 0.35D);
            k.sound("minecraft:block.stone.break", 0.7D, 0.8D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.deepslate.break", 0.5D, 0.9D);
        }
    }

    private static void lungeShade(CueKit k) {
        int ticks = Math.max(10, k.integer("ticks", 40));
        double fade = Math.min(1.0D, Math.max(0.0D, (ticks - k.age()) / 10.0D));
        if (k.at(0)) {
            CueMotifs.silhouette(k, k.brush("shade"), k.at(0.0D, -1.0D, 0.0D), 14, Vec3.ZERO);
            k.sound("minecraft:entity.phantom.flap", 0.3D, 0.6D);
        }
        if (k.every(6) && k.age() < ticks) {
            CueMotifs.silhouette(k, k.brush("shade"), k.at(0.0D, -1.0D, 0.0D), (int) Math.round(5 * fade), Vec3.ZERO);
        }
    }

    private static void makersMark(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.use", 0.2D, 1.9D);
        }
    }

    private static void mappedSkate(CueKit k) {
    }

    private static void mountSurge(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.at(0.0D, 0.1D, 0.0D), heading.multiply(-1.0D).add(0.0D, 0.5D, 0.0D), 40.0D, 14, 0.15D, 0.3D);
            k.sound("minecraft:entity.horse.gallop", 0.8D, 1.1D);
            k.sound("minecraft:entity.horse.angry", 0.4D, 1.3D);
        }
    }

    private static void packBrace(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("dustwave"), k.anchor(), 0.2D, 10, 0.12D);
            k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.7D);
        }
    }
}
