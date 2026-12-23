package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Agility: crumbs and husks shed behind a meal eaten on the run, a pale wind
 * trail with seed fluff while drifting, and leaves that peel, splay and spray where a canopy latches, catches and
 * springs.
 */
final class HerbalismPairCuesC {
    private static final int STREAK_KNOTS = 7;
    private static final int TRAIL_TICKS = 8;
    private static final int HUSKS = 2;
    /** Past the {@link CueKit#NEAR_CAMERA} blocks round the eye in which first person draws nothing. */
    private static final double OWN_TRAIL_START = 1.8D;
    private static final int LEAVES = 4;
    private static final int PHASE_LAND = 1;
    private static final int PHASE_SPRING = 2;

    private HerbalismPairCuesC() {
    }

    static void register(CueSet cues) {
        cues.cue("trail_mix", TRAIL_TICKS + 2, HerbalismPairCuesC::trailMix);
        cues.timed("thistledown", 60, HerbalismPairCuesC::thistledown);
        cues.cue("canopy_spring", 10, HerbalismPairCuesC::canopySpring);
    }

    /**
     * A meal bitten on the run: crumbs of the food shed from the hand, two seed husks tumble to the ground behind the
     * heels, and the pale wind streak behind the body carries on unbroken.
     */
    static void trailMix(CueKit k) {
        Vec3 back = behind(k.vector("direction", k.heading()));
        Vec3 feet = k.anchor();
        Vec3 hand = k.handPoint(true);
        double alpha = Looks.strength(k, 1, 5) * k.firstPersonFade(feet.add(0.0D, 1.0D, 0.0D));
        streak(k, 0, feet.add(back.multiply(0.3D)).add(0.0D, 1.0D, 0.0D), back, 1.4D, alpha);
        for (int husk = 0; husk < HUSKS; husk++) {
            double t = Math.min(1.0D, (k.age() + 1.0D) / TRAIL_TICKS);
            double spread = husk == 0 ? 0.18D : -0.18D;
            Vec3 across = CueKit.side(back);
            Vec3 at = feet.add(back.multiply(0.4D + 0.5D * t)).add(across.multiply(spread))
                    .add(0.0D, 0.9D * (1.0D - Shells.ease(t)) + 0.05D, 0.0D);
            Vec3 axis = Vec3.UP.add(back.multiply(0.6D)).add(across.multiply(spread * 3.0D)).normalize();
            k.mesh(1 + husk, HerbalismArt.leaf(at, axis, across, 0.12D, SkillMaterial.HERBALISM_POLLEN.packed(), alpha));
        }
        if (k.at(0)) {
            k.scatter(k.item(k.id("food", Id.minecraft("bread"))), hand, 4, 0.06D, 0.04D);
            k.sound("minecraft:entity.generic.eat", 0.6D, 1.4D);
        }
        if (k.at(2)) {
            k.point(k.brush("adapt:leaf_fall").tint(SkillMaterial.HERBALISM_LEAF), feet.add(back.multiply(0.5D)).add(0.0D, 0.3D, 0.0D),
                    back.multiply(0.03D));
        }
    }

