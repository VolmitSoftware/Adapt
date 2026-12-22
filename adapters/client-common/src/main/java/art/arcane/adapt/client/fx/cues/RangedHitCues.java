package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.client.world.BoltStyle;
import art.arcane.adapt.client.world.SeekTrails;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Ranged's secondary coded cues: locks, fizzles, nocks, web snaps and aim beats. */
final class RangedHitCues {
    private static final Rgb SEEKER_RED = new Rgb(200, 30, 50);
    private static final Rgb SIGHT_GOLD = new Rgb(250, 200, 70);
    private static final Rgb SKID = new Rgb(140, 120, 100);
    private static final Rgb ENDER = new Rgb(60, 180, 150);
    private static final Rgb WITHER = new Rgb(45, 35, 45);

    private RangedHitCues() {
    }

    static void register(CueSet cues) {
        seeker(cues);
        sight(cues);
        webs(cues);
        nocks(cues);
    }

    /** Heartseeker's lock, pass-through and lost-target beats, the steered-arrow streak, and Piercing's streak. */
    private static void seeker(CueSet cues) {
        cues.cue("seeker_lock", 12, (CueKit k) -> {
            if (k.at(6)) {
                k.sound("minecraft:block.note_block.bell", 0.5D, 1.9D);
                k.sound("minecraft:entity.experience_orb.pickup", 0.35D, 0.6D);
            }
        });
        cues.cue("seeker_pass", 10, (CueKit k) -> {
            if (k.at(0)) {
                Vec3 exit = unit(k.vector("direction", Vec3.ZERO), k.look());
                k.disc(k.dust(SEEKER_RED, 1.0F), k.anchor(), exit, 0.5D, k.count(6), 0.06D, 0.0D);
                k.sound("minecraft:block.note_block.flute", 0.6D, 2.0D);
            }
        });
        cues.cue("seeker_snuff", 14, (CueKit k) -> {
            if (k.at(0)) {
                boolean block = k.flag("block");
                k.sound("minecraft:block.note_block.flute", 0.4D, block ? 0.8D : 0.7D);
            }
        });
        cues.cue("seek_trail", 1, RangedHitCues::seekTrail);
        cues.cue("spotter_sight", 12, RangedHitCues::spotterSight);
        cues.cue("pierce_streak", 16, (CueKit k) -> {
            if (k.at(0)) {
                int hits = Math.max(3, k.integer("hits", 3));
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, Math.min(2.0D, 1.3D + (0.1D * hits)));
            }
        });
        cues.cue("pin_drag", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.rooted_dirt.step", 0.5D, 0.8D);
            }
        });
    }

    /** A steered arrow drawn as its streak for as long as the server keeps the cue on it. */
    static void seekTrail(CueKit k) {
        BoltStyle base = BoltStyle.DEFAULT;
        SeekTrails.hold(k.entityId(), new BoltStyle(k.color("tail", Rgb.of(base.tailColor())).packed(),
                k.color("head", Rgb.of(base.headColor())).packed(), base.length(), base.peakAlpha(), base.widthFrom(), base.widthTo()));
    }

    /**
     * Spotter Shot, seen only by the golem's owner: a thin rune line from the golem's head to the foe it is calling the
     * shot on, and a rune glyph at the head turned to face the foe, with the golem's own body sound.
     */
    static void spotterSight(CueKit k) {
        Vec3 golem = k.entity("golem");
        Vec3 foe = k.entity("foe");
        if (golem == null || foe == null) {
            return;
        }
        Vec3 head = golem.add(0.0D, k.number("eye", 1.5D), 0.0D);
        Vec3 target = foe.add(0.0D, k.number("foe_mid", 0.9D), 0.0D);
        if (k.at(0)) {
            k.sound(k.id("sound", Id.minecraft("block.copper.hit")), head, 0.4D, k.number("pitch", 1.3D));
        }
        int rune = SkillMaterial.GOLEMANCY_RUNE.packed();
        if (k.age() <= 6) {
            double alpha = 0.6D * Math.min(1.0D, k.age() + 1.0D) * Math.min(1.0D, (6.0D - k.age()) / 4.0D);
            GearMeshes.strand(k, 0, GearMeshes.STRAND, rune, head, target, 0.04D, alpha, k.age() * 0.2D);
        }
        if (k.age() <= 8) {
            Vec3 facing = unit(target.subtract(head), k.look());
            k.mesh(1, RangedArt.square(RangedArt.GLYPH, head.add(facing.multiply(0.35D)), facing, 0.3D)
                    .tint(rune).alpha(0.8D * (1.0D - k.age() / 8.0D)));
        }
    }

    /** Trajectory Sight: drawing, loosing, a locked preview target and an aimed kill. */
    private static void sight(CueSet cues) {
        cues.cue("sight_draw", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.hat", 0.35D, 1.4D);
            }
        });
        cues.cue("sight_loose", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.hat", 0.3D, 0.8D);
            }
        });
        cues.cue("sight_lock", 10, (CueKit k) -> {
            if (k.at(5)) {
                k.sound("minecraft:block.note_block.pling", 0.3D, 2.0D);
            }
        });
        cues.cue("sight_kill", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.arrow.hit", 0.7D, 1.6D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.note_block.bell", 0.5D, 2.0D);
            }
        });
    }

    /** Web Bomb rot and bind, and Hunter's Web being cut. */
    private static void webs(CueSet cues) {
        cues.cue("web_rot", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.rooted_dirt.break", 0.7D, 1.0D);
            }
        });
        cues.cue("web_bind", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.wool.place", 0.5D, 1.3D);
            }
        });
        cues.cue("web_cut", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:web_strand", "minecraft:white_ash"), k.anchor(), k.heading().multiply(-1.0D), 60.0D, 4, 0.12D, 0.2D);
                k.sound("minecraft:entity.sheep.shear", 0.8D, 1.2D);
            }
        });
    }

    /** Tips nocked onto arrows, a pearl shot that fizzles, a braced shot and a quietly cut tripwire. */
    private static void nocks(CueSet cues) {
        cues.cue("pearl_nock", 10, (CueKit k) -> {
            if (k.at(6)) {
                k.sound("minecraft:entity.ender_pearl.throw", 0.3D, 1.6D);
            }
            if (k.firstPersonActor()) {
                return;
            }
            Vec3 hand = hand(k);
            if (k.age() < 6) {
                double radius = 0.5D - 0.08D * k.age();
                double angle = Math.toRadians(k.age() * 60.0D);
                for (int mote = 0; mote < 2; mote++) {
                    double turn = angle + Math.PI * mote;
                    Vec3 at = hand.add(Math.cos(turn) * radius, 0.1D * Math.sin(turn), Math.sin(turn) * radius);
                    k.point(k.brush("adapt:pocket_rift", "minecraft:portal"), at, hand.subtract(at).multiply(0.1D));
                }
            }
            if (k.at(6)) {
                k.point(k.dust(ENDER, 0.8F), hand, Vec3.ZERO);
            }
        });
        cues.cue("pearl_fizzle", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:pocket_rift", "minecraft:portal"), k.anchor(), 4, 0.3D, 0.02D);
                k.sound("minecraft:block.amethyst_block.break", 0.3D, 0.7D);
            }
        });
        cues.cue("skull_nock", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.wither_skeleton.ambient", 0.3D, 1.4D);
            }
            if (k.age() < 8 && !k.firstPersonActor()) {
                Vec3 along = hand(k).add(k.look().multiply(0.12D * k.age()));
                k.point(k.dust(WITHER, 0.8F), along, Vec3.UP.multiply(0.01D));
                if (k.every(2)) {
                    k.point(k.brush("adapt:soul_wisp", "minecraft:soul"), along, new Vec3(0.0D, 0.03D, 0.0D));
                }
            }
        });
        cues.cue("vial_nock", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.empty", 0.4D, 1.3D);
            }
        });
        cues.cue("trip_disarm", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.tripwire.detach", 0.5D, 1.2D);
            }
        });
    }

    private static Vec3 unit(Vec3 vector, Vec3 fallback) {
        return vector == null || vector.lengthSquared() < 1.0E-9D ? fallback : vector.normalize();
    }

    /** The actor's off hand, where a tip is nocked onto the arrow. */
    private static Vec3 hand(CueKit k) {
        Vec3 look = k.look();
        return k.at(0.0D, 1.3D, 0.0D).add(CueKit.flat(look).multiply(0.4D)).add(CueKit.side(look).multiply(-0.3D));
    }
}
