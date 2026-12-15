package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;

/** Kinetics pair cues, Air Catch through Pack Brace. */
final class KineticsPairCuesA {
    private static final Rgb BLOOD = new Rgb(150, 18, 24);

    private KineticsPairCuesA() {
    }

    static void register(CueSet cues) {
        cues.cue("air_catch", 8, KineticsPairCuesA::airCatch);
        cues.cue("anvil_sparks", 1, KineticsPairCuesA::anvilSparks);
        cues.cue("bone_blast", 8, KineticsPairCuesA::boneBlast);
        cues.cue("braced_recoil", 1, KineticsPairCuesA::bracedRecoil);
        cues.cue("bramble_grow", 11, KineticsPairCuesA::brambleGrow);
        cues.cue("bramble_wither", 1, KineticsPairCuesA::brambleWither);
        cues.cue("brewed_burst", 12, KineticsPairCuesA::brewedBurst);
        cues.cue("burning_lance", 1, KineticsPairCuesA::burningLance);
        cues.cue("carried_fall", 10, KineticsPairCuesA::carriedFall);
        cues.cue("charge_echo", 20, KineticsPairCuesA::chargeEcho);
        cues.cue("charge_rewind", 7, KineticsPairCuesA::chargeRewind);
        cues.cue("coil_unwind", 9, KineticsPairCuesA::coilUnwind);
        cues.cue("crater_smash", 30, KineticsPairCuesA::craterSmash);
        cues.cue("debt_tick", 1, KineticsPairCuesA::debtTick);
        cues.cue("depth_charge", 22, KineticsPairCuesA::depthCharge);
        cues.cue("depth_dive", 1, KineticsPairCuesA::depthDive);
        cues.cue("desperate_zone", 8, KineticsPairCuesA::desperateZone);
        cues.cue("driven_in", 8, KineticsPairCuesA::drivenIn);
        cues.cue("driven_shafts", 8, KineticsPairCuesA::drivenShafts);
        cues.cue("fire_transfer", 11, KineticsPairCuesA::fireTransfer);
        cues.cue("golem_anchor", 14, KineticsPairCuesA::golemAnchor);
        cues.cue("golem_charge", 1, KineticsPairCuesA::golemCharge);
        cues.cue("golem_land", 8, KineticsPairCuesA::golemLand);
        cues.cue("golem_launch", 8, KineticsPairCuesA::golemLaunch);
        cues.cue("guard_stack", 1, KineticsPairCuesA::guardStack);
        cues.cue("hot_ripple", 20, KineticsPairCuesA::hotRipple);
        cues.cue("hunting_mark", 12, KineticsPairCuesA::huntingMark);
        cues.cue("kicked_dust", 40, KineticsPairCuesA::kickedDust);
        cues.cue("lance_drain", 10, KineticsPairCuesA::lanceDrain);
        cues.cue("lance_rally", 12, KineticsPairCuesA::lanceRally);
        cues.cue("long_arm", 7, KineticsPairCuesA::longArm);
        cues.cue("lunge_bore", 4, KineticsPairCuesA::lungeBore);
        cues.cue("lunge_shade", 40, KineticsPairCuesA::lungeShade);
        cues.cue("makers_mark", 1, KineticsPairCuesA::makersMark);
        cues.cue("mapped_skate", 1, KineticsPairCuesA::mappedSkate);
        cues.cue("mount_surge", 7, KineticsPairCuesA::mountSurge);
        cues.cue("pack_brace", 8, KineticsPairCuesA::packBrace);
    }

    private static Vec3 offset(CueKit k, double fallbackY) {
        return new Vec3(k.number("dx", 0.0D), k.number("dy", fallbackY), k.number("dz", 0.0D));
    }

