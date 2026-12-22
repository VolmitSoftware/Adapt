package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Excavation leading Axes: the Thrown Spade's soil trail and dug face, Widowmaker's grubbed stump and the felled line,
 * and Felling Slam's crack running past the slam's earth. Soil carries the action, bark the result.
 */
final class ExcavationAxesCues {
    static final int SPADE_TICKS = 10;
    static final int WIDOW_TICKS = 20;
    static final int WIDOW_LAND_TICKS = 12;
    static final int SLAM_TICKS = 12;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Id OAK_LOG = Id.minecraft("oak_log");
    private static final Id OAK_LEAVES = Id.minecraft("oak_leaves");
    private static final double TRAIL_REACH = 4.0D;
    private static final double CRACK_STEP = 1.5D;

    private ExcavationAxesCues() {
    }

    static void register(CueSet cues) {
        cues.cue("thrown_spade", SPADE_TICKS, ExcavationAxesCues::thrownSpade);
        cues.timed("widowmaker", WIDOW_TICKS, ExcavationAxesCues::widowmaker);
        cues.cue("felling_slam", SLAM_TICKS, ExcavationAxesCues::fellingSlam);
    }

    /**
     * Thrown Spade. Leaving the hand: a short trail of soil crumbs shakes off the shovel along the throw. Landing: clods
     * of the dug block burst back out of the face toward the thrower, bark splinters fly from a creature it hit, or a
     * couple of chips glance off a block it could not dig, and the whir of the return follows.
     */
    static void thrownSpade(CueKit k) {
        Vec3 heading = k.heading();
        if (k.flag("out")) {
            double reach = Math.max(1.0D, Math.min(TRAIL_REACH, k.number("reach", TRAIL_REACH)));
            if (k.at(0)) {
                k.sound("minecraft:item.trident.throw", 0.6D, 0.8D);
            }
            TradeArt.chipTrail(k, 0, k.anchor(), k.anchor().add(heading.multiply(reach)).add(0.0D, -0.6D, 0.0D), DIRT, 4,
                    (k.age() + 1.0D) / SPADE_TICKS * 1.4D, 0.12D);
            return;
        }
        Id block = k.id("block", DIRT);
        int dug = Math.max(0, k.integer("dug", 0));
        Vec3 back = heading.multiply(-1.0D).add(0.0D, 0.35D, 0.0D);
        if (k.at(0)) {
            k.sound(dug > 0 ? "minecraft:block.gravel.break" : "minecraft:block.wood.hit", 0.9D, 0.9D);
        }
        if (k.at(2)) {
            k.sound("minecraft:item.trident.return", 0.6D, 0.8D);
        }
        if (dug > 0) {
            TradeArt.chipsOut(k, 0, k.anchor(), back, block,
                    TradeArt.Chips.settle(Math.min(8, 3 + dug), 0.16D, 0.12D, k.ground().y()).size(0.08D, 0.14D), k.age(),
                    SPADE_TICKS);
        } else if (!k.flag("hit")) {
            TradeArt.chipsOut(k, 0, k.anchor(), back, block,
                    TradeArt.Chips.settle(2, 0.1D, 0.08D, k.ground().y()).size(0.05D, 0.08D), k.age(), SPADE_TICKS);
        }
        if (k.flag("hit")) {
            AxesArt.splinters(k, 10, k.anchor(), back, 4, AxesArt.BARK, 0.15D, 0, 6, SPADE_TICKS);
        }
    }

