package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Rift cues for gates, pockets, landings and the pair abilities that move you or your pack over ground. */
final class RiftGroundCues {
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final Rgb SPLASH_LIGHT = Rgb.of(0xB48CFF);

    private RiftGroundCues() {
    }

    static void register(CueSet cues) {
        cues.cue("deep_blink", 1, RiftGroundCues::deepBlink);
        cues.cue("descent", 1, RiftGroundCues::descent);
        cues.cue("descent_wake", 1, RiftGroundCues::descentWake);
        cues.cue("earthbound_pearl", 1, RiftGroundCues::earthboundPearl);
        cues.cue("frozen_arrival", 1, RiftGroundCues::frozenArrival);
        cues.cue("gate", 20, RiftGroundCues::gate);
        cues.cue("gate_channel", 4, RiftGroundCues::gateChannel);
        cues.cue("gate_sprint", 1, RiftGroundCues::gateSprint);
        cues.cue("glass_shatter", 1, RiftGroundCues::glassShatter);
        cues.cue("landing_pad", 1, RiftGroundCues::landingPad);
        cues.cue("lapis_rift", 1, RiftGroundCues::lapisRift);
        cues.cue("magnet", 1, RiftGroundCues::magnet);
        cues.cue("molten_rebound", 1, RiftGroundCues::moltenRebound);
        cues.cue("orb_rift", 1, RiftGroundCues::orbRift);
        cues.cue("ore_taglock", 1, RiftGroundCues::oreTaglock);
        cues.cue("pack_step", 1, RiftGroundCues::packStep);
        cues.cue("panic_room", 1, RiftGroundCues::panicRoom);
        cues.cue("parting_cut", 3, RiftGroundCues::partingCut);
        cues.cue("pearl_bank", 1, RiftGroundCues::pearlBank);
        cues.cue("pet_anchor", 1, RiftGroundCues::petAnchor);
        cues.cue("petrified_escape", 1, RiftGroundCues::petrifiedEscape);
        cues.cue("phase_dodge", 3, RiftGroundCues::phaseDodge);
        cues.cue("pocket", 1, RiftGroundCues::pocket);
        cues.cue("predator_blink", 1, RiftGroundCues::predatorBlink);
        cues.cue("quick_gate", 1, RiftGroundCues::quickGate);
        cues.cue("rebound_splash", 1, RiftGroundCues::reboundSplash);
    }

    /** An underwater blink lands: a burst of bubbles. */
    private static void deepBlink(CueKit k) {
        k.cone(k.brush("adapt:bubble_stream"), k.anchor(), Vec3.UP, 60.0D, 8, 0.03D, 0.09D);
        k.sound("minecraft:block.bubble_column.upwards_inside", 0.6D, 1.0D);
    }

    /** Levitation lets go: one ribbon ring cinches round the feet. */
    private static void descent(CueKit k) {
        k.ring(k.brush(RiftArt.RIBBON), k.at(0.0D, 0.1D, 0.0D), 0.6D, 10, -0.05D, 0.0D);
        k.sound("minecraft:block.amethyst_block.break", 0.5D, 1.7D);
    }

    /** The fall protection runs out: its sound only. */
    private static void descentWake(CueKit k) {
        k.sound("minecraft:block.beacon.deactivate", 0.4D, 1.2D);
    }

    /** A pearl lands soft: its sound only. */
    private static void earthboundPearl(CueKit k) {
        k.sound("minecraft:block.wool.fall", 0.6D, 0.9D);
    }

    /** A taglocked mob arrives and stops: one chrono ring at its chest. */
    private static void frozenArrival(CueKit k) {
        k.ring(k.brush("adapt:chrono_ring"), k.at(0.0D, 1.0D, 0.0D), 0.85D, 12, 0.0D, 0.0D);
        k.sound("minecraft:block.bell.resonate", 0.5D, 1.6D);
    }

