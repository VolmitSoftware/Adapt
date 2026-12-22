package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Ranged's pair cues that no longer fit in {@link RangedCues}. */
final class RangedPairCuesA {
    private static final int SLIP_TICKS = 10;
    private static final int RELEASE_TICKS = 8;
    private static final int STRIDE_PERIOD = 4;
    private static final double STRIDE_MIN_SPEED = 0.1D;
    private static final double STRIDE_MAX_LIFT = 0.3D;
    private static final Id STONE = Id.minecraft("stone");
    private static final int SPAN_LINE_TICKS = 12;
    private static final int SPAN_TICKS = 40;
    private static final int SPAN_DASHES = 16;
    private static final int TROWEL_TICKS = 12;
    private static final int TOWER_TICKS = 12;
    private static final int FOLD_TICKS = 8;
    private static final int FELL_TICKS = 12;
    private static final int FELL_BARK = SkillMaterial.AXES_BARK.packed();

    private RangedPairCuesA() {
    }

    static void register(CueSet cues) {
        cues.cue("slipped_guard", SLIP_TICKS + 2, RangedPairCuesA::slippedGuard);
        cues.cue("running_release", RELEASE_TICKS, RangedPairCuesA::runningRelease);
        cues.cue("running_release_stride", 1, RangedPairCuesA::runningReleaseStride);
        cues.cue("span_shot", SPAN_TICKS, RangedPairCuesA::spanShot);
        cues.cue("long_trowel", TROWEL_TICKS, RangedPairCuesA::longTrowel);
        cues.cue("watchtower", TOWER_TICKS, RangedPairCuesA::watchtower);
        cues.cue("watchtower_fold", FOLD_TICKS, RangedPairCuesA::watchtowerFold);
        cues.cue("felling_arrow", FELL_TICKS, RangedPairCuesA::fellingArrow);
    }

    /**
     * Slipped Guard: a tongue of floor dust kicked back off the feet where the slip began, and a thin fletching streak
     * that runs along the slip as the body moves, then fades. The sweep sound comes with the sidestep itself.
     */
    static void slippedGuard(CueKit k) {
        Vec3 slip = AgilityArt.flatUnit(k.vector("direction", k.heading()), new Vec3(0.0D, 0.0D, 1.0D));
        double reach = Math.max(0.5D, k.number("reach", 2.0D));
        Vec3 floor = k.groundAt(k.anchor());
        Vec3 feet = floor == null ? k.anchor() : floor;
        if (k.at(0)) {
            AgilityArt.kick(k, k.id("floor", null), feet, slip.multiply(-1.0D), 0.7D, 0.18D, 0.25D, SLIP_TICKS);
        }
        if (k.age() > SLIP_TICKS) {
            return;
        }
        double run = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
        Vec3 from = feet.add(0.0D, 0.35D, 0.0D);
        Vec3 to = from.add(slip.multiply(reach * run));
        double alpha = 0.5D * AgilityArt.fade(k.age(), 3, SLIP_TICKS);
        GearMeshes.strand(k, 0, GearMeshes.STRAND, RangedArt.FLETCHING, from, to, 0.05D, alpha, k.age() * 0.2D);
    }

