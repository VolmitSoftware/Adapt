package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Rift's coded cues for access, anchors, arrivals, blinks, chorus, conduits and craters. */
final class RiftArrivalCues {
    private RiftArrivalCues() {
    }

    static void register(CueSet cues) {
        cues.cue("access_bind", 3, RiftArrivalCues::accessBind);
        cues.cue("access_open", 1, RiftArrivalCues::accessOpen);
        cues.cue("access_tear", 1, RiftArrivalCues::accessTear);
        cues.cue("anchor", 3, RiftArrivalCues::anchor);
        cues.cue("anchor_rift", 3, RiftArrivalCues::anchorRift);
        cues.cue("anchor_rift_dive", 1, RiftArrivalCues::anchorRiftDive);
        cues.cue("arrival", 1, RiftArrivalCues::arrival);
        cues.cue("arrival_splash", 2, RiftArrivalCues::arrivalSplash);
        cues.cue("axe_anchor", 1, RiftArrivalCues::axeAnchor);
        cues.cue("bleeding_pull", 1, RiftArrivalCues::bleedingPull);
        cues.cue("blink", 1, RiftArrivalCues::blink);
        cues.cue("blink_bulwark", 1, RiftArrivalCues::blinkBulwark);
        cues.cue("blink_burrow", 1, RiftArrivalCues::blinkBurrow);
        cues.cue("blink_draw", 3, RiftArrivalCues::blinkDraw);
        cues.cue("blink_fizzle", 3, RiftArrivalCues::blinkFizzle);
        cues.cue("blink_jab", 1, RiftArrivalCues::blinkJab);
        cues.cue("blink_jab_punch", 1, RiftArrivalCues::blinkJabPunch);
        cues.cue("burrowing_pearl", 1, RiftArrivalCues::burrowingPearl);
        cues.cue("chorus_escape", 1, RiftArrivalCues::chorusEscape);
        cues.cue("chorus_orchard", 1, RiftArrivalCues::chorusOrchard);
        cues.cue("conduit", 1, RiftArrivalCues::conduit);
        cues.cue("conduit_crafter", 1, RiftArrivalCues::conduitCrafter);
        cues.cue("conduit_supply", 1, RiftArrivalCues::conduitSupply);
        cues.cue("cornered_void", 1, RiftArrivalCues::corneredVoid);
        cues.cue("crater_clod", 3, RiftArrivalCues::craterClod);
        cues.cue("crater_landing", 1, RiftArrivalCues::craterLanding);
    }

    /** A portkey binds: a thread runs from the hand to the block and a ring cinches on it. */
    private static void accessBind(CueKit k) {
        Vec3 center = k.anchor();
        if (k.at(0)) {
            if (RiftArt.path(k) != null) {
                RiftArt.thread(k, RiftArt.pathEnd(k), center, 10, 0.2D);
            }
            k.sound("minecraft:block.respawn_anchor.charge", 0.5D, 1.6D);
        }
        if (k.at(2)) {
            k.ring(k.brush(RiftArt.TEAR), center, 0.4D, 8, -0.04D, 0.0D);
            k.sound("minecraft:block.ender_chest.close", 0.5D, 0.8D);
        }
    }