    /**
     * Widowmaker. The grub: a ring of soil heaves round the stump and clods pop out while the tree leans, and a faint
     * bark strip on the ground shows the line it will fall along. The landing: leaves burst along the line, bark
     * splinters fly where creatures were crushed, and the trunk's chips settle at its far end.
     */
    static void widowmaker(CueKit k) {
        Vec3 heading = k.heading();
        int length = Math.max(1, Math.min(32, k.integer("length", 6)));
        boolean wide = k.flag("wide");
        Id log = k.id("block", OAK_LOG);
        Vec3 ground = k.ground();
        if (!k.flag("land")) {
            int lean = Math.max(1, k.integer("lean", 8));
            if (k.at(0)) {
                k.sound("minecraft:block.rooted_dirt.break", 1.0D, 0.8D);
            }
            if (k.at(lean)) {
                k.sound("minecraft:block.wood.break", 0.8D, 0.6D);
            }
            double rise = Math.min(1.0D, (k.age() + 1.0D) / lean);
            double settle = k.age() < lean ? 1.0D : Math.max(0.0D, 1.0D - (k.age() - lean) / 6.0D);
            TradeArt.heave(k, 0, ground.subtract(heading.multiply(0.5D)), wide ? 1.3D : 0.8D, 0.45D, 0.25D * rise * settle,
                    settle, DIRT);
            TradeArt.chipsOut(k, 1, ground.subtract(heading.multiply(0.5D)).add(0.0D, 0.1D, 0.0D), null, DIRT,
                    TradeArt.Chips.settle(5, 0.12D, 0.16D, ground.y()), k.age(), lean + 4);
            Vec3 across = new Vec3(-heading.z(), 0.0D, heading.x());
            AxesArt.strip(k, 10, ground.add(heading.multiply(length / 2.0D)), heading, across, length, wide ? 2.0D : 1.5D,
                    AxesArt.BARK, 0.25D * k.envelope(3, 4));
            if (k.at(lean)) {
                AxesArt.splinters(k, 12, ground.subtract(heading.multiply(0.5D)).add(0.0D, 0.3D, 0.0D), heading, 3,
                        AxesArt.BARK, 0.12D, lean, lean + 6, lean + 10);
            }
            return;
        }
        Id leaves = k.id("leaves", OAK_LEAVES);
        int hits = Math.max(0, k.integer("hits", 0));
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.big_fall", 1.0D, 0.7D);
            k.sound("minecraft:block.azalea_leaves.break", 0.8D, 0.9D);
        }
        for (int part = 0; part < 3; part++) {
            Vec3 at = ground.add(heading.multiply(length * (part + 1.0D) / 3.0D)).add(0.0D, 0.5D, 0.0D);
            TradeArt.chipsOut(k, part * 6, at, Vec3.UP, leaves, TradeArt.Chips.settle(5, 0.1D, 0.12D, ground.y()),
                    k.age(), WIDOW_LAND_TICKS);
        }
        Vec3 end = ground.add(heading.multiply(length)).add(0.0D, 0.2D, 0.0D);
        TradeArt.chipsOut(k, 20, end, heading, log, TradeArt.Chips.settle(4, 0.12D, 0.1D, ground.y()), k.age(),
                WIDOW_LAND_TICKS);
        if (hits > 0) {
            AxesArt.splinters(k, 30, ground.add(heading.multiply(length / 2.0D)).add(0.0D, 0.4D, 0.0D), Vec3.UP,
                    2 + Math.min(4, hits), AxesArt.BARK, 0.14D, 0, 6, WIDOW_LAND_TICKS);
        }
    }

    /**
     * Felling Slam. Along the line: a dark crack runs out past the slam's earth to the end of the longer line, with wood
     * chips kicked up where it stops. On each target: bark splinters strip off the side the slam came from.
     */
    static void fellingSlam(CueKit k) {
        Vec3 heading = k.heading();
        if (k.flag("hit")) {
            Vec3 body = k.anchor().add(0.0D, 0.6D, 0.0D);
            if (k.at(0)) {
                k.sound("minecraft:item.axe.strip", 0.7D, 1.0D);
            }
            AxesArt.splinters(k, 0, body, heading.add(0.0D, 0.3D, 0.0D), 3, AxesArt.BARK, 0.14D, 0, 6, SLAM_TICKS);
            return;
        }
        int length = Math.max(1, Math.min(24, k.integer("length", 9)));
        int hits = Math.max(0, k.integer("hits", 0));
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.wood.break", 0.6D, 0.8D);
        }
        int cracks = (int) Math.ceil(length / CRACK_STEP);
        int shown = Math.min(cracks, k.age() + 1);
        double fade = k.envelope(1, 5);
        for (int index = 0; index < shown; index++) {
            Vec3 at = ground.add(heading.multiply((index + 0.5D) * CRACK_STEP));
            TradeArt.fracture(k, index, at, 0.6D, fade);
        }
        if (shown >= cracks) {
            Vec3 end = ground.add(heading.multiply(length)).add(0.0D, 0.1D, 0.0D);
            AxesArt.splinters(k, 20, end, Vec3.UP, 2 + Math.min(4, hits), AxesArt.BARK, 0.12D, cracks - 1, SLAM_TICKS - 4,
                    SLAM_TICKS);
        }
    }
}