    /** Drifting: a long pale wind streak trails the body and seed fluff peels off it every few ticks. */
    static void thistledown(CueKit k) {
        Vec3 back = behind(k.motion());
        Vec3 body = k.anchor().add(0.0D, 1.0D, 0.0D);
        int ticks = Math.max(1, k.integer("ticks", 60));
        double fade = Math.min(1.0D, (k.age() + 1.0D) / 4.0D) * Math.min(1.0D, (ticks - k.age()) / 6.0D);
        boolean own = k.firstPersonActor();
        double alpha = 0.6D * Math.max(0.0D, fade);
        streak(k, 0, body.add(back.multiply(own ? OWN_TRAIL_START : 0.35D)), back, own ? 3.2D : 2.2D, alpha);
        Vec3 crown = body.add(0.0D, 0.95D, 0.0D);
        for (int seed = 0; !own && seed < 3; seed++) {
            double angle = seed * Math.PI * 2.0D / 3.0D + k.age() * 0.15D;
            Vec3 tilt = new Vec3(Math.cos(angle) * 0.4D, 1.0D, Math.sin(angle) * 0.4D).normalize();
            k.mesh(1 + seed, HerbalismArt.leaf(crown.add(back.multiply(0.2D)), tilt, CueKit.side(tilt), 0.14D,
                    SkillMaterial.AGILITY_AIR.packed(), alpha));
        }
        if (k.every(3)) {
            k.point(k.brush("adapt:pollen", "minecraft:white_ash").tint(SkillMaterial.AGILITY_AIR),
                    body.add(back.multiply(own ? OWN_TRAIL_START : 0.6D)).add(k.random().nextGaussian() * 0.15D, 0.2D, k.random().nextGaussian() * 0.15D),
                    back.multiply(0.02D).add(0.0D, 0.01D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.cherry_leaves.step", 0.6D, 1.2D);
        }
    }

    /**
     * A canopy at work. Latch: leaves peel off the touched face and fall. Land: leaves splay flat round the feet with a
     * leather-brown dust kick. Spring: leaves spray up from the feet inside an opening ring of pale air.
     */
    static void canopySpring(CueKit k) {
        int phase = k.integer("phase", 0);
        Id block = k.id("block", Id.minecraft("oak_leaves"));
        Vec3 at = k.anchor();
        double alpha = Looks.strength(k, 1, 5) * k.firstPersonFade(at);
        double t = Shells.ease((k.age() + 1.0D) / 8.0D);
        for (int leaf = 0; leaf < LEAVES; leaf++) {
            double angle = leaf * Math.PI * 0.5D + 0.4D;
            Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 base;
            Vec3 axis;
            if (phase == PHASE_LAND) {
                Vec3 ground = k.groundAt(at);
                base = (ground == null ? at : ground).add(out.multiply(0.2D + 0.35D * t)).add(0.0D, 0.02D, 0.0D);
                axis = out.add(0.0D, 0.15D * (1.0D - t), 0.0D).normalize();
            } else if (phase == PHASE_SPRING) {
                base = at.add(out.multiply(0.15D + 0.3D * t)).add(0.0D, 0.1D + 1.2D * t - 0.6D * t * t, 0.0D);
                axis = out.add(0.0D, 1.0D, 0.0D).normalize();
            } else {
                base = at.add(out.multiply(0.55D)).add(0.0D, 0.3D - 0.9D * t * t, 0.0D);
                axis = new Vec3(out.x() * 0.4D, -1.0D, out.z() * 0.4D).normalize();
            }
            k.mesh(leaf, HerbalismArt.leaf(base, axis, CueKit.side(out), 0.16D, SkillMaterial.HERBALISM_LEAF.packed(), alpha));
        }
        if (phase == PHASE_SPRING) {
            k.mesh(LEAVES, WorldMeshes.band(MeshArt.BAND, at.add(0.0D, 0.05D, 0.0D), 0.3D + 0.6D * t, -0.03D, 0.03D)
                    .axis(Vec3.UP).tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.6D * alpha * (1.0D - t)));
        }
        if (k.at(0)) {
            k.scatter(k.block(block), at, 3, 0.25D, 0.03D);
            if (phase == PHASE_LAND) {
                k.scatter(k.dust(SkillMaterial.AGILITY_LEATHER, 0.8F), at.add(0.0D, 0.05D, 0.0D), 3, 0.3D, 0.03D);
            }
            k.sound(phase == PHASE_LAND ? "minecraft:block.hay_block.fall" : phase == PHASE_SPRING
                    ? "minecraft:block.grass.step" : "minecraft:block.azalea_leaves.step", 0.5D, phase == PHASE_SPRING ? 1.3D : 1.0D);
        }
    }

    /** A thin pale air streak from {@code start} trailing back along {@code back}. */
    private static void streak(CueKit k, int slot, Vec3 start, Vec3 back, double length, double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        Vec3[] knots = new Vec3[STREAK_KNOTS];
        double[] widths = new double[STREAK_KNOTS];
        for (int i = 0; i < STREAK_KNOTS; i++) {
            double t = i / (STREAK_KNOTS - 1.0D);
            knots[i] = back.multiply(t * length).add(0.0D, -0.15D * t, 0.0D);
            widths[i] = 0.05D * (1.0D - t) + 0.005D;
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, start, knots, widths).tint(SkillMaterial.AGILITY_AIR.packed()).alpha(alpha));
    }

    /** The flat unit vector opposite {@code heading}, or north-facing back when there is none. */
    private static Vec3 behind(Vec3 heading) {
        Vec3 flat = CueKit.flat(heading);
        return flat.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, -1.0D) : flat.normalize().multiply(-1.0D);
    }
}
