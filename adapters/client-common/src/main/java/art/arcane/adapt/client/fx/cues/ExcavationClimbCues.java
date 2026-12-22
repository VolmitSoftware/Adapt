package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Excavation leading Agility: the face crumbs of Claw Up, Plough Run's cut and wake, and Slide Slam's running ridge. */
final class ExcavationClimbCues {
    static final int CLAW_TICKS = 8;
    static final int PLOUGH_TICKS = 10;
    static final int SLAM_HIT_TICKS = 10;
    /** Ticks the ridge takes to sink once the ride is over. */
    static final int RIDGE_SETTLE = 6;
    /** How far the ridge's crest runs ahead of the slider's feet. */
    static final double RIDGE_LEAD = 1.2D;
    private static final double CHEST = 1.2D;

    private ExcavationClimbCues() {
    }

    static void register(CueSet cues) {
        cues.cue("claw_up", CLAW_TICKS, ExcavationClimbCues::clawUp);
        cues.cue("plough_run", PLOUGH_TICKS, ExcavationClimbCues::ploughRun);
        cues.timed("slide_slam", SLAM_HIT_TICKS, ExcavationClimbCues::slideSlam);
    }

    /** The face's normal pointing back out at the climber: against the level {@code direction} the body presses. */
    static Vec3 outOf(Vec3 direction) {
        Vec3 flat = CueKit.flat(direction);
        return flat.lengthSquared() < 1.0E-6D ? Vec3.UP : flat.normalize().multiply(-1.0D);
    }

    /** A handhold: crumbs of the face's own block break off under the hands and fall down the face. */
    static void clawUp(CueKit k) {
        Id block = ExcavationCues.ground(k);
        Vec3 normal = outOf(k.heading());
        Vec3 hands = k.anchor().add(normal.multiply(0.05D));
        if (k.at(0)) {
            k.sound(k.id("sound", Id.minecraft("block.gravel.step")), hands, 0.4D, 0.9D + k.random().nextDouble() * 0.2D);
        }
        TradeArt.chipsOut(k, 0, hands, normal, block, TradeArt.Chips.thrown(3, 0.05D).size(0.05D, 0.09D), k.age(),
                CLAW_TICKS);
    }

    /** The cut: chips of the dug block spray back at chest height and a leather-brown dust wake rolls off the feet. */
    static void ploughRun(CueKit k) {
        Id block = ExcavationCues.ground(k);
        Vec3 heading = k.heading();
        Vec3 feet = k.vector("feet", k.anchor().subtract(heading.multiply(1.5D)));
        Vec3 chest = feet.add(heading.multiply(0.7D)).add(0.0D, CHEST, 0.0D);
        if (k.at(0)) {
            k.sound(k.id("sound", Id.minecraft("block.sand.break")), k.anchor(), 0.4D, 0.9D + k.random().nextDouble() * 0.2D);
        }
        TradeArt.chipsOut(k, 0, chest, heading.multiply(-1.0D).add(0.0D, 0.3D, 0.0D), block,
                TradeArt.Chips.thrown(5, 0.12D).size(0.05D, 0.1D), k.age(), PLOUGH_TICKS);
        TradeArt.heaveRun(k, 10, feet.add(heading.multiply(-0.4D)), 0.2D, 0.6D, 0.08D, 0, PLOUGH_TICKS - 2, block,
                SkillMaterial.AGILITY_LEATHER.packed());
        if (k.at(1)) {
            k.cone(k.brush("adapt:scuff", "minecraft:poof").tint(SkillMaterial.AGILITY_LEATHER), feet.add(0.0D, 0.1D, 0.0D),
                    heading.multiply(-1.0D).add(0.0D, 0.4D, 0.0D), 35.0D, 2, 0.04D, 0.08D);
        }
    }

    /** Where the ridge's crest stands {@code age} ticks into a {@code ride}-tick ride down a {@code length}-block line. */
    static double ridgeAlong(int age, int ride, int length) {
        double share = Math.min(1.0D, (age + 1.0D) / Math.max(1, ride));
        return Math.min(length, share * length) + RIDGE_LEAD;
    }

    /**
     * Slide Slam: a low ridge of the ground's own block runs just ahead of the slider down the whole line, a leather
     * dust trail behind it, and it sinks when the ride is done. A hit throws a burst of the ground at the target's feet
     * with a deep thud.
     */
    static void slideSlam(CueKit k) {
        Id block = ExcavationCues.ground(k);
        if (k.flag("hit")) {
            Vec3 floor = k.ground();
            if (k.at(0)) {
                k.sound("minecraft:entity.player.big_fall", 0.8D, 0.7D);
                k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.6D);
            }
            TradeArt.chipsOut(k, 0, floor.add(0.0D, 0.05D, 0.0D), null, block, TradeArt.Chips.settle(5, 0.1D, 0.14D, floor.y()),
                    k.age(), SLAM_HIT_TICKS);
            return;
        }
        Vec3 heading = k.heading();
        int length = Math.max(1, Math.min(32, k.integer("length", 8)));
        int ride = Math.max(1, k.integer("ride", length * 4));
        Vec3 start = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 1.0D, 0.6D);
        }
        double along = ridgeAlong(k.age(), ride, length);
        Vec3 over = start.add(heading.multiply(along));
        Vec3 crest = ExcavationArt.floor(k, over.add(0.0D, 0.5D, 0.0D), over);
        double sink = k.age() < ride ? 1.0D : Math.max(0.0D, 1.0D - (k.age() - ride + 1.0D) / RIDGE_SETTLE);
        if (sink > 0.0D) {
            TradeArt.heave(k, 0, crest, 0.55D, 0.45D, 0.35D * sink, Math.min(1.0D, (k.age() + 1.0D) / 2.0D) * sink, block);
        }
        if (k.age() < ride && k.every(2)) {
            Vec3 heel = crest.subtract(heading.multiply(RIDGE_LEAD + 0.4D)).add(0.0D, 0.05D, 0.0D);
            k.cone(k.brush("adapt:scuff", "minecraft:poof").tint(SkillMaterial.AGILITY_LEATHER), heel,
                    heading.multiply(-1.0D).add(0.0D, 0.5D, 0.0D), 30.0D, 1, 0.03D, 0.06D);
        }
    }
}
