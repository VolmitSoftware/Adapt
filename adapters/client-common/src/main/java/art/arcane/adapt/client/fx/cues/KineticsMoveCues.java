package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics' kernel and adaptation cues: hops, bounces, dives, braces, lunges and shocks. */
final class KineticsMoveCues {
    private static final Rgb HEAT = new Rgb(255, 140, 50);
    private static final Rgb PALE = new Rgb(229, 201, 186);
    private static final Rgb STEEL = new Rgb(214, 222, 232);
    /** Blocks per tick below which a body counts as at rest. */
    private static final double REST_SPEED = 0.05D;

    private KineticsMoveCues() {
    }

    static void register(CueSet cues) {
        cues.cue("moon_hop", 8, KineticsMoveCues::moonHop);
        cues.cue("bounce", 8, KineticsMoveCues::bounce);
        cues.cue("cushion", 1, KineticsMoveCues::cushion);
        cues.cue("skate", 1, KineticsMoveCues::skate);
        cues.cue("skate_brake", 1, KineticsMoveCues::skateBrake);
        cues.cue("dive", 1, KineticsMoveCues::dive);
        cues.cue("hang", 1, KineticsMoveCues::hang);
        cues.cue("mass_shift", 10, KineticsMoveCues::massShift);
        cues.cue("planted", 1, KineticsMoveCues::planted);
        cues.cue("meteor", 60, KineticsMoveCues::meteor);
        cues.cue("windburst", 10, KineticsMoveCues::windburst);
        cues.cue("brace", 14, KineticsMoveCues::brace);
        cues.cue("spring", 8, KineticsMoveCues::spring);
        cues.cue("reach_arc", 6, KineticsMoveCues::reachArc);
        cues.cue("charge", 7, KineticsMoveCues::charge);
        cues.cue("lunge", 1, KineticsMoveCues::lunge);
        cues.cue("conductor_surge", 1, KineticsMoveCues::conductorSurge);
        cues.cue("hoof_impact", 1, KineticsMoveCues::hoofImpact);
        cues.cue("dead_zone", 1, KineticsMoveCues::deadZone);
        cues.cue("comet", 11, KineticsMoveCues::comet);
        cues.cue("momentum_bank", 9, KineticsMoveCues::momentumBank);
        cues.cue("impact", 1, KineticsMoveCues::impact);
        cues.cue("glint", 6, KineticsMoveCues::glint);
        cues.cue("riposte", 1, KineticsMoveCues::riposte);
    }

    private static void moonHop(CueKit k) {
        MotionArt.gust(k, 0, k.anchor(), 0.3D, 1.3D, 0, 8, 0xE8E0FF);
        if (k.at(0)) {
            Vec3 front = CueMotifs.ahead(k, 1.6D, 0.2D);
            Vec3 side = CueKit.side(k.heading());
            double lift = 0.08D + 0.04D * Math.max(0.0D, 1.0D - k.number("gravity", 0.5D));
            for (int i = -2; i <= 2; i++) {
                k.point(k.brush("mass_mote"), front.add(side.multiply(0.35D * i)), new Vec3(0.0D, lift, 0.0D));
            }
            k.sound("minecraft:entity.breeze.jump", 0.4D, 0.7D);
        }
    }

    private static void bounce(CueKit k) {
        // Soft rebound leaves three stretching drops at the landing point.
        for (int i = 0; i < 3; i++) {
            double t = k.progress();
            double rise = t * (1 - t) * (1.3 + i * 0.49);
            Vec3 at = k.at((i - 1) * (0.2 + 0.44 * t), 0.07 + rise, (i == 1 ? -1 : 1) * 0.31);
            double size = (1 - t * t) * 0.12;
            k.mesh(i, WorldMeshes.sprite(Shells.texture("star"), at, size, size * (1 + rise * 2))
                    .turn((1 - i) * t).tint(0xACFF99));
        }
        if (k.at(0)) {
            k.sound("adapt:kinetics.rubber_thud", 0.7D, 1.0D);
        }
    }