    /** A remote container opens: its sound only, since the screen opens over it. */
    private static void accessOpen(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.ender_chest.open", 1.0D, 1.0D);
        }
    }

    /** An item comes out of a hand tear: a quiet open; the flying item is the read. Silent when held open. */
    private static void accessTear(CueKit k) {
        if (!k.attached() && k.at(0)) {
            k.sound("minecraft:block.ender_chest.open", 0.25D, 1.6D);
        }
    }

    /** An eye is bound to a spot: a shard ring draws in a block above it, then a thread drops to the block. */
    private static void anchor(CueKit k) {
        Vec3 point = k.at(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            k.ring(k.brush(RiftArt.SHARD), point, k.number("radius", 1.5D), 16, -0.12D, 0.0D);
            k.sound("minecraft:block.respawn_anchor.charge", 0.5D, 1.3D);
        }
        if (k.at(2)) {
            k.line(k.brush(RiftArt.THREAD), k.anchor(), point, 6, Vec3.ZERO);
            k.sound("minecraft:block.respawn_anchor.set_spawn", 0.4D, 1.4D);
        }
    }

    /** A heavy dive lands: a shard wave races out to {@code radius} over two ticks with the impact. */
    private static void anchorRift(CueKit k) {
        double radius = k.number("radius", 3.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.6D, 0.6D);
        }
        if (k.at(0) || k.at(2)) {
            RiftArt.wave(k, k.at(0.0D, 0.1D, 0.0D), radius * (k.at(0) ? 0.5D : 1.0D), k.at(0) ? 12 : 20, 0.12D);
        }
    }

    /** The dive starts: one streak up past the body and the drop sound. */
    private static void anchorRiftDive(CueKit k) {
        RiftArt.streak(k, RiftArt.STREAK, k.anchor(), k.at(0.0D, 2.0D, 0.0D), 6, 0.45D);
        k.sound("minecraft:entity.enderman.teleport", 0.5D, 0.6D);
    }

    /** A blink lands: its chime; the departure streak already showed where. */
    private static void arrival(CueKit k) {
        k.sound("minecraft:block.amethyst_block.resonate", 0.35D, 1.4D);
    }

    /** A potion breaks on a pearl landing: one ring of edges out to the splash and the break sound. */
    private static void arrivalSplash(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.8D, 1.1D);
        }
        if (k.at(1)) {
            k.ring(k.brush(RiftArt.TEAR), k.at(0.0D, -0.4D, 0.0D), 2.0D, 14, 0.1D, 0.0D);
        }
    }

    /** The blink snaps to a thrown axe: steel sparks at the spot. */
    private static void axeAnchor(CueKit k) {
        k.scatter(k.brush("adapt:steel_spark"), k.anchor(), 5, 0.12D, 0.08D);
        k.sound("minecraft:item.trident.return", 0.6D, 1.2D);
    }

    /** A withering creature is dragged: a thread along the pull. */
    private static void bleedingPull(CueKit k) {
        if (RiftArt.path(k) != null) {
            RiftArt.thread(k, k.anchor(), RiftArt.pathEnd(k), 8, 0.2D);
        }
        k.sound("minecraft:entity.wither.hurt", 0.25D, 1.6D);
    }

    /** A blink departs: one speedline streak along the path to the landing. */
    private static void blink(CueKit k) {
        Vec3 path = RiftArt.path(k);
        if (path != null) {
            Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
            RiftArt.streak(k, RiftArt.STREAK, chest, chest.add(path), 16, 0.6D);
            Vec3 heading = RiftArt.unit(CueKit.flat(path), k.heading());
            Vec3 front = RiftArt.pathEnd(k).add(heading.x() * 1.6D, 1.0D, heading.z() * 1.6D);
            k.ring(k.brush(RiftArt.TEAR), front, 0.25D, 8, -0.04D, 0.0D);
        }
        k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.4D);
    }

    /** A blocked hit after a blink: one shard ring at the body and the shield sound. */
    private static void blinkBulwark(CueKit k) {
        k.ring(k.brush(RiftArt.SHARD), k.anchor(), 0.9D, 12, 0.04D, 0.0D);
        k.sound("minecraft:item.shield.block", 0.8D, 1.3D);
    }

    /** A blink bores into soft ground: clods kick out of the hole. */
    private static void blinkBurrow(CueKit k) {
        k.cone(k.brush("adapt:dirt_clod"), k.at(0.0D, -0.8D, 0.0D), Vec3.UP, 45.0D, 6, 0.1D, 0.22D);
        k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.6D);
    }

    /** A drawn shot locks on: a thread ring cinches on the creature in the sights. */
    private static void blinkDraw(CueKit k) {
        if (k.during(0, 2)) {
            k.ring(k.brush(RiftArt.THREAD), k.anchor(), 0.9D - 0.2D * k.age(), 12, -0.04D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.crossbow.loading_middle", 0.5D, 1.6D);
        }
    }

    /** A blink fails: a small tear opens and collapses at the chest. */
    private static void blinkFizzle(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.0D + k.number("lift", 0.0D), 0.0D);
        RiftArt.tear(k, chest, k.look(), 0.6D, 0.2D, 1.0D - k.age() / 3.0D, 6, -0.02D);
        if (k.at(0)) {
            k.sound("minecraft:block.beacon.deactivate", 0.4D, 1.6D);
        }
    }

    /** The player blinks behind a mob: a tear snaps shut at the spot. */
    private static void blinkJab(CueKit k) {
        RiftArt.tear(k, k.anchor(), k.look(), 1.2D, 0.5D, 0.6D, 10, -0.03D);
        k.sound("minecraft:entity.enderman.teleport", 0.25D, 1.8D);
    }

    /** The jab lands: knuckle sparks off an impact ring. */
    private static void blinkJabPunch(CueKit k) {
        Vec3 at = k.anchor();
        k.sphere(k.brush("adapt:knuckle_spark"), at, 0.15D, 8, 0.15D, false);
        k.point(k.brush(RiftArt.IMPACT), at, Vec3.ZERO);
        k.sound("minecraft:entity.player.attack.strong", 1.0D, 1.8D);
        k.sound("minecraft:entity.player.attack.crit", 0.7D, 1.4D);
    }

    /** A pearl bores a block: rock chips spit out. */
    private static void burrowingPearl(CueKit k) {
        k.scatter(k.brush("adapt:rock_chip"), k.anchor(), 4, 0.2D, 0.08D);
    }

    /** Chorus fruit stands in for a pearl: one ring of chorus dust round the body. */
    private static void chorusEscape(CueKit k) {
        k.ring(k.dust(RiftArt.CHORUS, 1.0F), k.at(0.0D, 0.8D, 0.0D), 0.7D, 12, -0.03D, 0.05D);
        k.sound("minecraft:block.chorus_flower.grow", 0.6D, 1.2D);
    }

    /** Chorus answers: a puff of sprouts where it grew. */
    private static void chorusOrchard(CueKit k) {
        k.scatter(k.brush("adapt:sprout"), k.anchor(), 5, 0.2D, 0.03D);
        k.sound("minecraft:block.chorus_flower.grow", 0.4D, 1.2D);
    }

    /** A conduit carries: a thread to the linked container; the flying items are the read. */
    private static void conduit(CueKit k) {
        if (RiftArt.path(k) != null) {
            RiftArt.thread(k, k.anchor(), RiftArt.pathEnd(k), 10, 0.3D);
        }
        k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.6D);
    }

    /** Linked crafters deliver: the take sound; the flying items are the read. */
    private static void conduitCrafter(CueKit k) {
        k.sound("minecraft:ui.stonecutter.take_result", 0.3D, 1.4D);
    }

    /** Supply refills the hand: the pickup sound; the flying item is the read. */
    private static void conduitSupply(CueKit k) {
        k.sound("minecraft:entity.item.pickup", 0.4D, 1.4D);
    }

    /** A cornered save turns feral: an amber ring slams out along the ground. */
    private static void corneredVoid(CueKit k) {
        k.ring(k.dust(RiftArt.AMBER, 1.2F), k.at(0.0D, 0.1D, 0.0D), 0.8D, 14, 0.08D, 0.0D);
        k.sound("minecraft:entity.wolf.growl", 0.5D, 1.2D);
    }

    /** A clod is hurled at a mob: clods fly the path and burst where they strike. */
    private static void craterClod(CueKit k) {
        Vec3 end = RiftArt.pathEnd(k);
        if (k.at(0) && RiftArt.path(k) != null) {
            RiftArt.streak(k, "adapt:dirt_clod", k.anchor(), end, 6, 0.25D);
        }
        if (k.at(2)) {
            k.scatter(k.brush("adapt:dirt_clod"), end, 5, 0.25D, 0.05D);
            k.sound(Id.parseAdapt("minecraft:block.gravel.break"), end, 0.4D, 1.0D);
        }
    }

    /** A pearl lands hard on soft ground: a ring of clods heaves out. */
    private static void craterLanding(CueKit k) {
        k.ring(k.brush("adapt:dirt_clod"), k.anchor(), 0.8D, 12, 0.1D, 0.18D);
        k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.7D);
    }
}