    /**
     * A standing Rift Gate doorway: a tall tear that widens over the channel and holds once open, with an outer rim in
     * the doorway's colour. Faces the other end ({@code to}); reads {@code ticks}, {@code channel}, {@code open} and
     * {@code rim}.
     */
    private static void gate(CueKit k) {
        Vec3 base = k.anchor();
        Vec3 center = base.add(0.0D, 1.1D, 0.0D);
        Vec3 to = k.vector("to", null);
        Vec3 facing = RiftArt.unit(to == null ? null : CueKit.flat(to.subtract(base)), SOUTH);
        int channel = Math.max(1, k.integer("channel", 100));
        int remaining = k.integer("ticks", channel);
        double grown = k.flag("open") ? 1.0D : clamp((channel - remaining + k.age()) / (double) channel);
        double rise = k.envelope(6, 0);
        int age = k.age();
        if (age == 0) {
            k.sound("minecraft:block.portal.trigger", 0.25D, 1.6D);
        }
        if (age % 3 == 0) {
            double width = 0.92D * (0.25D + 0.75D * grown);
            int points = Math.max(4, (int) Math.round(12.0D * rise));
            RiftArt.tear(k, center, facing, 2.2D, width, 1.0D, points, 0.003D);
        }
        if (age % 6 == 1 && age >= 3) {
            Rgb rim = k.color("rim", null);
            CueKit.Brush edge = rim == null ? k.brush(RiftArt.TEAR) : k.brush(RiftArt.TEAR).tint(rim);
            lens(k, edge, center.add(0.0D, 0.1D, 0.0D), facing, 2.4D, 1.12D * (0.4D + 0.6D * grown), 8);
        }
    }

    /** A gate channel starts or ends: a short tear pinches shut at the spot. */
    private static void gateChannel(CueKit k) {
        Vec3 at = k.at(0.0D, 1.0D, 0.0D);
        RiftArt.tear(k, at, k.look(), 1.6D, 0.6D, 1.0D - k.age() / 4.0D, 10, -0.02D);
        if (k.at(0)) {
            k.sound("minecraft:block.respawn_anchor.charge", 0.5D, 1.2D);
        }
    }

    /** A sprint winds the gate up: one speedline ring across the ground. */
    private static void gateSprint(CueKit k) {
        k.ring(k.brush(RiftArt.STREAK), k.at(0.0D, 0.1D, 0.0D), 0.8D, 12, 0.12D, 0.0D);
        k.sound("minecraft:item.trident.riptide_1", 0.3D, 1.6D);
    }

    /** A void glass tile breaks: its glass cracks. */
    private static void glassShatter(CueKit k) {
        k.scatter(k.block(Id.minecraft("tinted_glass")), k.anchor(), 6, 0.3D, 0.05D);
        k.sound("minecraft:block.glass.break", 0.5D, 1.3D);
    }

    /** The landing pad spreads: a ring of tear edges at the pad's {@code radius}. */
    private static void landingPad(CueKit k) {
        k.ring(k.brush(RiftArt.TEAR), k.at(0.0D, -0.05D, 0.0D), k.number("radius", 1.3D), 14, 0.03D, 0.0D);
        k.sound("minecraft:block.glass.place", 0.6D, 1.2D);
    }