    private static void cushion(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.wool.fall", 0.6D, 0.8D);
        }
    }

    private static void skate(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.chain.step", 0.15D, 1.8D);
        }
    }

    private static void skateBrake(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.at(0.0D, 0.05D, 0.0D).add(heading.multiply(0.3D)), heading.add(0.0D, 0.5D, 0.0D), 30.0D, 12, 0.15D,
                    0.3D);
            k.sound("minecraft:block.gravel.step", 0.6D, 0.8D);
            k.sound("minecraft:block.grindstone.use", 0.25D, 1.6D);
        }
    }

    /**
     * Terminal Toggle's dive: streaks rush back past the falling body and vapour rings peel off in its wake, under one
     * wind loop that rises with the fall. A body that is not moving draws nothing and keeps only a low wind.
     */
    private static void dive(CueKit k) {
        Vec3 motion = k.motion();
        double speed = motion.length();
        double pace = Math.min(3.0D, speed);
        double moving = Math.max(0.0D, Math.min(1.0D, (speed - REST_SPEED) / 0.5D));
        double strength = k.envelope(8, 0) * moving;
        Vec3 body = k.at(0.0D, 0.9D, 0.0D);
        k.loop("adapt:kinetics.wind_loop", Math.min(0.7D, 0.12D + pace * 0.25D), 0.9D + Math.min(0.7D, pace * 0.3D));
        if (k.at(0)) {
            k.sound("minecraft:entity.phantom.swoop", 0.5D, 1.4D);
        }
        if (strength <= 0.0D) {
            return;
        }
        Vec3 fall = motion.multiply(1.0D / speed);
        boolean own = k.firstPersonActor();
        Vec3 first = CueKit.side(fall);
        Vec3 second = fall.cross(first).normalize();
        CueKit.Brush streak = k.brush("speedline");
        int streaks = k.count(own ? 8 : 4, strength);
        for (int i = 0; i < streaks; i++) {
            double angle = k.random().nextDouble() * Math.PI * 2.0D;
            double radius = own ? 1.7D + k.random().nextDouble() * 0.9D : 0.4D + k.random().nextDouble() * 0.5D;
            double lead = own ? pace * (2.0D + k.random().nextDouble() * 4.0D) : -k.random().nextDouble() * 1.4D;
            Vec3 head = body.add(first.multiply(Math.cos(angle) * radius)).add(second.multiply(Math.sin(angle) * radius))
                    .add(fall.multiply(lead));
            k.streak(streak, head, fall.multiply(-1.0D));
        }
        if (!own && strength > 0.3D) {
            int window = k.age() / 8;
            MotionArt.gust(k, window % 2, body.subtract(fall.multiply(0.6D)), fall, 0.2D, 0.8D, window * 8, 8, MotionArt.WHITE);
        }
    }

    /**
     * Terminal Toggle's hang: glints circle the drifting body and stay where they were lit, so a slow helix hangs in the
     * air while ribbons of air lift from under its feet, under the same wind loop held low. The actor's own helix is lit
     * down the fall in three twisting strands, so they sink through it instead of leaving it overhead.
     */
    private static void hang(CueKit k) {
        double strength = k.envelope(10, 0);
        boolean own = k.firstPersonActor();
        double radius = own ? 1.2D : 0.75D;
        Vec3 motion = k.motion();
        double speed = motion.length();
        Vec3 ahead = own && speed > REST_SPEED ? motion.multiply(Math.min(8.0D, 5.0D / speed)) : Vec3.ZERO;
        k.loop("adapt:kinetics.wind_loop", 0.16D, 0.55D);
        MotionArt.gust(k, 0, k.at(0.0D, 1.3D, 0.0D), Vec3.UP, 0.2D, 0.9D, 0, 8, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_elytra", 0.5D, 0.8D);
        }
        CueKit.Brush glint = k.brush("ore_glint").tint(PALE);
        if (own && speed > REST_SPEED) {
            int rungs = k.count(4, strength);
            for (int strand = 0; strand < 3; strand++) {
                for (int rung = 0; rung < rungs; rung++) {
                    double step = (double) rung / rungs;
                    Vec3 spoke = CueKit.turn(new Vec3(radius, 0.0D, 0.0D), (k.age() + step) * 24.0D + strand * 120.0D);
                    k.point(glint, k.at(spoke.x(), 0.1D, spoke.z()).add(ahead).add(motion.multiply(step)), Vec3.ZERO);
                }
            }
        } else if (k.every(2)) {
            int strands = k.count(2, strength);
            for (int strand = 0; strand < strands; strand++) {
                Vec3 spoke = CueKit.turn(new Vec3(radius, 0.0D, 0.0D), k.age() * 9.0D + strand * 180.0D);
                k.point(glint, k.at(spoke.x(), 0.1D, spoke.z()), Vec3.ZERO);
            }
        }
        if (k.every(own ? 3 : 5) && k.count(1, strength) > 0) {
            Vec3 spoke = CueKit.turn(new Vec3(radius * 0.7D, 0.0D, 0.0D), k.random().nextDouble() * 360.0D);
            k.point(k.brush("gust"), k.at(spoke.x(), -0.3D, spoke.z()).add(ahead), new Vec3(0.0D, 0.07D, 0.0D));
        }
    }

    private static void massShift(CueKit k) {
        int form = k.integer("form", 0);
        boolean pocket = form == 2;
        boolean titan = form == 1;
        Vec3 body = k.at(0.0D, 0.9D, 0.0D);
        double t = Shells.ease(MotionArt.through(k, 0, 6));
        double radius = pocket ? 1.0D - 0.7D * t : titan ? 0.4D + 0.9D * t : 0.4D + 0.5D * t;
        Looks.shell(k, 0, body, radius, false, MotionArt.strength(k, 0, 10, 0.6D), Looks.tint(k));
        if (titan) {
            MotionArt.gust(k, 2, k.anchor(), 0.4D, 2.2D, 0, 9, MotionArt.WHITE);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.6D, pocket ? 1.6D : titan ? 0.6D : 1.0D);
        }
        if (k.at(4)) {
            k.sound(pocket ? "minecraft:block.amethyst_cluster.step" : "minecraft:block.anvil.land", 0.3D, pocket ? 1.8D : titan ? 0.5D : 0.9D);
        }
    }

    private static void planted(CueKit k) {
        if (k.flag("release")) {
            k.sound("minecraft:block.chain.break", 0.3D, 1.25D);
        } else {
            k.sound("adapt:kinetics.chain_tension", 0.5D, 0.9D);
        }
    }

    private static void meteor(CueKit k) {
        double fall = -k.motion().y();
        double cap = k.number("cap", 3.0D);
        if (k.age() > 2 && fall < 0.05D) {
            return;
        }
        double heat = Math.max(0.0D, Math.min(1.0D, (fall - 0.6D) / Math.max(0.1D, cap - 0.6D)));
        if (heat <= 0.0D) {
            return;
        }
        if (k.every(2)) {
            k.cone(k.dust(HEAT, 1.2F), k.at(0.0D, 0.2D, 0.0D), Vec3.UP, 25.0D, (int) Math.round(3 * heat), 0.05D, 0.15D);
        }
        if (k.every(10)) {
            k.sound("minecraft:entity.blaze.burn", (float) (0.2D + 0.3D * heat), 0.6D + 0.4D * heat);
        }
    }

    private static void windburst(CueKit k) {
        double radius = k.number("radius", 3.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.breeze.wind_burst", 0.8D, 0.8D);
        }
        MotionArt.gust(k, 0, k.anchor(), 0.4D, radius, 1, 9, 0xEDE4D2);
    }

    /** Heel stays planted as a pair of greaves folds in from the sides. */
    static void brace(CueKit k) {
        Vec3 forward = k.heading();
        Vec3 side = CueKit.side(forward);
        for (int i = 0; i < 2; i++) {
            double close = Shells.ease((k.age() + 1 - i * 2) / 6.0);
            if (close <= 0) continue;
            Vec3 out = side.multiply(i == 0 ? 1 : -1);
            Vec3 heel = out.multiply(.23).subtract(forward.multiply(.14));
            Vec3 knee = out.multiply(.57 - .29 * close).add(0, .23 + .39 * close, 0);
            MeshArt.taper(k, i, i == 0 ? 0xCCC5AE : 0x9DB8C9, .094, Math.min(1, (13 - k.age()) / 6.0),
                    heel.add(0, .07, 0), heel.add(forward.multiply(.2)).add(0, .13, 0),
                    knee.add(forward.multiply(.16)).add(0, -.1, 0), knee, knee.subtract(forward.multiply(.14)));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.7D, 0.8D);
        }
    }

    private static void spring(CueKit k) {
        // A hard landing buckles two short steel strips against the greaves, then kicks them back up.
        Vec3 side = CueKit.side(k.heading());
        for (int i = 0; i < 2; i++) {
            Vec3 out = side.multiply(i == 0 ? -1 : 1);
            double h = 0.6 - 0.48 * Math.sin(Math.PI * Math.sqrt(k.progress()));
            Vec3[] strip = {Vec3.ZERO, out.multiply(0.15).add(0, 0.23 * h, 0), out.multiply(0.05).add(0, 0.6 * h, 0),
                    out.multiply(0.18).add(0, h, 0)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, k.at(0, 0.05, 0).add(out.multiply(0.23)), strip,
                    new double[]{0.02, 0.09, 0.05, 0.001}).tint(STEEL.packed()).alpha(1 - k.progress() * k.progress()));
        }
        if (k.at(0)) {
            k.sound("adapt:kinetics.rubber_thud", 0.6D, 1.4D);
        }
    }

    /**
     * Phalanx Reach's thrust: a streak runs out along the spear's line through the reach it gained, capped by a thin
     * ribbon that opens from the middle at its far end.
     */
    private static void reachArc(CueKit k) {
        double bonus = Math.max(0.3D, k.number("reach", 1.0D));
        double range = Math.max(bonus + 1.8D, k.number("range", 3.0D + bonus));
        Vec3 aim = k.look();
        Vec3 eye = k.at(0.0D, 1.5D, 0.0D);
        MotionArt.thrust(k, 0, eye.add(aim.multiply(range - bonus - 1.0D)), eye.add(aim.multiply(range)), 0.07D, 0, 5,
                MotionArt.WHITE);
        MotionArt.sweep(k, 1, eye, aim.cross(CueKit.side(aim)), aim, range, 24.0D, 0.18D, 1, 5, STEEL.packed());
    }

    /** The jab peels a short slip of wind off the running player's leading arm. */
    static void charge(CueKit k) {
        Vec3 forward = k.heading();
        Vec3 side = CueKit.side(forward);
        double progress = k.age() / 6.0;
        double reach = .62 + .6 * Math.clamp(k.number("bonus", .3), 0, 1.25);
        Vec3 shoulder = side.multiply(.37).add(0, 1.19, 0);
        Vec3 tip = shoulder.add(forward.multiply(reach * (.5 + progress)));
        MeshArt.taper(k, 0, 0xDCF3F9, .065, .94 * (1 - progress),
                shoulder.subtract(forward.multiply(.72 - progress)).add(0, -.18, 0),
                shoulder.add(side.multiply(.13)).add(0, -.04, 0),
                tip.subtract(forward.multiply(.25)).add(0, .09, 0), tip, tip.add(forward.multiply(.17)).add(0, .06, 0));
        if (k.at(0)) {
            k.sound("minecraft:item.trident.riptide_1", 0.5D, 1.3D);
        }
    }

    private static void lunge(CueKit k) {
        Vec3 direction = k.vector("direction", k.look());
        if (k.at(0)) {
            k.cone(k.brush("gust"), k.at(0.0D, 1.0D, 0.0D), direction.multiply(-1.0D), 30.0D, 8, 0.1D, 0.25D);
            k.sound("minecraft:entity.player.attack.sweep", 0.6D, 0.9D);
            k.sound("minecraft:item.trident.riptide_1", 0.4D, 1.4D);
        }
    }

    /** Lunge Conductor's surge: a pale coil wound along the lunge that unwinds forward in shrinking rings. */
    private static void conductorSurge(CueKit k) {
        Vec3 direction = k.vector("direction", k.look());
        Vec3 along = direction.lengthSquared() > 1.0E-6D ? direction.normalize() : k.look();
        if (k.at(0)) {
            k.cone(k.brush("gust"), k.anchor(), along.multiply(-1.0D), 25.0D, 4, 0.08D, 0.18D);
            k.sound("minecraft:item.trident.riptide_1", 0.35D, 1.6D);
            k.sound("minecraft:entity.player.attack.sweep", 0.4D, 1.3D);
        }
    }

    private static void hoofImpact(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.at(0.0D, -0.7D, 0.0D), heading.add(0.0D, 0.6D, 0.0D), 40.0D, 12, 0.15D, 0.3D);
            k.sound("minecraft:entity.horse.step", 0.8D, 0.7D);
            k.sound("minecraft:entity.player.attack.knockback", 0.6D, 0.8D);
        }
    }

    private static void deadZone(CueKit k) {
        Vec3 shove = k.vector("direction", k.heading());
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.anchor(), shove, 25.0D, 16, 0.25D, 0.5D);
            k.sound("minecraft:entity.player.attack.knockback", 0.8D, 0.7D);
        }
    }

    /** The tail splits on contact. Keep it beside the falling player, clear of the target's armor. */
    static void comet(CueKit k) {
        boolean titan = k.integer("form", 0) == 1;
        double reach = Math.clamp(k.number("radius", 3) * .21, .6, titan ? 1.85 : 1.24);
        if (k.at(0)) {
            k.sound("minecraft:block.basalt.break", .52, titan ? .52 : .74);
            k.sound("minecraft:block.anvil.land", .22, .53);
        }
        for (int i = 0; i < 2; i++) {
            double t = (k.age() + 1 - i) / 10.0;
            if (t <= 0 || t >= 1) continue;
            double side = i == 0 ? -1 : 1;
            double kick = Shells.ease(t * 1.68) * reach;
            double fall = (1 - t) * (1 - t);
            double lift = (i == 0 ? .32 : .52) * Math.sin(t * Math.PI);
            MeshArt.taper(k, i, i == 0 ? 0xE9B279 : 0xEDDCC4, .095, 1 - t * t,
                    new Vec3(.18 * side, .14 + 1.34 * fall, -.06),
                    new Vec3(.32 * side, .06 + .51 * fall, .04),
                    new Vec3(side * (.35 + .16 * kick), .04, .14),
                    new Vec3(side * (.36 + .53 * kick), .07 + .23 * lift, .24),
                    new Vec3(side * (.35 + .81 * kick), .04 + lift, .09),
                    new Vec3(side * (.32 + kick), .03 + .74 * lift, -.14));
        }
    }

    private static void momentumBank(CueKit k) {
        double bank = k.number("bank", 1.0D);
        MotionArt.gust(k, 0, k.anchor(), 0.2D, 1.0D, 0, 9, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("adapt:kinetics.anvil_thud", 0.5D, 1.2D + Math.min(0.6D, bank * 0.1D));
        }
    }

    private static void impact(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.anchor(), heading, 50.0D, 10, 0.12D, 0.3D);
            k.sound("minecraft:entity.player.attack.strong", 0.8D, 0.8D);
        }
    }

    /**
     * Dead Zone's riposte landing: a crescent cut across the target square to the thrust, drawn from one side to the
     * other, and sparks driven on through it.
     */
    private static void glint(CueKit k) {
        Vec3 thrust = k.heading();
        Vec3 face = k.anchor().subtract(thrust.multiply(0.35D));
        MotionArt.sweep(k, 0, face, thrust, Vec3.UP, 0.6D, 170.0D, 0.14D, 0, 6, PALE.packed());
        if (k.at(0)) {
            k.cone(k.brush("steel_spark"), k.anchor(), thrust.add(0.0D, 0.2D, 0.0D), 22.0D, 10, 0.25D, 0.5D);
            k.sound("minecraft:entity.player.attack.crit", 0.4D, 1.6D);
            k.sound("minecraft:item.trident.hit", 0.4D, 1.3D);
        }
    }

    /** A point {@code t} of the way, -1 to 1, along a rising crescent across {@code face} that bows back from the thrust. */
    /**
     * Dead Zone's riposte window: a crescent held ahead of the spear hand that draws in over a few ticks and closes as
     * the window runs out, until the server ends it on the riposte or at the end of the window.
     */
    private static void riposte(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", 30));
        double left = 1.0D - (double) k.age() / ticks;
        if (left <= 0.0D) {
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:item.trident.return", 0.3D, 1.7D);
        }
        MotionArt.sweep(k, 0, k.at(0.0D, 1.0D, 0.0D), Vec3.UP, CueKit.flat(k.look()), 1.9D, 16.0D + 84.0D * left, 0.25D, 0,
                ticks, MotionArt.WHITE);
    }
}
