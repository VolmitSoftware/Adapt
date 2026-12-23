package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues, Air Catch through Pack Brace. */
final class KineticsPairCuesA {
    static final int DRAIN_LIFE = 12;
    /** Blocks a first-person drainer's thread stops short of the camera. */
    static final double DRAIN_CLEAR = 1.5D;
    private static final double DRAIN_WIDTH = 0.04D;
    static final double BURST_AHEAD = 1.9D;
    static final double BURST_ASIDE = 0.8D;

    private KineticsPairCuesA() {
    }

    static void register(CueSet cues) {
        cues.cue("air_catch", 8, KineticsPairCuesA::airCatch);
        cues.cue("anvil_sparks", 1, KineticsPairCuesA::anvilSparks);
        cues.cue("bone_blast", 8, KineticsPairCuesA::boneBlast);
        cues.cue("bulwark_call", 24, KineticsPairCuesA::bulwarkCall);
        cues.cue("brewed_burst", 12, KineticsPairCuesA::brewedBurst);
        cues.cue("depth_charge", 22, KineticsPairCuesA::depthCharge);
        cues.cue("depth_dive", 1, KineticsPairCuesA::depthDive);
        cues.cue("golem_charge", 1, KineticsPairCuesA::golemCharge);
        cues.cue("golem_land", 8, KineticsPairCuesA::golemLand);
        cues.cue("golem_launch", 8, KineticsPairCuesA::golemLaunch);
        cues.cue("lance_drain", DRAIN_LIFE, KineticsPairCuesA::lanceDrain);
        cues.cue("lance_rally", 12, KineticsPairCuesA::lanceRally);
        cues.cue("lunge_shade", 40, KineticsPairCuesA::lungeShade);
        cues.cue("mount_surge", 7, KineticsPairCuesA::mountSurge);
        cues.cue("pack_brace", 8, KineticsPairCuesA::packBrace);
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
            MeshArt.taper(k, i, 0xF2E1BC, .12, Shells.ease((1 - t) * 3), knots);
        }
    }

    /**
     * Brewed Impact: the potion winds out of the blow as a two-strand corkscrew along {@code direction}, up from the
     * feet for a smash or through the target for a lance hit, and flicks open at its end. The strands and the flick are
     * the colors of the player's strongest beneficial effects, and a swirl of dust in each color bursts from the flick.
     */
    private static void brewedBurst(CueKit k) {
        Rgb tint = k.color("tint", new Rgb(150, 100, 220));
        Rgb second = k.color("tint2", tint);
        Rgb third = k.color("tint3", second);
        Vec3 given = k.vector("direction", Vec3.UP);
        Vec3 axis = given.lengthSquared() > 1.0E-6D ? given.normalize() : Vec3.UP;
        Vec3 foot = burstFoot(k, axis);
        MotionArt.thrust(k, 0, foot, foot.add(axis.multiply(1.4D)), 0.18D, 0, 8, tint.packed());
        MotionArt.thrust(k, 2, foot.add(0.12D, 0.0D, -0.12D), foot.add(axis.multiply(1.4D)).add(-0.12D, 0.0D, 0.12D),
                0.1D, 0, 8, second.packed());
        MotionArt.impact(k, 1, foot.add(axis.multiply(1.4D)), 0.9D, 6, 6, third.packed());
        if (k.at(6)) {
            Vec3 flick = foot.add(axis.multiply(1.4D));
            k.cone(k.dust(tint, 1.0F), flick, axis, 60.0D, 8, 0.05D, 0.2D);
            k.cone(k.dust(second, 1.0F), flick, axis, 60.0D, 8, 0.05D, 0.2D);
            k.cone(k.dust(third, 1.0F), flick, axis, 60.0D, 8, 0.05D, 0.2D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.5D);
        }
        if (k.at(6)) {
            k.sound("minecraft:entity.splash_potion.break", 0.5D, 1.3D);
        }
    }

    /** The foot of the corkscrew: on the ground ahead and aside for a smasher in first person, who stands inside it. */
    private static Vec3 burstFoot(CueKit k, Vec3 axis) {
        Vec3 look = CueKit.flat(k.args().vector(FxFrame.CAUSE_LOOK, Vec3.ZERO));
        if (axis.y() < 0.99D || look.lengthSquared() < 1.0E-6D || !k.firstPersonSelf("owner")) {
            return k.anchor();
        }
        Vec3 ahead = look.normalize();
        Vec3 spot = k.anchor().add(ahead.multiply(BURST_AHEAD)).add(CueKit.side(ahead).multiply(BURST_ASIDE));
        Vec3 ground = k.groundAt(spot);
        return ground == null ? spot : ground;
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

    /** Bulwark Call on a golem: iron plates ring out across the ground under it, and a rune light holds over its raised arms. */
    private static void bulwarkCall(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 6.0D));
        Vec3 floor = k.anchor();
        MotionArt.crack(k, 0, floor.add(0.0D, -0.07D, 0.0D), Math.min(radius, 3.0D), 0, 24, SkillMaterial.GOLEMANCY_IRON.packed());
        KineticStrokes.IRON_HEEL.draw(k, floor, 1.3D, SkillMaterial.GOLEMANCY_IRON.packed());
        Looks.shell(k, 1, floor.add(0.0D, 1.5D, 0.0D), 0.9D, false, MotionArt.strength(k, 0, 14, 0.35D), SkillMaterial.GOLEMANCY_RUNE.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.repair", 0.8D, 0.7D);
            k.scatter(k.brush("steel_spark"), floor.add(0.0D, 1.0D, 0.0D), 10, 0.7D, 0.05D);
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
            k.sound("minecraft:block.anvil.land", 0.35D, 0.78D);
        }
    }

    private static void golemLaunch(CueKit k) {
        KineticStrokes.LEAF_SPRING.draw(k, k.anchor(), 1, 0xBED1C7);
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.attack", 0.6D, 1.6D);
        }
    }

    /**
     * A blood thread pulls out of the target's wound to the drainer's chest and draws into them; the drainer in first
     * person sees it end short of the camera. Two drops fall from the wound and pool under the target.
     */
    private static void lanceDrain(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.sculk.spread", 0.6D, 0.9D);
        }
        Vec3 target = k.entity("target");
        if (target == null) {
            return;
        }
        Vec3 wound = target.add(0.0D, k.number("height", 1.8D) * 0.5D, 0.0D);
        int blood = SkillMaterial.TRAGOUL_BLOOD.packed();
        drainDrops(k, wound, blood);
        CueKit.Camera camera = k.camera();
        boolean own = k.firstPersonActor();
        Vec3 end = drainEnd(wound, k.anchor().add(0.0D, 1.0D, 0.0D), own && camera != null ? camera.position() : null);
        if (end == null) {
            return;
        }
        Vec3 span = end.subtract(wound);
        Vec3 tip = wound.add(span.multiply(MotionArt.through(k, 0, 5)));
        Vec3 root = wound.add(span.multiply(Math.max(0.0D, Math.min(1.0D, (k.age() - 4) / 7.0D))));
        double strength = MotionArt.strength(k, 0, DRAIN_LIFE, 0.4D);
        Vec3 last = root.add(tip.subtract(root).multiply(0.8D));
        Looks.tether(k, 0, root, last, DRAIN_WIDTH, strength, blood);
        Looks.tether(k, 1, last, tip, DRAIN_WIDTH, strength * (own ? k.nearCamera(tip) : 1.0D), blood);
    }

    /**
     * Where the drain thread ends: the chest, or for a first-person drainer with its camera at {@code camera} the point
     * on the thread {@link #DRAIN_CLEAR} short of the camera; null when the wound itself is within 1.6 of the camera.
     */
    static Vec3 drainEnd(Vec3 wound, Vec3 chest, Vec3 camera) {
        if (camera == null) {
            return chest;
        }
        Vec3 out = wound.subtract(camera);
        if (out.length() < 1.6D) {
            return null;
        }
        if (chest.subtract(camera).length() >= DRAIN_CLEAR) {
            return chest;
        }
        Vec3 span = chest.subtract(wound);
        double a = span.dot(span);
        double b = 2.0D * out.dot(span);
        double c = out.dot(out) - DRAIN_CLEAR * DRAIN_CLEAR;
        double root = Math.sqrt(Math.max(0.0D, b * b - 4.0D * a * c));
        double share = Math.max(0.0D, Math.min(1.0D, (-b - root) / (2.0D * a)));
        return wound.add(span.multiply(share));
    }

    /** Two drops that fall from the wound at the hit and lie pooled on the ground under it until the cue ends. */
    private static void drainDrops(CueKit k, Vec3 wound, int blood) {
        Vec3 floor = k.groundAt(wound);
        double bottom = floor == null ? wound.y() - 1.0D : floor.y() + 0.05D;
        double fade = KineticsGround.fading(k, 8, DRAIN_LIFE);
        for (int drop = 0; drop < 2; drop++) {
            double t = k.age() + drop * 0.6D;
            double y = Math.max(bottom, wound.y() - 0.04D * t * t);
            Vec3 at = new Vec3(wound.x() + (drop == 0 ? 0.08D : -0.06D), y, wound.z() + (drop == 0 ? -0.05D : 0.07D));
            k.mesh(2 + drop, WorldMeshes.sphere(MeshArt.BAND, at, 0.05D).tint(blood).alpha(fade));
        }
    }

    private static void lanceRally(CueKit k) {
        KineticStrokes.STANDARD.draw(k, k.anchor(), 1, 0xE6BE46);
        if (k.at(0)) {
            k.sound("minecraft:event.raid.horn", 0.25D, 1.8D);
        }
    }

    private static void lungeShade(CueKit k) {
        int ticks = Math.max(10, k.integer("ticks", 40));
        MotionArt.afterimage(k, 0, k.at(0.0D, -1.0D, 0.0D), Vec3.ZERO, 0, ticks, 0x3A3448);
        if (k.at(0)) {
            k.sound("minecraft:entity.phantom.flap", 0.3D, 0.6D);
        }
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