    /** Lapis is drawn for the table: its sound; the flying lapis is the read. */
    private static void lapisRift(CueKit k) {
        k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.4D);
    }

    /**
     * The void magnet: on engage (with {@code radius}) one ring of motes at the pull radius drawing in; on each pull
     * only a quiet pickup, since the flying items are the read.
     */
    private static void magnet(CueKit k) {
        double radius = k.number("radius", -1.0D);
        if (radius <= 0.0D) {
            k.sound("minecraft:entity.item.pickup", 0.25D, 1.4D);
            return;
        }
        k.ring(k.brush(RiftArt.MOTE), k.at(0.0D, 0.1D, 0.0D), radius, 20, -radius * 0.12D, 0.03D);
        k.sound("minecraft:block.beacon.power_select", 0.4D, 1.5D);
    }

    /** A pearl skips off lava: embers spray up. */
    private static void moltenRebound(CueKit k) {
        k.cone(k.brush("adapt:ember"), k.at(0.0D, 0.1D, 0.0D), Vec3.UP, 40.0D, 6, 0.06D, 0.14D);
        k.sound("minecraft:block.lava.pop", 0.5D, 1.0D);
    }

    /** Experience is called back: its sound; the tears at both ends show it. */
    private static void orbRift(CueKit k) {
        k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 0.8D);
    }

    /** An ore is taglocked: a thread loop wraps it. */
    private static void oreTaglock(CueKit k) {
        k.ring(k.brush(RiftArt.THREAD), k.anchor(), 0.62D, 12, -0.01D, 0.0D);
        k.sound("minecraft:block.respawn_anchor.charge", 0.4D, 1.5D);
    }

    /** A pet steps through after you: a ground tear ring cinches at its feet. */
    private static void packStep(CueKit k) {
        k.ring(k.brush(RiftArt.TEAR), k.at(0.0D, 0.05D, 0.0D), 0.7D, 10, -0.03D, 0.0D);
        k.sound("minecraft:entity.enderman.teleport", 0.35D, 1.6D);
    }

    /** A panic room grows: its sounds; the glass shell is the read. */
    private static void panicRoom(CueKit k) {
        k.sound("minecraft:block.deepslate.place", 0.6D, 0.8D);
        k.sound("minecraft:block.glass.place", 0.5D, 0.7D);
    }

    /** Where you vanished, a sweep arc cuts toward the attacker and shards fling after it. */
    private static void partingCut(CueKit k) {
        Vec3 feet = k.anchor();
        Vec3 path = RiftArt.path(k);
        Vec3 facing = path == null ? k.look() : path;
        if (k.at(0)) {
            k.arc(k.brush(RiftArt.STREAK), feet.add(0.0D, 1.15D, 0.0D), facing, 0.8D, 90.0D, 12, 0.08D, -0.03D);
            k.sound("minecraft:entity.player.attack.sweep", 0.7D, 0.6D);
        }
        if (k.at(2)) {
            RiftArt.fling(k, feet.add(0.0D, 1.0D, 0.0D), facing, 45.0D, 10, 0.08D, 0.2D);
        }
    }

    /** A pearl banks off a block: one ring of shards splashes out. */
    private static void pearlBank(CueKit k) {
        k.ring(k.brush(RiftArt.SHARD), k.anchor(), 0.3D, 10, 0.05D, 0.02D);
        k.sound("minecraft:block.slime_block.hit", 0.5D, 1.4D);
    }

    /** A save lands at your pet: a thread rises at its feet. */
    private static void petAnchor(CueKit k) {
        Vec3 feet = k.anchor();
        k.line(k.brush(RiftArt.THREAD), feet, feet.add(0.0D, 1.6D, 0.0D), 8, new Vec3(0.0D, 0.02D, 0.0D));
        k.sound("minecraft:block.respawn_anchor.set_spawn", 0.4D, 1.4D);
    }

    /** Stone closes over the escaped player: its sounds; the stone layer is the read. */
    private static void petrifiedEscape(CueKit k) {
        k.sound("minecraft:block.stone.place", 0.6D, 0.7D);
    }

    /** A melee hit is dodged: a tear at the old spot pinches shut. */
    private static void phaseDodge(CueKit k) {
        RiftArt.tear(k, k.anchor(), k.look(), 1.7D, 0.5D, 1.0D - k.age() / 3.0D, 10, -0.02D);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.9D);
        }
    }

    /** A pocket opens or shuts: its sound; the chest screen or flying item is the read. */
    private static void pocket(CueKit k) {
        k.sound("minecraft:block.ender_chest.open", 0.25D, 1.7D);
    }

    /** A blink hits as a predator: an amber ring and a slash across the target. */
    private static void predatorBlink(CueKit k) {
        Vec3 at = k.anchor();
        k.ring(k.dust(RiftArt.AMBER, 1.0F), at, 0.5D, 10, 0.08D, 0.0D);
        k.arc(k.brush(RiftArt.STREAK), at.add(0.0D, 0.2D, 0.0D), k.look(), 0.6D, 100.0D, 10, 0.05D, -0.02D);
        k.sound("minecraft:entity.player.attack.crit", 0.6D, 1.2D);
    }

    /** A gate forms on a short clock: one streak up the body. */
    private static void quickGate(CueKit k) {
        Vec3 feet = k.anchor();
        RiftArt.streak(k, RiftArt.STREAK, feet, feet.add(0.0D, 2.1D, 0.0D), 8, 0.2D);
        k.sound("minecraft:block.respawn_anchor.charge", 0.4D, 1.8D);
    }

    /** A potion rebounds off a wall: violet droplets splash out. */
    private static void reboundSplash(CueKit k) {
        k.sphere(k.dust(SPLASH_LIGHT, 0.9F), k.anchor(), 0.12D, 10, 0.12D, false);
        k.sound("minecraft:entity.player.splash", 0.4D, 1.6D);
    }

    /** An upright lens of {@code brush} like {@link RiftArt#tear}, for a rim drawn in its own colour. */
    private static void lens(CueKit k, CueKit.Brush brush, Vec3 center, Vec3 facing, double height, double width,
                             int points) {
        Vec3 across = CueKit.side(RiftArt.unit(CueKit.flat(facing), SOUTH));
        int perSide = Math.max(2, k.count(points) / 2);
        for (int index = 0; index < perSide; index++) {
            double t = (double) index / (perSide - 1);
            double bow = Math.sin(Math.PI * t) * width * 0.5D;
            Vec3 spine = center.add(0.0D, (t - 0.5D) * height, 0.0D);
            for (int sign = -1; sign <= 1; sign += 2) {
                k.point(brush, spine.add(across.multiply(sign * bow)), Vec3.ZERO);
            }
        }
    }

    private static double clamp(double value) {
        return Math.max(0.0D, Math.min(1.0D, value));
    }
}
