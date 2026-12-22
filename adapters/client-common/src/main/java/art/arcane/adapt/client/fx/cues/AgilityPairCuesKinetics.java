package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Kinetics: Hopscotch's bounce and Homing Comet's bent tail. */
final class AgilityPairCuesKinetics {
    static final int HOP_TICKS = 12;
    static final int COMET_TICKS = 16;
    private static final int TAIL_POINTS = 7;
    private static final double TAIL_BEND = 0.9D;
    private static final double TAIL_REACH_TICKS = 5.0D;

    private AgilityPairCuesKinetics() {
    }

    static void register(CueSet cues) {
        cues.cue("hopscotch", HOP_TICKS, AgilityPairCuesKinetics::hopscotch);
        cues.cue("homing_comet", COMET_TICKS, AgilityPairCuesKinetics::homingComet);
    }

    /**
     * The contact: a ring of dust runs out from the creature in Kinetics' impact orange with a flash in it, and the
     * runner's trail kinks upward and back in Agility's air like a ricochet.
     */
    static void hopscotch(CueKit k) {
        Vec3 out = AgilityArt.flatUnit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), k.heading());
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        MotionArt.gust(k, 0, k.ground(), 0.3D, 1.8D, 0, HOP_TICKS, SkillMaterial.KINETICS_IMPACT.packed());
        MotionArt.impact(k, 1, chest, 1.0D, 0, 6, SkillMaterial.KINETICS_IMPACT.packed());
        Vec3 kink = chest.add(out.multiply(-0.5D)).add(0.0D, 0.7D, 0.0D);
        MotionArt.thrust(k, 2, chest.add(out.multiply(-0.2D)), kink.add(out.multiply(-0.9D)).add(0.0D, 0.6D, 0.0D), 0.05D, 0,
                HOP_TICKS, SkillMaterial.AGILITY_AIR.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.wind_charge.wind_burst", 0.6D, 1.3D);
            k.sound("minecraft:entity.player.attack.knockback", 0.7D, 0.8D);
        }
    }

    /**
     * The lock: a thin tail in Agility's air leaves the diver and bends onto the target, and a ring in Kinetics'
     * impact orange marks the ground under it.
     */
    static void homingComet(CueKit k) {
        Vec3 span = new Vec3(k.number("dx", 0.0D), k.number("dy", -4.0D), k.number("dz", 0.0D));
        Vec3 side = CueKit.side(span.lengthSquared() <= 1.0E-4D ? k.heading() : span.withY(0.0D));
        double reach = Shells.ease(Math.min(1.0D, (k.age() + 1) / TAIL_REACH_TICKS));
        double fade = k.envelope(2, 8);
        Vec3[] tail = new Vec3[TAIL_POINTS];
        double[] widths = new double[TAIL_POINTS];
        for (int i = 0; i < TAIL_POINTS; i++) {
            double along = reach * i / (TAIL_POINTS - 1.0D);
            tail[i] = span.multiply(along).add(side.multiply(TAIL_BEND * Math.sin(Math.PI * along) * (1.0D - along)));
            widths[i] = i == 0 || i == TAIL_POINTS - 1 ? 0.001D : 0.04D;
        }
        k.mesh(0, WorldMeshes.ribbon(AgilityArt.SOLID, k.at(0.0D, 0.0D, 0.0D), tail, widths)
                .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(fade));
        Vec3 mark = k.at(span.x(), span.y(), span.z());
        MotionArt.halo(k, 1, mark, Vec3.UP, 0.8D + 0.4D * MotionArt.through(k, 0, COMET_TICKS),
                MotionArt.strength(k, 0, COMET_TICKS, 0.5D) * 0.8D, SkillMaterial.KINETICS_IMPACT.packed());
        if (k.at(0)) {
            k.sound("minecraft:item.trident.riptide_1", 0.4D, 1.6D);
        }
    }
}
