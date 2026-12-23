package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** Rift's coded cues for access, anchors, arrivals, blinks, chorus, conduits and craters. */
final class RiftArrivalCues {
    private static final int DIRT = 0x8A6A48;
    static final int PEARL_TEAL = 0x1E5E55;
    static final int PEARL_DARK = 0x0C2A26;
    static final int PEARL_SHARDS = 4;
    private static final int BULWARK_TICKS = 8;
    private static final int SHARD_TICKS = 10;
    private static final double SHARD_GRAVITY = 0.04D;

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
        cues.cue("bleeding_pull", 1, RiftArrivalCues::bleedingPull);
        cues.cue("blink", 1, RiftArrivalCues::blink);
        cues.cue("blink_bulwark", 1, RiftArrivalCues::blinkBulwark);
        cues.cue("blinkstrider", 12, RiftArrivalCues::blinkstrider);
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
        cues.cue("cornered_void", 12, RiftArrivalCues::corneredVoid);
        cues.cue("crater_clod", 3, RiftArrivalCues::craterClod);
        cues.cue("crater_landing", 1, RiftArrivalCues::craterLanding);
    }

    private static void accessBind(CueKit k) {
        Vec3 center = k.anchor();
        if (k.at(0)) {
            if (RiftArt.path(k) != null) {
                RiftArt.thread(k, RiftArt.pathEnd(k), center, 0.2D);
            }
            k.sound("minecraft:block.respawn_anchor.charge", 0.5D, 1.6D);
        }
        if (k.at(2)) {
            RiftFolds.ACCESS_BIND.play(k, center, 0.4D);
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

    private static void anchor(CueKit k) {
        Vec3 point = k.at(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            RiftFolds.ANCHOR.play(k, point, k.number("radius", 1.5D));
            k.sound("minecraft:block.respawn_anchor.charge", 0.5D, 1.3D);
        }
        if (k.at(2)) {
            RiftArt.thread(k, point, k.anchor(), 0.0D);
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
            RiftFolds.ANCHOR_RIFT.play(k, k.at(0.0D, 0.1D, 0.0D), radius * (k.at(0) ? 0.5D : 1.0D));
            CueMotifs.wake(k, k.brush(RiftArt.SHARD), k.at(0.0D, 0.1D, 0.0D), radius * (k.at(0) ? 0.5D : 1.0D), 3, 0.12D, 0.04D);
        }
    }

    /** The dive starts: one streak up past the body and the drop sound. */
    private static void anchorRiftDive(CueKit k) {
        RiftArt.streak(k, k.anchor(), k.at(0.0D, 2.0D, 0.0D));
        k.sound("minecraft:entity.enderman.teleport", 0.5D, 0.6D);
    }

    /** A blink closes behind the player. Gates supply their own arrival surface. */
    private static void arrival(CueKit k) {
        if (k.flag("blink")) {
            RiftArt.blink(k, k.at(0, 1.05D, 0).subtract(k.heading().multiply(0.48D)), k.heading());
        }
        k.sound("minecraft:block.amethyst_block.resonate", 0.35D, 1.4D);
    }

    /** A withering creature is dragged: a thread along the pull. */
    private static void bleedingPull(CueKit k) {
        if (RiftArt.path(k) != null) {
            RiftArt.thread(k, k.anchor(), RiftArt.pathEnd(k), 0.2D);
        }
        k.sound("minecraft:entity.wither.hurt", 0.25D, 1.6D);
    }

    /** The exit tears open at departure. A predicted move carries both ends in one cue. */
    private static void blink(CueKit k) {
        Vec3 path = RiftArt.path(k);
        if (path != null) {
            Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
            RiftArt.streak(k, chest, chest.add(path));
            Vec3 heading = RiftArt.unit(CueKit.flat(path), k.heading());
            Vec3 slit = k.at(0, 1.05D, 0);
            RiftArt.blink(k, slit, heading);
            if (k.flag("predicted")) {
                RiftArt.blink(k, slit.add(path).subtract(heading.multiply(0.48D)), heading);
            }
        }
        k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.4D);
    }

    static void blinkBulwark(CueKit k) {
        Vec3 chest = k.anchor();
        RiftFolds.BLINK_BULWARK.play(k, chest, 0.9D);
        // The shell would close round the actor's own camera and tint the whole view.
        if (!k.firstPersonActor()) {
            k.flourish(BULWARK_TICKS, (int age) -> WorldMeshes.sphere(MeshArt.BAND, chest, 1.05D, 6, 0.0D, 1.0D).segments(16)
                    .tint(RiftArt.VOID.packed()).alpha(0.35D * MeshArt.fade(age, BULWARK_TICKS)));
        }
        k.sound("minecraft:item.shield.block", 0.8D, 1.3D);
    }

    /** A blink bores into soft ground: clods kick out of the hole. */
    private static void blinkBurrow(CueKit k) {
        k.cone(k.brush("adapt:dirt_clod"), k.at(0.0D, -0.8D, 0.0D), Vec3.UP, 45.0D, 6, 0.1D, 0.22D);
        k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.6D);
    }

    private static void blinkDraw(CueKit k) {
        if (k.at(0)) {
            RiftFolds.BLINK_DRAW.play(k, k.anchor(), .88);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.crossbow.loading_middle", 0.5D, 1.6D);
        }
    }

    /** A blink fails: a small tear opens and collapses at the chest. */
    private static void blinkFizzle(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.0D + k.number("lift", 0.0D), 0.0D);
        RiftArt.tear(k, chest, k.look(), 0.6D, 0.2D, 1.0D - k.age() / 3.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.beacon.deactivate", 0.4D, 1.6D);
        }
    }

    /** The player blinks behind a mob: a tear snaps shut at the spot. */
    private static void blinkJab(CueKit k) {
        RiftArt.tear(k, k.anchor(), k.look(), 1.2D, 0.5D, 0.6D);
        k.sound("minecraft:entity.enderman.teleport", 0.25D, 1.8D);
    }

    /** The jab lands: knuckle sparks off an impact ring. */
    private static void blinkJabPunch(CueKit k) {
        Vec3 at = k.anchor();
        CueMotifs.scatter(k, k.brush("adapt:knuckle_spark"), at, 0.15D, 8, 0.15D, false);
        k.point(k.brush(RiftArt.IMPACT), at, Vec3.ZERO);
        k.sound("minecraft:entity.player.attack.strong", 1.0D, 1.8D);
        k.sound("minecraft:entity.player.attack.crit", 0.7D, 1.4D);
    }

    /** A pearl bores a block: rock chips spit out. */
    private static void burrowingPearl(CueKit k) {
        k.scatter(k.brush("adapt:rock_chip"), k.anchor(), 4, 0.2D, 0.08D);
    }

    private static void chorusEscape(CueKit k) {
        RiftFolds.CHORUS_ESCAPE.play(k, k.at(0.0D, 0.8D, 0.0D), 0.85D, RiftArt.CHORUS.packed());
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
            RiftArt.thread(k, k.anchor(), RiftArt.pathEnd(k), 0.3D);
        }
        k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.6D);
    }

    /** Linked crafters deliver: the take sound; the flying items are the read. */
    private static void conduitCrafter(CueKit k) {
        k.sound("minecraft:ui.stonecutter.take_result", 0.3D, 1.4D);
    }

    /**
     * A save sets off the Hunter reactions: the violet fold of the save closes at the feet, and a dark-red ring pushes
     * out across the ground from the body.
     */
    static void corneredVoid(CueKit k) {
        int age = k.age();
        if (k.at(0)) {
            RiftFolds.CORNERED_VOID.play(k, k.at(0.0D, 0.05D, 0.0D), 1.45, SkillMaterial.RIFT_VIOLET.packed());
            k.sound("minecraft:entity.fox.aggro", 0.55D, 0.8D);
        }
        if (age >= 1 && age <= 10) {
            double radius = 0.3D + 0.9D * (age - 1) / 9.0D;
            double alpha = 0.8D * Math.min(1.0D, (11.0D - age) / 5.0D);
            k.mesh(0, WorldMeshes.disc(MeshArt.RIPPLE, k.at(0.0D, 0.03D, 0.0D), Math.max(0.02D, radius - 0.12D), radius)
                    .segments(24).tint(SkillMaterial.HUNTER_BLOOD.packed()).alpha(alpha));
        }
    }

    /**
     * Sneaking snaps the player to their flying pearl: a blink slit opens where they stood and another behind them at
     * the pearl, and the pearl breaks into dark shards that fall away.
     */
    static void blinkstrider(CueKit k) {
        Vec3 path = RiftArt.path(k);
        Vec3 end = RiftArt.pathEnd(k);
        Vec3 heading = RiftArt.unit(path == null ? null : CueKit.flat(path), k.heading());
        if (k.at(0)) {
            RiftArt.blink(k, k.at(0.0D, 1.05D, 0.0D), heading);
            RiftArt.blink(k, end.add(0.0D, 1.05D, 0.0D).subtract(heading.multiply(0.48D)), heading);
            k.sound(Id.minecraft("entity.enderman.teleport"), end, 0.6D, 1.2D);
            k.sound(Id.minecraft("entity.ender_eye.death"), end, 0.4D, 1.3D);
            for (int mote = 0; mote < 2; mote++) {
                k.point(k.brush(RiftArt.MOTE, "minecraft:portal"), end.add(k.gauss(0.08D), k.gauss(0.08D), k.gauss(0.08D)),
                        new Vec3(0.0D, 0.01D, 0.0D));
            }
        }
        int age = k.age();
        if (age >= SHARD_TICKS) {
            return;
        }
        for (int shard = 0; shard < PEARL_SHARDS; shard++) {
            Vec3 out = ChronosArt.spoke(30.0D + shard * 90.0D);
            double speed = 0.06D + 0.04D * (shard % 2);
            Vec3 at = end.add(out.multiply(speed * age)).add(0.0D, 0.03D * age - 0.5D * SHARD_GRAVITY * age * age, 0.0D);
            Quat spin = Quat.axisAngle((float) out.z(), 0.0F, (float) -out.x(), age * 0.5F + shard);
            Transform pose = new Transform(Vec3.ZERO, spin, new Vec3(0.08D, 0.03D, 0.03D), Quat.IDENTITY);
            double alpha = Math.min(1.0D, (SHARD_TICKS - age) / 4.0D);
            k.mesh(shard, WorldMeshes.piece(at, FxPiece.SHARD, pose).tint(shard % 2 == 0 ? PEARL_TEAL : PEARL_DARK).alpha(alpha));
        }
    }

    /** A clod is hurled at a mob: clods fly the path and burst where they strike. */
    private static void craterClod(CueKit k) {
        Vec3 end = RiftArt.pathEnd(k);
        if (k.at(0) && RiftArt.path(k) != null) {
            k.scatter(k.brush("adapt:dirt_clod"), k.anchor(), 3, 0.15D, 0.05D);
        }
        if (k.at(2)) {
            k.scatter(k.brush("adapt:dirt_clod"), end, 5, 0.25D, 0.05D);
            k.sound(Id.parseAdapt("minecraft:block.gravel.break"), end, 0.4D, 1.0D);
        }
    }

    /** A pearl lands hard on soft ground: an earth-tinted ripple heaves out and clods kick up. */
    private static void craterLanding(CueKit k) {
        RiftFolds.CRATER_LANDING.play(k, k.at(0.0D, 0.03D, 0.0D), 1.45, DIRT);
        k.cone(k.brush("adapt:dirt_clod"), k.anchor(), Vec3.UP, 50.0D, 5, 0.1D, 0.2D);
        k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.7D);
    }
}