    /**
     * Running Release: a fletching streak trailing back from the hand along the shot and a small ring of air pushed
     * out round it, with a short sweep whistle.
     */
    static void runningRelease(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.3D, 1.9D);
        }
        Vec3 along = GearMeshes.unit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
        double share = k.age() / (double) RELEASE_TICKS;
        double fade = 1.0D - share;
        Vec3 hand = k.anchor();
        GearMeshes.strand(k, 0, GearMeshes.STRAND, RangedArt.FLETCHING, hand, hand.subtract(along.multiply(1.2D * fade)),
                0.05D, 0.55D * fade, k.age() * 0.3D);
        double outer = 0.15D + 0.3D * share;
        RangedArt.ring(k, 1, hand.add(along.multiply(0.2D)), along, Math.max(0.0D, outer - 0.08D), outer,
                AgilityArt.AIR, RangedArt.FLETCHING, 0.35D * fade);
    }

    /** Running Release while drawing: faint leather dust kicked back off the heels while the archer runs on the ground. */
    static void runningReleaseStride(CueKit k) {
        Vec3 level = CueKit.flat(k.motion());
        if (!k.every(STRIDE_PERIOD) || level.length() < STRIDE_MIN_SPEED) {
            return;
        }
        Vec3 floor = k.groundAt(k.anchor());
        if (floor == null || k.anchor().y() - floor.y() > STRIDE_MAX_LIFT) {
            return;
        }
        Vec3 back = level.normalize().multiply(-1.0D);
        Vec3 heel = floor.add(back.multiply(0.25D)).add(0.0D, 0.05D, 0.0D);
        k.cone(k.dust(SkillMaterial.AGILITY_LEATHER, 0.5F), heel, back.add(0.0D, 0.6D, 0.0D), 25.0D, 2, 0.03D, 0.06D);
    }

    /**
     * Span Shot: a dashed fletching line along the span from the feet to the landing for a moment, then the blocks land
     * in order from the feet outward, each with a puff of its own crumbs and mortar dust and a soft place sound.
     */
    static void spanShot(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = k.vector("to", from);
        Vec3 run = to.subtract(from);
        int blocks = Math.max(1, k.integer("blocks", 1));
        int ticks = Math.max(1, k.integer("ticks", 1));
        Id block = k.id("block", STONE);
        if (k.age() < SPAN_LINE_TICKS) {
            double alpha = 0.6D * k.envelope(2, 6);
            for (int dash = 0; dash < SPAN_DASHES; dash++) {
                double start = dash / (double) SPAN_DASHES;
                double end = start + 0.5D / SPAN_DASHES;
                GearMeshes.strand(k, dash, GearMeshes.STRAND, RangedArt.FLETCHING, from.add(run.multiply(start)),
                        from.add(run.multiply(end)), 0.04D, alpha, 0.0D);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.arrow.hit", 0.6D, 1.1D);
        }
        int before = Math.min(blocks, k.age() * blocks / ticks);
        int now = Math.min(blocks, (k.age() + 1) * blocks / ticks);
        for (int laid = before; laid < now; laid++) {
            Vec3 at = from.add(run.multiply((laid + 1.0D) / blocks));
            k.scatter(k.block(block), at, 2, 0.25D, 0.04D);
            if (k.flag("stair") || laid % 2 == 0) {
                k.scatter(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.5F), at, 1, 0.2D, 0.02D);
            }
            if (laid % 2 == 0) {
                k.sound(Id.minecraft("block.stone.place"), at, 0.5D, 0.95D + 0.1D * (laid % 3) / 2.0D);
            }
        }
    }

    /**
     * Long Trowel: the struck face flashes a chalk Builder's Wand outline the size of the layer, mortar dust settles
     * off the new blocks, and a thin fletching line runs back from the face to the bow and fades.
     */
    static void longTrowel(CueKit k) {
        Vec3 normal = GearMeshes.unit(k.vector("normal", Vec3.UP), Vec3.UP);
        Vec3 face = k.anchor();
        Vec3 bow = k.vector("bow", face);
        int reach = Math.max(0, k.integer("reach", 1));
        int blocks = Math.max(1, k.integer("blocks", 1));
        Vec3 layer = face.add(normal.multiply(0.5D));
        TradeArt.blueprint(k, 0, layer.add(normal.multiply(0.51D)), normal, reach + 0.5D, k.envelope(2, 8),
                SkillMaterial.ARCHITECT_CHALK.packed());
        if (k.age() < 8) {
            GearMeshes.strand(k, 1, GearMeshes.STRAND, RangedArt.FLETCHING, face, bow, 0.03D, 0.45D * (1.0D - k.age() / 8.0D),
                    k.age() * 0.3D);
        }
        if (k.at(2)) {
            k.scatter(k.block(k.id("block", STONE)), layer, Math.min(8, 2 + blocks / 3), reach + 0.4D, 0.03D);
            k.disc(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.6F), layer, normal, reach + 0.5D, 6, 0.02D, 0.02D);
            k.sound("minecraft:block.stone.place", 0.8D, 1.0D);
        }
    }

    /**
     * Watchtower: each level thuds in under the rising archer with its own crumbs and a puff of chalk dust; the last
     * sends a chalk outline round the parapet, open on the gap side, as the ring drops in.
     */
    static void watchtower(CueKit k) {
        Id block = k.id("block", STONE);
        Vec3 top = k.anchor();
        if (!k.flag("parapet")) {
            if (k.at(0)) {
                k.scatter(k.block(block), top, 4, 0.35D, 0.05D);
                k.ring(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), top.add(0.0D, 0.05D, 0.0D), 0.55D, 6, 0.04D, 0.01D);
                k.sound("minecraft:block.stone.place", 0.8D, 0.9D);
            }
            return;
        }
        Vec3 gap = k.vector("gap", new Vec3(0.0D, 0.0D, 1.0D));
        TradeArt.blueprint(k, 0, top.add(0.0D, 1.01D, 0.0D), Vec3.UP, 1.5D, k.envelope(3, 6),
                SkillMaterial.ARCHITECT_CHALK.packed());
        if (k.at(0)) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if ((dx != 0 || dz != 0) && (dx != (int) gap.x() || dz != (int) gap.z())) {
                        k.scatter(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.6F), top.add(dx, 1.0D, dz), 1, 0.2D, 0.02D);
                    }
                }
            }
            k.sound("minecraft:block.deepslate_bricks.place", 0.9D, 0.9D);
        }
    }

    /** Watchtower folding: the block under the archer breaks away into its own crumbs with a break sound. */
    static void watchtowerFold(CueKit k) {
        if (k.at(0)) {
            k.scatter(k.block(k.id("block", STONE)), k.anchor(), 6, 0.4D, 0.04D);
            k.sound("minecraft:block.stone.break", 0.6D, 1.0D);
        }
        if (k.at(2)) {
            k.scatter(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.5F), k.at(0.0D, -0.5D, 0.0D), 2, 0.3D, 0.01D);
        }
    }

    /**
     * Felling Arrow: bark chips of the struck wood burst off the arrow, a thin trunk-coloured shiver climbs the trunk
     * while the log break sound steps up, and leaves rustle off the top.
     */
    static void fellingArrow(CueKit k) {
        Vec3 at = k.anchor();
        if (k.at(0)) {
            k.scatter(k.block(k.id("log", Id.minecraft("oak_log"))), at, 10, 0.3D, 0.12D);
            k.sound("minecraft:block.wood.break", 0.8D, 0.7D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.wood.break", 0.6D, 0.9D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.wood.break", 0.5D, 1.1D);
            k.sound("minecraft:block.azalea_leaves.break", 0.6D, 1.0D);
        }
        double climb = Math.min(1.0D, (k.age() + 1.0D) / 8.0D);
        double fade = 1.0D - (k.age() / (double) FELL_TICKS);
        double shiver = Math.sin(k.age() * 2.1D) * 0.06D * fade;
        Vec3 top = at.add(shiver, 6.0D * climb, 0.0D);
        GearMeshes.strand(k, 0, GearMeshes.STRAND, FELL_BARK, at.add(0.0D, -0.4D, 0.0D), top, 0.12D, 0.4D * fade, k.age() * 0.25D);
    }
}
