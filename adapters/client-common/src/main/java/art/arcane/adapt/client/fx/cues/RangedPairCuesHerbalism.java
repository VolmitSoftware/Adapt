package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Ranged's cues for the abilities of the Herbalism pair. */
final class RangedPairCuesHerbalism {
    private static final int WITHER_TICKS = 14;
    private static final int POULTICE_TICKS = 20;
    private static final int SEED_TICKS = 26;
    private static final int PHASE_ARM = 0;
    private static final int PHASE_WITHER = 2;
    private static final int POULTICE_LEAVES = 6;
    private static final int MAX_RING_LEAVES = 12;
    private static final double LEAF_GRAVITY = 0.02D;
    private static final double LEAF_SIZE = 0.14D;
    private static final int LEAF = SkillMaterial.HERBALISM_LEAF.packed();

    private RangedPairCuesHerbalism() {
    }

    static void register(CueSet cues) {
        cues.cue("bramble_wither", WITHER_TICKS, RangedPairCuesHerbalism::brambleWither);
        cues.cue("poultice_shot", POULTICE_TICKS, RangedPairCuesHerbalism::poulticeShot);
        cues.cue("thorn_seed", SEED_TICKS, RangedPairCuesHerbalism::thornSeed);
    }

    /** Bramble Arrow's bush giving way: a few dry leaves drop from where it stood with a rustle. */
    static void brambleWither(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.sweet_berry_bush.break", 0.6D, 0.9D);
        }
        double floorY = k.ground().y();
        double fade = RangedArt.clamp((WITHER_TICKS - k.age()) / 6.0D);
        for (int leaf = 0; leaf < 3; leaf++) {
            Vec3 out = CueKit.turn(new Vec3(0.05D, 0.04D, 0.0D), leaf * 120.0D + 20.0D);
            Vec3 at = RangedArt.tossed(k.anchor(), out, LEAF_GRAVITY, floorY + 0.01D, k.age());
            k.mesh(leaf, RangedArt.square(RangedArt.LEAVES, at, at.y() <= floorY + 0.011D ? Vec3.UP : CueKit.flat(out).add(Vec3.UP), LEAF_SIZE)
                    .tint(LEAF).alpha(0.8D * fade));
        }
    }

    /**
     * Poultice Shot: the arrow pops into a ring of green leaves that rises round the healed creature's legs, spreading
     * as it goes, with the eating sound at the target. The number of leaves follows the health given.
     */
    static void poulticeShot(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.8D, 1.1D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.azalea_leaves.place", 0.5D, 1.4D);
        }
        double height = Math.max(0.6D, k.number("height", 1.8D));
        int leaves = Math.min(MAX_RING_LEAVES, POULTICE_LEAVES + (int) Math.round(k.number("healed", 0.0D) / 4.0D));
        double fade = RangedArt.clamp((POULTICE_TICKS - k.age()) / 8.0D);
        double rise = Math.min(1.0D, (k.age() + 1.0D) / (double) POULTICE_TICKS);
        double radius = 0.45D + 0.25D * rise;
        for (int leaf = 0; leaf < leaves; leaf++) {
            double turn = leaf * (360.0D / leaves) + k.age() * 9.0D;
            Vec3 out = CueKit.turn(new Vec3(radius, 0.0D, 0.0D), turn);
            Vec3 at = k.anchor().add(out.x(), 0.1D + (height * 0.7D) * rise * (0.6D + 0.4D * (leaf % 3) / 2.0D), out.z());
            k.mesh(leaf, RangedArt.square(RangedArt.LEAVES, at, CueKit.flat(out).add(Vec3.UP), LEAF_SIZE)
                    .tint(LEAF).alpha(0.9D * fade));
        }
    }

    /**
     * Thorn Seed. Arming: a few seeds glint at the bow with the bone meal sound. Growing: a leaf-green ring rolls out
     * over the ground from the landing, one block per ripple step, with leaves thrown up at its edge and the berry bush
     * place sound. Withering: the leaves drop with a dry rustle.
     */
    static void thornSeed(CueKit k) {
        int phase = k.integer("phase", 1);
        if (phase == PHASE_ARM) {
            if (k.at(0)) {
                k.sound("minecraft:item.bone_meal.use", 0.5D, 1.5D);
                k.scatter(k.dust(SkillMaterial.HERBALISM_LEAF, 0.5F), k.anchor(), 4, 0.2D, 0.01D);
            }
            return;
        }
        int size = Math.max(1, k.integer("size", 5));
        double reach = size * 0.5D;
        Vec3 ground = k.ground();
        if (phase == PHASE_WITHER) {
            if (k.at(0)) {
                k.sound("minecraft:block.sweet_berry_bush.break", 0.7D, 0.8D);
            }
            double fade = RangedArt.clamp((SEED_TICKS - k.age()) / 8.0D);
            for (int leaf = 0; leaf < MAX_RING_LEAVES; leaf++) {
                Vec3 out = CueKit.turn(new Vec3(reach * (0.3D + 0.5D * (leaf % 3) / 2.0D), 0.0D, 0.0D), leaf * 30.0D);
                Vec3 from = ground.add(out.x(), 0.5D, out.z());
                Vec3 at = RangedArt.tossed(from, new Vec3(0.0D, 0.0D, 0.0D), LEAF_GRAVITY, ground.y() + 0.01D, k.age());
                k.mesh(leaf, RangedArt.square(RangedArt.LEAVES, at, Vec3.UP, LEAF_SIZE).tint(LEAF).alpha(0.8D * fade));
            }
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:block.sweet_berry_bush.place", 0.8D, 0.9D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.grass.place", 0.6D, 1.1D);
        }
        int ripple = Math.max(1, k.integer("ripple", 2));
        double edge = Math.min(reach, 0.5D + (double) k.age() / ripple);
        double fade = RangedArt.clamp((SEED_TICKS - k.age()) / 8.0D);
        RangedArt.ring(k, 0, ground, Vec3.UP, Math.max(0.0D, edge - 0.6D), edge, LEAF, SkillMaterial.HERBALISM_ROOT.packed(), 0.5D * fade);
        for (int leaf = 0; leaf < MAX_RING_LEAVES; leaf++) {
            Vec3 out = CueKit.turn(new Vec3(edge, 0.0D, 0.0D), leaf * 30.0D);
            double lift = 0.5D * Math.sin(Math.PI * RangedArt.clamp(k.age() / 10.0D));
            k.mesh(2 + leaf, RangedArt.square(RangedArt.LEAVES, ground.add(out.x(), 0.1D + lift, out.z()), CueKit.flat(out).add(Vec3.UP),
                    LEAF_SIZE).tint(LEAF).alpha(0.9D * fade));
        }
    }
}
