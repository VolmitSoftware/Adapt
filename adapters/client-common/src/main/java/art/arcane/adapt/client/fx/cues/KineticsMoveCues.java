package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics' kernel and adaptation cues: hops, bounces, dives, braces, lunges and shocks. */
final class KineticsMoveCues {
    private static final Rgb HEAT = new Rgb(255, 140, 50);

    private KineticsMoveCues() {
    }

    static void register(CueSet cues) {
        cues.cue("moon_hop", 1, KineticsMoveCues::moonHop);
        cues.cue("bounce", 1, KineticsMoveCues::bounce);
        cues.cue("cushion", 1, KineticsMoveCues::cushion);
        cues.cue("skate", 1, KineticsMoveCues::skate);
        cues.cue("skate_brake", 1, KineticsMoveCues::skateBrake);
        cues.cue("dive", 1, KineticsMoveCues::dive);
        cues.cue("hang", 1, KineticsMoveCues::hang);
        cues.cue("mass_shift", 5, KineticsMoveCues::massShift);
        cues.cue("planted", 1, KineticsMoveCues::planted);
        cues.cue("meteor", 60, KineticsMoveCues::meteor);
        cues.cue("windburst", 8, KineticsMoveCues::windburst);
        cues.cue("brace", 1, KineticsMoveCues::brace);
        cues.cue("spring", 1, KineticsMoveCues::spring);
        cues.cue("reach_arc", 1, KineticsMoveCues::reachArc);
        cues.cue("charge", 1, KineticsMoveCues::charge);
        cues.cue("lunge", 1, KineticsMoveCues::lunge);
        cues.cue("conductor_surge", 1, KineticsMoveCues::conductorSurge);
        cues.cue("hoof_impact", 1, KineticsMoveCues::hoofImpact);
        cues.cue("dead_zone", 1, KineticsMoveCues::deadZone);
        cues.cue("comet", 44, KineticsMoveCues::comet);
        cues.cue("momentum_bank", 1, KineticsMoveCues::momentumBank);
        cues.cue("impact", 1, KineticsMoveCues::impact);
        cues.cue("glint", 1, KineticsMoveCues::glint);
    }

    private static void moonHop(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("mass_mote"), k.anchor(), 0.3D, 10, 0.06D);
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
        if (k.at(0)) {
            k.ring(k.brush("spring"), k.at(0.0D, 0.05D, 0.0D), 0.3D, 14, 0.18D, 0.06D);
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

    private static void dive(CueKit k) {
        double fall = Math.max(0.0D, -k.motion().y());
        if (k.every(20)) {
            k.sound("adapt:kinetics.wind_loop", (float) Math.min(0.6D, 0.15D + fall * 0.2D), 0.8D + Math.min(0.8D, fall * 0.3D));
        }
    }

    private static void hang(CueKit k) {
        if (k.every(30)) {
            k.sound("adapt:kinetics.wind_loop", 0.2D, 0.6D);
        }
    }

    private static void massShift(CueKit k) {
        int form = k.integer("form", 0);
        boolean pocket = form == 2;
        boolean titan = form == 1;
        Vec3 body = k.at(0.0D, 0.9D, 0.0D);
        if (k.at(0)) {
            k.sphere(k.brush("mass_mote"), body, pocket ? 0.9D : 0.3D, titan ? 28 : 18, pocket ? -0.1D : titan ? 0.2D : 0.08D, false);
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
        if (k.during(1, 8) && k.every(2)) {
            double reach = radius * CueMotifs.easeOut(k.age() / 8.0D);
            k.ring(k.brush("dustwave"), k.at(0.0D, 0.15D, 0.0D), reach, (int) Math.min(40, 10 + radius * 4), 0.05D, 0.08D);
        }
    }

    private static void brace(CueKit k) {
        if (k.at(0)) {
            CueMotifs.star(k, k.brush("rock_chip"), k.at(0.0D, 0.03D, 0.0D), Vec3.UP, 4, 0.5D, 2);
            k.sound("minecraft:item.shield.block", 0.7D, 0.8D);
        }
    }

    private static void spring(CueKit k) {
        if (k.at(0)) {
            CueMotifs.groundRing(k, k.brush("spring"), k.anchor(), 0.3D, 12, 0.15D);
            k.sound("adapt:kinetics.rubber_thud", 0.6D, 1.4D);
        }
    }

    private static void reachArc(CueKit k) {
    }

    private static void charge(CueKit k) {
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

    private static void comet(CueKit k) {
        double radius = k.number("radius", 3.0D);
        int form = k.integer("form", 0);
        double scale = form == 2 ? 1.4D : form == 1 ? 0.7D : 1.0D;
        if (k.at(0)) {
            CueMotifs.star(k, k.dust(new Rgb(50, 40, 34), 1.6F), k.at(0.0D, 0.03D, 0.0D), Vec3.UP, 10, radius * 0.8D * scale, 5);
            k.sound("minecraft:entity.generic.explode", 0.5D, 0.8D);
            k.sound("adapt:kinetics.anvil_thud", 0.8D, 0.7D);
        }
        if (k.during(2, 44) && k.every(6)) {
            double fade = k.envelope(1, 20);
            k.ring(k.dust(new Rgb(50, 40, 34), 1.4F), k.at(0.0D, 0.03D, 0.0D), radius * 0.6D * scale, (int) Math.round(14 * fade), 0.0D,
                    0.0D);
        }
    }

    private static void momentumBank(CueKit k) {
        double bank = k.number("bank", 1.0D);
        if (k.at(0)) {
            k.ring(k.brush("impact_ring"), k.at(0.0D, 0.03D, 0.0D), 0.6D, 10, 0.0D, 0.0D);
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

    private static void glint(CueKit k) {
        if (k.at(0)) {
            k.line(k.brush("minecraft:end_rod"), k.at(-0.3D, 0.3D, 0.0D), k.at(0.3D, -0.3D, 0.0D), 6, Vec3.ZERO);
            k.line(k.brush("minecraft:end_rod"), k.at(0.0D, 0.3D, -0.3D), k.at(0.0D, -0.3D, 0.3D), 6, Vec3.ZERO);
            k.sound("minecraft:entity.player.attack.crit", 0.4D, 1.6D);
        }
    }
}