    private static void airCatch(CueKit k) {
        Looks.shell(k, 0, k.anchor(), 0.9D - 0.6D * Shells.ease(MotionArt.through(k, 0, 6)), false,
                MotionArt.strength(k, 0, 8, 0.5D), Looks.tint(k));
        if (k.at(0)) {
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

    static void boneBlast(CueKit k) {
        double radius = k.number("radius", 3.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.bone_block.break", 0.9D, 0.7D);
            k.sound("minecraft:entity.skeleton.death", 0.4D, 1.4D);
        }
        // The ordinary nova stops at the corpse. A second low, pale stroke skips out to distant hits.
        if (k.vector("reach0", null) == null) {
            KineticStrokes.MARROW.draw(k, k.anchor(), Math.min(radius, 1.5), 0xEDE6D0);
            return;
        }
        double t = (k.age() + 1) / 8.0;
        double head = Shells.ease(t * 1.4);
        double tail = Shells.ease((t - .29) / .71);
        for (int i = 0; i < 3; i++) {
            Vec3 reach = k.vector("reach" + i, null);
            if (reach == null || reach.lengthSquared() < .01) continue;
            Vec3 side = CueKit.side(reach.normalize());
            Vec3[] knots = new Vec3[17];
            for (int j = 0; j < knots.length; j++) {
                double u = tail + (head - tail) * j / 16;
                double skip = Math.abs(Math.sin(u * 7.8));
                knots[j] = reach.multiply(u).add(side.multiply(.24 * Math.sin(9 * u) * (1 - u)))
                        .add(0, .055 + (.32 + .23 * u) * skip, 0);
            }
            MeshArt.taper(k, i, 0xF2E1BC, .073, Shells.ease((1 - t) * 3), knots);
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
        MotionArt.thrust(k, 0, k.anchor(), k.anchor().add(axis.multiply(1.4D)), 0.18D, 0, 8, tint.packed());
        MotionArt.impact(k, 1, k.anchor().add(axis.multiply(1.4D)), 0.9D, 6, 6, tint.packed());
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.5D);
        }
        if (k.at(6)) {
            k.sound("minecraft:entity.splash_potion.break", 0.5D, 1.3D);
        }
    }

    private static void burningLance(CueKit k) {
    }

    private static void carriedFall(CueKit k) {
        KineticStrokes.FALL.draw(k, k.anchor(), 1, 0xB070E0);
        if (k.at(0)) {
            k.sound("adapt:agility.phase_through", 0.6D, 0.8D);
        }
    }

    private static void chargeEcho(CueKit k) {
        int window = k.age() / 8;
        MotionArt.afterimage(k, window % 2, k.at(0.0D, -1.0D, 0.0D), k.motion().multiply(-1.0D), window * 8, 10, 0xC4B0FF);
        if (k.every(10)) {
            k.sound("minecraft:block.note_block.hat", 0.25D, 0.7D);
        }
    }

    private static void chargeRewind(CueKit k) {
        Vec3 offset = offset(k, 0.0D);
        double t = Math.min(1.0D, k.age() / 6.0D);
        MotionArt.afterimage(k, 0, k.anchor().add(offset.multiply(1.0D - t)), Vec3.ZERO, 0, 7, 0xC4B0FF);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.5D);
            k.sound("minecraft:item.trident.return", 0.5D, 1.4D);
        }
    }

    private static void coilUnwind(CueKit k) {
        int coils = Math.max(1, Math.min(6, k.integer("coils", 1)));
        double unwind = Math.min(1.0D, k.age() / 8.0D);
        Looks.swirl(k, 0, k.at(0.0D, -0.4D, 0.0D), 0.3D + 0.5D * unwind, 0.8D + 0.2D * coils, k.age() * 0.12D * coils,
                MotionArt.strength(k, 0, 9, 0.5D), 0xB8E890);
        if (k.at(0)) {
            k.sound("adapt:kinetics.anvil_thud", 0.6D, 1.0D + 0.1D * coils);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.chain.break", 0.5D, 1.2D);
        }
    }

    private static void craterSmash(CueKit k) {
        MotionArt.crack(k, 0, k.anchor(), 2.0D, 0, 30, 0x6A5A50);
        if (k.at(0)) {
            k.sound("adapt:kinetics.anvil_thud", 0.9D, 0.6D);
            k.sound("minecraft:block.stone.break", 0.7D, 0.6D);
        }
    }

    private static void debtTick(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.4D, 0.6D);
        }
    }

    /** Two currents peel apart at depth. A delayed crest breaks at the surface. */
    private static void depthCharge(CueKit k) {
        double radius = k.number("radius", 3.0D);
        double surface = k.number("surface", -1.0D);
        CueKit.Brush bubble = k.brush("bubble_stream", "minecraft:bubble");
        int tide = 0x7FD0F0;
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.explode", 0.5D, 0.6D);
            k.sound("minecraft:block.bubble_column.upwards_inside", 0.8D, 0.8D);
        }
        KineticStrokes.UNDERTOW.draw(k, k.at(0, .15, 0), radius, tide);
        if (k.age() <= 6 && k.every(2)) {
            k.cone(bubble, k.anchor(), Vec3.UP, 18.0D, 2, 0.15D, 0.4D);
        }
        if (surface >= 0.0D) {
            int rise = (int) Math.min(12.0D, 2.0D + surface * 1.5D);
            Vec3 top = k.at(0.0D, surface + 0.05D, 0.0D);
            KineticStrokes.BREAKER.draw(k, top, k.heading(), radius * .6, tide, rise);
            if (k.at(rise)) {
                k.point(k.brush("minecraft:splash"), top, new Vec3(0.0D, 0.2D, 0.0D));
                k.sound(Id.minecraft("entity.generic.splash"), top, 0.6D, 0.8D);
            }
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
        MotionArt.sweep(k, 0, k.anchor(), facing, radius, span, 0, 8, tint.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.knockback", 0.6D, 0.8D);
        }
    }

    private static void drivenIn(CueKit k) {
        Rgb tint = k.color("tint", new Rgb(160, 120, 220));
        KineticStrokes.PUNCTURE.draw(k, k.anchor(), 1, tint.packed());
        if (k.at(5)) {
            k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.7D);
        }
    }

    private static void drivenShafts(CueKit k) {
        int arrows = Math.max(1, Math.min(8, k.integer("arrows", 1)));
        Vec3 heading = k.heading();
        Random spread = new Random(Double.doubleToLongBits(MotionArt.seed(k.anchor())));
        for (int i = 0; i < arrows; i++) {
            Vec3 spot = k.anchor().add(spread.nextGaussian() * 0.25D, spread.nextGaussian() * 0.3D, spread.nextGaussian() * 0.25D);
            MotionArt.thrust(k, i, spot.subtract(heading.multiply(0.5D)), spot, 0.05D, 0, 8, 0xE8DCC0);
        }
        if (k.at(0)) {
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
        Looks.swirl(k, 0, target.add(0.0D, -0.6D, 0.0D), 0.42D, 1.4D, k.age() * 0.1D, MotionArt.strength(k, 4, 7, 0.5D), 0xFF9A4A);
    }

    private static void golemAnchor(CueKit k) {
        KineticStrokes.IRON_HEEL.draw(k, k.anchor(), 1, 0x9FACA5);
        if (k.at(0)) {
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
        KineticStrokes.BUCKLE.draw(k, k.anchor(), 1.28, 0xC5A582);
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.damage", 0.5D, 1.5D);
            k.sound("adapt:kinetics.anvil_thud", 0.5D, 1.3D);
        }
    }

    private static void golemLaunch(CueKit k) {
        KineticStrokes.LEAF_SPRING.draw(k, k.anchor(), 1, 0xBED1C7);
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.attack", 0.6D, 1.6D);
        }
    }

    private static void guardStack(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.hit", 0.5D, 1.5D);
        }
    }

    /** Two tongues of flame skim the ground at different speeds. */
    private static void hotRipple(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Vec3 floor = k.anchor();
        MotionArt.crack(k, 0, floor.add(0.0D, -0.07D, 0.0D), Math.min(radius, 1.6D), 0, 20, 0x7A4A30);
        KineticStrokes.SCALD.draw(k, floor, radius, 0xFF9A4A);
        if (k.at(0)) {
            k.sound("minecraft:item.firecharge.use", 0.8D, 0.7D);
        }
        if (k.at(8)) {
            k.scatter(k.brush("brimstone"), floor, (int) Math.min(12.0D, 3.0D + radius * 1.5D), radius * 0.6D, 0.03D);
            k.sound("minecraft:block.fire.ambient", 0.6D, 1.0D);
        }
    }

    private static void huntingMark(CueKit k) {
        KineticStrokes.TRACK.draw(k, k.anchor(), 1, 0xC83228);
        if (k.at(0)) {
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
        double t = Math.min(1.0D, (k.age() + 1) / 6.0D);
        Looks.tether(k, 0, k.anchor(), k.anchor().add(toPlayer.multiply(t)), 0.05D, MotionArt.strength(k, 0, 10, 0.4D),
                BLOOD.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.wither.hurt", 0.3D, 1.8D);
        }
    }

    private static void lanceRally(CueKit k) {
        KineticStrokes.STANDARD.draw(k, k.anchor(), 1, 0xE6BE46);
        if (k.at(0)) {
            k.sound("minecraft:event.raid.horn", 0.25D, 1.8D);
        }
    }

    private static void longArm(CueKit k) {
        Vec3 reach = offset(k, 0.0D);
        MotionArt.thrust(k, 0, k.anchor().add(reach.multiply(0.2D)), k.anchor().add(reach), 0.08D, 0, 7, Looks.tint(k));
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
        MotionArt.afterimage(k, 0, k.at(0.0D, -1.0D, 0.0D), Vec3.ZERO, 0, ticks, 0x3A3448);
        if (k.at(0)) {
            k.sound("minecraft:entity.phantom.flap", 0.3D, 0.6D);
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
        KineticStrokes.HOOF_KICK.draw(k, k.anchor(), 1, 0xC59963);
        if (k.at(0)) {
            k.sound("minecraft:entity.horse.gallop", 0.6D, 0.92D);
        }
    }

    private static void packBrace(CueKit k) {
        KineticStrokes.DUG_IN.draw(k, k.anchor(), 1, 0xA48B6E);
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.7D);
        }
    }
}
