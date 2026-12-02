package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Rift's coded cues for taglocks, tethers, links to golems and pets, and the void saves. */
final class RiftLinkCues {
    private static final double[] SPLIT_ANGLES = {15.0D, 75.0D, 135.0D, 195.0D, 255.0D, 315.0D};
    private static final int BRIMSTONE = 0xF07A2A;
    private static final int SEA = 0x7FD8F0;
    private static final Id WAYSTONE_RING = Shells.texture("gate_ring");

    private RiftLinkCues() {
    }

    static void register(CueSet cues) {
        cues.cue("remote_cargo", 1, RiftLinkCues::remoteCargo);
        cues.cue("retinue_rift", 6, RiftLinkCues::retinueRift);
        cues.cue("salvage_portkey", 1, RiftLinkCues::salvagePortkey);
        cues.cue("servant_gate", 6, RiftLinkCues::servantGate);
        cues.cue("shortcut_through_hell", 1, RiftLinkCues::shortcutThroughHell);
        cues.cue("slingshot_blink", 1, RiftLinkCues::slingshotBlink);
        cues.cue("splitting_arrival", 1, RiftLinkCues::splittingArrival);
        cues.cue("surface_shift", 1, RiftLinkCues::surfaceShift);
        cues.cue("surface_shift_breach", 1, RiftLinkCues::surfaceShiftBreach);
        cues.cue("taglock_bind", 3, RiftLinkCues::taglockBind);
        cues.cue("taglock_mark", 1, RiftLinkCues::taglockMark);
        cues.cue("taglock_shock", 3, RiftLinkCues::taglockShock);
        cues.cue("taglock_swap", 1, RiftLinkCues::taglockSwap);
        cues.cue("tear", 5, RiftLinkCues::tear);
        cues.cue("tether", 3, RiftLinkCues::tether);
        cues.cue("through_cut", 2, RiftLinkCues::throughCut);
        cues.cue("trail_pearl", 1, RiftLinkCues::trailPearl);
        cues.cue("tree_taglock", 1, RiftLinkCues::treeTaglock);
        cues.cue("void_escape", 2, RiftLinkCues::voidEscape);
        cues.cue("void_fade", 1, RiftLinkCues::voidFade);
        cues.cue("void_kip", 1, RiftLinkCues::voidKip);
        cues.cue("void_rations", 1, RiftLinkCues::voidRations);
        cues.cue("void_shell", 1, RiftLinkCues::voidShell);
        cues.cue("waystone", 40, RiftLinkCues::waystone);
    }

    /** The golem's chest hatch opens: its sound; the flying cargo is the read. */
    private static void remoteCargo(CueKit k) {
        k.sound("minecraft:block.ender_chest.open", 0.35D, 1.3D);
    }

