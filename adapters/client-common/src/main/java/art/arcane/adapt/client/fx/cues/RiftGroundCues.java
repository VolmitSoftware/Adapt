package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Rift cues for gates, pockets, landings and the pair abilities that move you or your pack over ground. */
final class RiftGroundCues {
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);
    static final int EARTH_CHIPS = 6;
    static final int STRIKE_CHIPS = 5;

    private RiftGroundCues() {
    }

    static void register(CueSet cues) {
        cues.cue("deep_blink", 1, RiftGroundCues::deepBlink);
        cues.cue("descent", 1, RiftGroundCues::descent);
        cues.cue("descent_wake", 1, RiftGroundCues::descentWake);
        cues.cue("earthbound_pearl", 12, RiftGroundCues::earthboundPearl);
        cues.cue("gate", 20, RiftGroundCues::gate);
        cues.cue("gate_channel", 4, RiftGroundCues::gateChannel);
        cues.cue("glass_shatter", 1, RiftGroundCues::glassShatter);
        cues.cue("lapis_rift", 1, RiftGroundCues::lapisRift);
        cues.cue("magnet", 1, RiftGroundCues::magnet);
        cues.cue("molten_rebound", 1, RiftGroundCues::moltenRebound);
        cues.cue("orb_rift", 1, RiftGroundCues::orbRift);
        cues.cue("ore_taglock", 1, RiftGroundCues::oreTaglock);
        cues.cue("ore_taglock_strike", 8, RiftGroundCues::oreTaglockStrike);
        cues.cue("pack_step", 1, RiftGroundCues::packStep);
        cues.cue("parting_cut", 3, RiftGroundCues::partingCut);
        cues.cue("pearl_bank", 1, RiftGroundCues::pearlBank);
        cues.cue("pet_anchor", 1, RiftGroundCues::petAnchor);
        cues.cue("petrified_escape", 30, RiftGroundCues::petrifiedEscape);
        cues.cue("phase_dodge", 3, RiftGroundCues::phaseDodge);
        cues.cue("pocket", 1, RiftGroundCues::pocket);
        cues.cue("predator_blink", 1, RiftGroundCues::predatorBlink);
    }

    /** An underwater blink lands: a burst of bubbles. */
    private static void deepBlink(CueKit k) {
        k.cone(k.brush("adapt:bubble_stream"), k.anchor(), Vec3.UP, 60.0D, 8, 0.03D, 0.09D);
        k.sound("minecraft:block.bubble_column.upwards_inside", 0.6D, 1.0D);
    }

    private static void descent(CueKit k) {
        RiftFolds.DESCENT.play(k, k.at(0.0D, 0.1D, 0.0D), 0.6D);
        k.sound("minecraft:block.amethyst_block.break", 0.5D, 1.7D);
    }

    /** The fall protection runs out: its sound only. */
    private static void descentWake(CueKit k) {
        k.sound("minecraft:block.beacon.deactivate", 0.4D, 1.2D);
    }

    /**
     * A pearl lands soft: chips of the ground block hop from the feet and settle, a ring of its crumbs breaks, and the
     * pearl's fold pinches shut into the soil; the block's own fall sound ({@code fall}) plays.
     */
    static void earthboundPearl(CueKit k) {
        Vec3 ground = k.at(0.0D, 0.02D, 0.0D);
        Id block = k.id("block", Id.minecraft("dirt"));
        TradeArt.chipsOut(k, 0, ground, null, block, TradeArt.Chips.settle(EARTH_CHIPS, 0.07D, 0.1D, ground.y()), k.age(), 12);
        if (k.age() <= 5) {
            RiftArt.floorTear(k, ground, k.heading(), 0.7D, 0.3D, Shells.ease((5.0D - k.age()) / 5.0D));
        }
        if (k.at(0)) {
            k.ring(k.block(block), ground, 0.4D, 6, 0.02D, 0.03D);
            Id fall = k.id("fall", null);
            if (fall != null) {
                k.sound(fall, ground, 0.7D, 0.9D);
            }
        }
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
        double width = 0.92D * (0.25D + 0.75D * grown);
        Rgb rim = k.color("rim", null);
        RiftArt.tear(k, center.add(facing.multiply(-0.02D)).add(0.0D, 0.1D, 0.0D), facing, 2.4D * rise,
                1.12D * (0.4D + 0.6D * grown), rise, rim == null ? 0x9A55E0 : rim.packed());
        RiftArt.tear(k, center, facing, 2.2D * rise, width, rise);
    }

    /** A gate channel starts or ends: a short tear pinches shut at the spot. */
    private static void gateChannel(CueKit k) {
        Vec3 at = k.at(0.0D, 1.0D, 0.0D);
        RiftArt.tear(k, at, k.look(), 1.6D, 0.6D, 1.0D - k.age() / 4.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.respawn_anchor.charge", 0.5D, 1.2D);
        }
    }

    /** A void glass tile breaks: its glass cracks. */
    private static void glassShatter(CueKit k) {
        k.scatter(k.block(Id.minecraft("tinted_glass")), k.anchor(), 6, 0.3D, 0.05D);
        k.sound("minecraft:block.glass.break", 0.5D, 1.3D);
    }

    /** Lapis is drawn for the table: its sound; the flying lapis is the read. */
    private static void lapisRift(CueKit k) {
        k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.4D);
    }

    /**
     * The void magnet: on engage (with {@code radius}) a loose end snaps inward; on each pull
     * only a quiet pickup, since the flying items are the read.
     */
    private static void magnet(CueKit k) {
        double radius = k.number("radius", -1.0D);
        if (radius <= 0.0D) {
            k.sound("minecraft:entity.item.pickup", 0.25D, 1.4D);
            return;
        }
        RiftFolds.MAGNET.play(k, k.at(0.0D, 0.1D, 0.0D), radius);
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

    /** Ores taken without the break wave: the fold of the pull; the strike cue carries the sound. */
    static void oreTaglock(CueKit k) {
        RiftFolds.ORE_TAGLOCK.play(k, k.anchor(), 0.62D);
    }

    /**
     * The off-hand pearl strikes an ore: a small slit opens lying in the struck face ({@code normal}) and pinches shut,
     * chips of the ore ({@code block}) spit out of it, and the ore's own hit sound ({@code hit}) plays.
     */
    static void oreTaglockStrike(CueKit k) {
        Vec3 normal = RiftArt.unit(k.vector("normal", null), Vec3.UP);
        Vec3 at = k.anchor().add(normal.multiply(0.02D));
        int age = k.age();
        double open = age < 2 ? Shells.ease((age + 1.0D) / 2.0D) : age <= 3 ? 1.0D : Shells.ease((7.0D - age) / 4.0D);
        if (Math.abs(normal.y()) > 0.5D) {
            RiftArt.floorTear(k, at, k.heading(), 0.4D, 0.2D, open);
        } else {
            RiftArt.tear(k, at, normal, 0.4D, 0.2D, open);
        }
        Id block = k.id("block", Id.minecraft("stone"));
        Vec3 floor = k.groundAt(k.anchor().add(normal.multiply(0.3D)));
        TradeArt.Chips chips = floor == null ? TradeArt.Chips.thrown(STRIKE_CHIPS, 0.12D)
                : TradeArt.Chips.settle(STRIKE_CHIPS, 0.12D, 0.0D, floor.y());
        TradeArt.chipsOut(k, 0, at, normal, block, chips, age, 8);
        if (k.at(0)) {
            Id hit = k.id("hit", null);
            if (hit != null) {
                k.sound(hit, k.anchor(), 0.6D, 0.9D);
            }
            k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.5D);
        }
    }

    private static void packStep(CueKit k) {
        RiftFolds.PACK_STEP.play(k, k.at(0.0D, 0.05D, 0.0D), 0.7D);
        k.sound("minecraft:entity.enderman.teleport", 0.35D, 1.6D);
    }

    /** Where you vanished, a sweep arc cuts toward the attacker and shards fling after it. */
    private static void partingCut(CueKit k) {
        Vec3 feet = k.anchor();
        Vec3 path = RiftArt.path(k);
        Vec3 facing = path == null ? k.look() : path;
        if (k.at(0)) {
            RiftArt.slash(k, feet.add(0.0D, 1.15D, 0.0D), facing, 0.9D, 110.0D, 0xFFFFFF);
            k.sound("minecraft:entity.player.attack.sweep", 0.7D, 0.6D);
        }
        if (k.at(2)) {
            RiftArt.fling(k, feet.add(0.0D, 1.0D, 0.0D), facing, 45.0D, 10, 0.08D, 0.2D);
        }
    }

    private static void pearlBank(CueKit k) {
        RiftFolds.PEARL_BANK.play(k, k.anchor(), .46);
        RiftArt.fling(k, k.anchor(), Vec3.UP, 70.0D, 3, 0.05D, 0.1D);
        k.sound("minecraft:block.slime_block.hit", 0.5D, 1.4D);
    }

    /** A save lands at your pet: a dart of void runs up from its feet. */
    private static void petAnchor(CueKit k) {
        Vec3 feet = k.anchor();
        RiftArt.streak(k, feet, feet.add(0.0D, 1.6D, 0.0D));
        k.sound("minecraft:block.respawn_anchor.set_spawn", 0.4D, 1.4D);
    }

    /** Stone closes over the escaped player: three stone bands draw in round the body from the feet up, below the eye. */
    static void petrifiedEscape(CueKit k) {
        for (int plate = 0; plate < 3; plate++) {
            double close = Shells.ease(Math.max(0.0D, Math.min(1.0D, (k.age() + 1.0D - plate * 3) / 6.0D)));
            if (close <= 0.0D) {
                continue;
            }
            double low = 0.3D + 0.45D * plate;
            k.mesh(plate, WorldMeshes.band(TradeArt.blockTexture(Id.minecraft("stone")), k.anchor(), 1.2D - 0.65D * close, low, low + 0.36D)
                    .segments(20).alpha(0.95D * k.envelope(2, 8)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.6D, 0.7D);
        }
    }

    /** A melee hit is dodged: a tear at the old spot pinches shut. */
    private static void phaseDodge(CueKit k) {
        RiftArt.tear(k, k.anchor(), k.look(), 1.7D, 0.5D, 1.0D - k.age() / 3.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.9D);
        }
    }

    /** A pocket opens or shuts: its sound; the chest screen or flying item is the read. */
    private static void pocket(CueKit k) {
        k.sound("minecraft:block.ender_chest.open", 0.25D, 1.7D);
    }

    private static void predatorBlink(CueKit k) {
        Vec3 at = k.anchor();
        RiftFolds.PREDATOR_BLINK.play(k, at, .74, RiftArt.AMBER.packed());
        RiftArt.slash(k, at.add(0.0D, 0.2D, 0.0D), k.look(), 0.7D, 120.0D, RiftArt.AMBER.packed());
        k.sound("minecraft:entity.player.attack.crit", 0.6D, 1.2D);
    }

    /**
     * A gate channel's floor: a flat tear at the caster's start feet ({@code start}) along their start look
     * ({@code yaw}) that widens over the channel ({@code ticks}) as they rise out of it.
     */
    static void gateFloor(CueKit k) {
        Vec3 start = k.vector("start", k.anchor()).add(0.0D, 0.03D, 0.0D);
        double yaw = Math.toRadians(k.number("yaw", 0.0D));
        Vec3 along = new Vec3(-Math.sin(yaw), 0.0D, Math.cos(yaw));
        int ticks = Math.max(1, k.lifetime());
        double grown = Shells.ease((k.age() + 1.0D) / ticks);
        double open = Math.min(Shells.ease((k.age() + 1.0D) / RiftChargeCues.IN), Shells.ease((double) (ticks - k.age()) / RiftChargeCues.OUT));
        RiftArt.floorTear(k, start, along, 1.2D + 0.6D * grown, 0.25D + 0.65D * grown, open);
    }

    private static double clamp(double value) {
        return Math.max(0.0D, Math.min(1.0D, value));
    }
}
