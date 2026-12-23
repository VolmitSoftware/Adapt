package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Kinetics: a vine that lashes out and reels a creature in, reeds and an air
 * ring where a charge throws a creature aside, and the coil of absorbed force at the waist that unwinds into a hit.
 */
final class HerbalismPairCuesB {
    private static final int VINE_KNOTS = 9;
    private static final int RING_POINTS = 13;
    private static final int LASH_TICKS = 3;
    private static final int UNCOIL_TICKS = 4;

    private HerbalismPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.cue("vine_lash", 16, HerbalismPairCuesB::vineLash);
        cues.cue("bulrush", 10, HerbalismPairCuesB::bulrush);
        cues.cue("coiled_gut", 10, HerbalismPairCuesB::coiledGut);
        cues.cue("coiled_gut_store", 20, HerbalismPairCuesB::coiledGutStore);
    }

    /**
     * A vine shoots from the main hand to the creature, wraps it and reels back to the stop point in front of the
     * player; a raised shield throws it straight back to the hand.
     */
    static void vineLash(CueKit k) {
        Vec3 hand = k.handPoint(true);
        Vec3 caught = k.anchor().add(k.vector("reach", new Vec3(0.0D, 0.6D, 4.0D)));
        Vec3 stop = k.anchor().add(k.vector("stop", new Vec3(0.0D, 0.6D, 1.5D)));
        int pull = Math.max(1, k.integer("pull", 8));
        boolean blocked = k.flag("blocked");
        double shoot = Shells.ease((k.age() + 1.0D) / LASH_TICKS);
        double reel = Shells.ease((k.age() - LASH_TICKS) / (double) pull);
        Vec3 home = blocked ? hand : stop;
        Vec3 tip = lerp(hand, caught, shoot);
        tip = lerp(tip, home, reel);
        double alpha = Looks.strength(k, 1, 4) * Math.max(0.0D, Math.min(k.firstPersonFade(tip),
                k.firstPersonFade(lerp(hand, tip, 0.5D))));
        if (alpha <= 0.0D || tip.subtract(hand).lengthSquared() < 1.0E-4D) {
            return;
        }
        Vec3 along = tip.subtract(hand);
        Vec3 side = CueKit.side(along.normalize());
        Vec3 up = side.cross(along.normalize()).normalize();
        Vec3[] knots = new Vec3[VINE_KNOTS];
        double[] widths = new double[VINE_KNOTS];
        double sag = 0.18D * (1.0D - shoot) + 0.08D * reel;
        for (int i = 0; i < VINE_KNOTS; i++) {
            double t = i / (VINE_KNOTS - 1.0D);
            double twist = t * Math.PI * 4.0D + k.age() * 0.6D;
            Vec3 bend = side.multiply(Math.sin(Math.PI * t) * sag).add(up.multiply(Math.sin(twist) * 0.03D * reel));
            knots[i] = along.multiply(t).add(bend);
            widths[i] = 0.05D - 0.03D * t;
        }
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, hand, knots, widths).tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(alpha));
        for (int leaf = 0; leaf < 2; leaf++) {
            double t = leaf == 0 ? 0.45D : 0.75D;
            Vec3 base = hand.add(knots[(int) Math.round(t * (VINE_KNOTS - 1))]);
            Vec3 axis = up.multiply(leaf == 0 ? 1.0D : -1.0D).add(along.normalize().multiply(0.4D)).normalize();
            k.mesh(1 + leaf, HerbalismArt.leaf(base, axis, along.normalize(), 0.12D * shoot,
                    SkillMaterial.HERBALISM_LEAF.packed(), alpha));
        }
        if (k.age() >= LASH_TICKS && !blocked) {
            double wrap = 1.0D - Shells.ease((k.age() - LASH_TICKS) / 5.0D);
            if (wrap > 0.0D) {
                k.mesh(3, WorldMeshes.band(MeshArt.BAND, tip, 0.25D + 0.3D * (1.0D - wrap), -0.03D, 0.03D).axis(along.normalize())
                        .tint(SkillMaterial.KINETICS_AIR.packed()).alpha(0.6D * wrap * alpha));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.big_dripleaf.tilt_down", 0.8D, 1.1D);
        }
        if (k.at(LASH_TICKS)) {
            k.point(k.brush("adapt:leaf_fall").tint(SkillMaterial.HERBALISM_LEAF), tip, along.normalize().multiply(-0.03D));
            k.sound(blocked ? "minecraft:item.shield.block" : "minecraft:block.azalea_leaves.step", 0.4D, blocked ? 1.2D : 0.9D);
        }
    }

    /**
     * A charge throws a creature aside: an air ring with an orange edge opens round it along the shove, and reeds
     * spring from the ground where it stood.
     */
    static void bulrush(CueKit k) {
        Vec3 push = CueKit.flat(k.vector("direction", k.heading()));
        Vec3 aside = push.lengthSquared() < 1.0E-6D ? new Vec3(1.0D, 0.0D, 0.0D) : push.normalize();
        Vec3 contact = k.anchor();
        double open = Shells.ease((k.age() + 1.0D) / 5.0D);
        double alpha = Looks.strength(k, 1, 5) * k.firstPersonFade(contact);
        Vec3 ring = contact.add(aside.multiply(0.15D + 0.35D * open));
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, ring, 0.25D + 0.45D * open, -0.04D, 0.04D).axis(aside)
                .tint(SkillMaterial.KINETICS_AIR.packed()).alpha(0.7D * alpha));
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, ring, 0.3D + 0.5D * open, -0.015D, 0.015D).axis(aside)
                .tint(SkillMaterial.KINETICS_IMPACT.packed()).alpha(0.6D * alpha));
        Vec3 ground = k.groundAt(contact);
        Vec3 floor = ground == null ? contact.add(0.0D, -0.6D, 0.0D) : ground;
        Vec3 across = CueKit.side(aside);
        double rise = Shells.ease((k.age() + 1.0D) / 3.0D) - 0.4D * Shells.ease((k.age() - 5.0D) / 4.0D);
        for (int reed = 0; reed < 3; reed++) {
            double offset = (reed - 1.0D) * 0.18D;
            Vec3 base = floor.add(across.multiply(offset)).subtract(aside.multiply(0.2D));
            Vec3 axis = Vec3.UP.add(aside.multiply(0.35D + 0.15D * reed)).normalize();
            k.mesh(2 + reed, HerbalismArt.leaf(base, axis, across, 0.3D * Math.max(0.0D, rise),
                    SkillMaterial.HERBALISM_LEAF.packed(), alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.knockback", 0.6D, 0.7D);
        }
    }

    /** Stored force unwinds: a vine coil round the strike line closes onto the contact and an orange ring bursts there. */
    static void coiledGut(CueKit k) {
        Vec3 direction = CueKit.flat(k.vector("direction", k.heading()));
        Vec3 into = direction.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : direction.normalize();
        double strength = Math.max(0.2D, Math.min(1.0D, k.number("strength", 0.5D)));
        boolean mace = k.flag("mace");
        Vec3 contact = k.anchor();
        double unwind = Shells.ease((k.age() + 1.0D) / UNCOIL_TICKS);
        double alpha = Looks.strength(k, 1, 5) * k.firstPersonFade(contact);
        Vec3 start = contact.subtract(into.multiply(0.9D * (1.0D - unwind) + 0.1D));
        Vec3 side = CueKit.side(into);
        Vec3 up = side.cross(into).normalize();
        Vec3[] knots = new Vec3[VINE_KNOTS + 4];
        double[] widths = new double[knots.length];
        double radius = 0.22D * (1.0D - unwind) + 0.02D;
        double turns = 2.5D * (1.0D - 0.6D * unwind);
        for (int i = 0; i < knots.length; i++) {
            double t = i / (knots.length - 1.0D);
            double angle = t * turns * Math.PI * 2.0D;
            knots[i] = contact.subtract(start).multiply(t)
                    .add(side.multiply(Math.cos(angle) * radius)).add(up.multiply(Math.sin(angle) * radius));
            widths[i] = 0.035D + 0.02D * strength;
        }
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, start, knots, widths).tint(SkillMaterial.HERBALISM_LEAF.packed())
                .alpha(alpha * (1.0D - 0.5D * unwind)));
        if (k.age() >= UNCOIL_TICKS - 1) {
            double burst = Shells.ease((k.age() - UNCOIL_TICKS + 2.0D) / 4.0D);
            k.mesh(1, WorldMeshes.band(MeshArt.BAND, contact, (0.25D + 0.55D * strength) * burst, -0.05D, 0.05D).axis(into)
                    .tint(SkillMaterial.KINETICS_IMPACT.packed()).alpha(0.75D * alpha * (1.0D - 0.5D * burst)));
        }
        if (k.at(UNCOIL_TICKS - 1)) {
            k.sound(mace ? "minecraft:item.mace.smash_ground_heavy" : "minecraft:item.trident.hit", 0.9D, mace ? 0.9D : 0.8D);
            k.point(k.brush("adapt:leaf_fall").tint(SkillMaterial.HERBALISM_LEAF), contact, into.multiply(0.05D));
        }
        if (k.at(UNCOIL_TICKS)) {
            k.sound("minecraft:block.roots.break", 0.4D, 0.8D);
        }
    }

    /** A vine coil round the waist that winds tighter and higher as force is stored, fainter in the owner's first person. */
    static void coiledGutStore(CueKit k) {
        double fill = Math.max(0.0D, Math.min(1.0D, k.number("fill", 0.3D)));
        Vec3 waist = k.anchor().add(0.0D, 0.85D, 0.0D);
        double alpha = (k.firstPersonActor() ? 0.5D : 0.85D) * Math.min(1.0D, (k.age() + 1.0D) / 6.0D) * k.firstPersonFade(waist);
        if (alpha <= 0.0D) {
            return;
        }
        double turns = 0.6D + 1.4D * fill;
        double height = 0.06D + 0.3D * fill;
        double spin = k.age() * 0.12D;
        Vec3[] knots = new Vec3[RING_POINTS + 8];
        double[] widths = new double[knots.length];
        for (int i = 0; i < knots.length; i++) {
            double t = i / (knots.length - 1.0D);
            double angle = spin + t * turns * Math.PI * 2.0D;
            knots[i] = new Vec3(Math.cos(angle) * 0.42D, (t - 0.5D) * height, Math.sin(angle) * 0.42D);
            widths[i] = 0.035D + 0.04D * fill * Math.sin(Math.PI * t);
        }
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, waist, knots, widths).tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(alpha));
    }

    private static Vec3 lerp(Vec3 from, Vec3 to, double t) {
        return from.add(to.subtract(from).multiply(t));
    }
}