    /** The golem steps through: an upright tear its height opens and pinches shut. */
    private static void retinueRift(CueKit k) {
        double open = k.age() <= 2 ? (k.age() + 1) / 3.0D : (6 - k.age()) / 3.0D;
        RiftArt.tear(k, k.at(0.0D, 1.35D, 0.0D), k.look(), 2.7D, 1.3D, open);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.5D, 0.7D);
        }
    }

    /** The compass locks on the sunken container: one ring of edges on it. */
    private static void salvagePortkey(CueKit k) {
        RiftArt.ring(k, k.anchor(), 0.4D, -0.05D);
        k.sound("minecraft:item.lodestone_compass.lock", 0.6D, 1.2D);
    }

    /** The servant rises: a grave tear opens at its feet and closes. */
    private static void servantGate(CueKit k) {
        double open = k.age() <= 2 ? (k.age() + 1) / 3.0D : (6 - k.age()) / 3.0D;
        RiftArt.floorTear(k, k.at(0.0D, 0.05D, 0.0D), k.look(), 1.4D, 0.8D, open);
        if (k.at(0)) {
            k.sound("minecraft:particle.soul_escape", 0.7D, 1.0D);
        }
    }

    /** The gate's doorway opens burning: a brimstone ring spreads at the feet and a few embers lift off it. */
    private static void shortcutThroughHell(CueKit k) {
        Vec3 feet = k.at(0.0D, 0.05D, 0.0D);
        MeshArt.ring(k, MeshArt.BAND, feet, 0.5D, 0.06D, 0.22D, 10, BRIMSTONE);
        k.scatter(k.brush("adapt:brimstone"), feet, 2, 0.4D, 0.03D);
        k.sound("minecraft:item.firecharge.use", 0.4D, 1.4D);
    }

    /** The blink is slung: a speedline streak runs the path. */
    private static void slingshotBlink(CueKit k) {
        Vec3 path = RiftArt.path(k);
        if (path != null) {
            RiftArt.streak(k, k.anchor(), k.anchor().add(path));
        }
        k.sound("minecraft:item.crossbow.shoot", 0.55D, 1.3D);
    }

    /** The axe lands and the ground splits: six cracks of void run out to the smash radius and close up slowly. */
    private static void splittingArrival(CueKit k) {
        Vec3 base = k.at(0.0D, 0.04D, 0.0D);
        double radius = Math.max(1.0D, k.number("radius", 2.5D));
        for (int index = 0; index < SPLIT_ANGLES.length; index++) {
            double length = radius * (index % 2 == 0 ? 1.0D : 0.75D);
            double angle = Math.toRadians(SPLIT_ANGLES[index]);
            Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            RiftArt.crack(k, base.add(spoke.multiply(0.25D)), spoke, length - 0.25D, 0.32D, 30);
        }
        RiftArt.ring(k, base, 0.4D, radius * 0.08D);
        k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.7D);
        k.sound("minecraft:block.deepslate.break", 0.7D, 0.7D);
    }

    /** A drowning player is shifted up: a sea-tinted dart runs the path to the surface with a few bubbles off it. */
    private static void surfaceShift(CueKit k) {
        Vec3 path = RiftArt.path(k);
        Vec3 end = path == null ? k.at(0.0D, 2.6D, 0.0D) : k.anchor().add(path);
        RiftArt.streak(k, k.anchor(), end, SEA);
        k.scatter(k.brush("adapt:bubble_stream"), k.anchor().add(end.subtract(k.anchor()).multiply(0.5D)), 3, 0.3D, 0.04D);
        k.sound("minecraft:block.bubble_column.upwards_inside", 0.5D, 1.4D);
    }

    /** The player breaks the surface: the splash sound. */
    private static void surfaceShiftBreach(CueKit k) {
        k.sound("minecraft:entity.player.splash", 0.5D, 1.3D);
    }

    /** The creature is caught: a thread ring cinches round its waist. */
    private static void taglockBind(CueKit k) {
        RiftArt.ring(k, k.at(0.0D, 1.0D, 0.0D), 1.0D - 0.3D * k.age(), -0.04D);
        if (k.at(0)) {
            k.sound("minecraft:block.respawn_anchor.charge", 0.55D, 1.4D);
        }
    }

    /** The block is marked: a thread ring closes on it. */
    private static void taglockMark(CueKit k) {
        RiftArt.ring(k, k.anchor(), 0.7D, -0.04D);
        k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.3D);
    }

    /** The taglocked creature lands with a shock: an impact and a shard wave out to the shock radius. */
    private static void taglockShock(CueKit k) {
        Vec3 feet = k.at(0.0D, 0.1D, 0.0D);
        double radius = Math.max(0.5D, k.number("radius", 2.5D));
        if (k.at(0)) {
            k.point(k.brush(RiftArt.IMPACT), feet, Vec3.ZERO);
            k.sound("minecraft:entity.enderman.teleport", 0.75D, 1.35D);
        }
        if (k.at(1)) {
            RiftArt.wave(k, feet, radius * 0.5D, 20, radius * 0.1D);
        }
    }

    /** Places trade: a shell of void shards pops round each body. */
    private static void taglockSwap(CueKit k) {
        RiftArt.pop(k, k.at(0.0D, 1.0D, 0.0D), 0.5D, 1.1D, 0xC8A0FF);
        k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.1D);
    }

    /** A small tear opens and pinches shut; the flying item it goes with is the read. */
    private static void tear(CueKit k) {
        double open = k.age() <= 2 ? (k.age() + 1) / 3.0D : (5 - k.age()) / 3.0D;
        RiftArt.tear(k, k.at(0.0D, 0.5D, 0.0D), k.look(), 0.8D, 0.35D, open);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.6D);
        }
    }

    /**
     * A thread from the flying pearl to whoever it will move, following the target where this client sees it. Thrown
     * from the hand without a target, it is the launch sound only.
     */
    private static void tether(CueKit k) {
        Vec3 pearl = k.anchor();
        if (!k.attached()) {
            if (k.at(0)) {
                k.sound("minecraft:entity.ender_eye.launch", 0.65D, 1.25D);
            }
            return;
        }
        Vec3 target = k.entity("target");
        if (target == null) {
            return;
        }
        Vec3 end = target.add(0.0D, 0.9D, 0.0D);
        double length = end.distance(pearl);
        if (length < 0.2D) {
            return;
        }
        RiftArt.thread(k, pearl, end, Math.min(0.6D, length * 0.04D));
    }

    /** The blink passes through and cuts: a speedline slash across the body. */
    private static void throughCut(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 slash = new Vec3(0.7D, 0.5D, 0.2D);
        if (k.at(0)) {
            RiftArt.streak(k, at.subtract(slash), at.add(slash));
            k.sound("minecraft:entity.player.attack.sweep", 0.6D, 1.4D);
        }
        if (k.at(1)) {
            k.scatter(k.brush("adapt:blood_drop"), at, 3, 0.15D, 0.02D);
        }
    }

    /** The trail's scent rises off the ground where the pearl will land. */
    private static void trailPearl(CueKit k) {
        if (k.attached()) {
            TrailPearlTether.draw(k);
            return;
        }
        k.scatter(k.brush("adapt:scent"), k.at(0.0D, 0.6D, 0.0D), 4, 0.6D, 0.02D);
        k.sound("minecraft:entity.fox.sniff", 0.5D, 1.0D);
    }

    /** A tree is taglocked: a thread runs back along the path to the player. */
    private static void treeTaglock(CueKit k) {
        Vec3 path = RiftArt.path(k);
        if (path != null) {
            RiftArt.thread(k, k.anchor(), k.anchor().add(path), Math.min(0.5D, path.length() * 0.05D));
        }
        k.sound("minecraft:block.wood.break", 0.6D, 0.8D);
    }

    /** The void lets go: a dart runs up the body, then a shell of shards breaks off it with the sound of glass. */
    private static void voidEscape(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 0.8D);
            RiftArt.streak(k, k.anchor(), k.at(0.0D, 1.9D, 0.0D));
        }
        if (k.at(1)) {
            k.sound("minecraft:block.glass.break", 0.35D, 1.6D);
            RiftArt.pop(k, chest, 0.35D, 1.0D, 0xFFFFFF);
            RiftArt.fling(k, chest, Vec3.UP, 80.0D, 4, 0.08D, 0.15D);
        }
    }

    /** The player fades into the void: its sound; the fade layer is the read. */
    private static void voidFade(CueKit k) {
        k.sound("minecraft:block.beacon.deactivate", 0.4D, 1.6D);
    }

    /** The kip launches out of the void: one tear ring races out along the ground. */
    private static void voidKip(CueKit k) {
        RiftArt.ring(k, k.at(0.0D, 0.05D, 0.0D), 0.7D, 0.08D);
        k.sound("minecraft:entity.breeze.jump", 0.45D, 1.2D);
    }

    /** A pet is fed from the void: the eat sound; the flying food is the read. */
    private static void voidRations(CueKit k) {
        k.sound("minecraft:entity.generic.eat", 0.5D, 1.1D);
    }

    /** Rift Resistance is granted: its sound; the effect icon is the read. */
    private static void voidShell(CueKit k) {
        k.sound("minecraft:item.armor.equip_iron", 0.5D, 1.2D);
    }

    /** A floating waystone shard: a slow band of ender eyes turns level round the point so the stone can be found. */
    private static void waystone(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.25D, 1.2D);
        }
        double strength = Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
        double bob = Math.sin(k.age() * 0.12D) * 0.05D;
        k.mesh(0, WorldMeshes.disc(WAYSTONE_RING, k.anchor().add(0.0D, bob, 0.0D), 0.3D, 0.5D).segments(24).repeat(2.0D)
                .turn(k.age() * 0.04D).alpha(0.9D * strength));
        if (k.every(10)) {
            k.point(k.brush(RiftArt.MOTE, "minecraft:portal"), k.anchor().add(k.gauss(0.1D), 0.0D, k.gauss(0.1D)),
                    new Vec3(0.0D, 0.02D, 0.0D));
        }
    }
}
