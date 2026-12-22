package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Golemancy: Rally Charge's copper line and slam, Iron Exchange's swap and Iron Stampede's strike. */
final class AgilityPairCuesGolemancy {
    static final int CHARGE_TICKS = 12;
    static final int SLAM_TICKS = 14;
    static final int EXCHANGE_TICKS = 12;
    static final int STAMPEDE_TICKS = 8;
    private static final int ARC_POINTS = 6;
    private static final double ARC_RISE = 0.6D;

    private AgilityPairCuesGolemancy() {
    }

    static void register(CueSet cues) {
        cues.cue("rally_charge", CHARGE_TICKS, AgilityPairCuesGolemancy::rallyCharge);
        cues.cue("rally_slam", SLAM_TICKS, AgilityPairCuesGolemancy::rallySlam);
        cues.cue("iron_exchange", EXCHANGE_TICKS, AgilityPairCuesGolemancy::ironExchange);
        cues.cue("iron_stampede", STAMPEDE_TICKS, AgilityPairCuesGolemancy::ironStampede);
    }

    /** A copper line arcs from the golem's chest to the mark, an iron core inside it, and an iron ring marks the take-off. */
    static void rallyCharge(CueKit k) {
        Vec3 span = new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        double height = Math.max(1.0D, k.number("height", 2.7D));
        Vec3 chest = k.at(0.0D, height * 0.6D, 0.0D);
        double reach = Shells.ease(Math.min(1.0D, (k.age() + 1) / 4.0D));
        double fade = k.envelope(2, 6);
        Vec3[] arc = new Vec3[ARC_POINTS];
        for (int i = 0; i < ARC_POINTS; i++) {
            double along = reach * i / (ARC_POINTS - 1.0D);
            arc[i] = span.multiply(along).add(0.0D, ARC_RISE * Math.sin(Math.PI * along), 0.0D);
        }
        k.mesh(0, WorldMeshes.ribbon(AgilityArt.SOLID, chest, arc, widths(0.07D)).tint(SkillMaterial.GOLEMANCY_COPPER.packed())
                .alpha(0.8D * fade));
        k.mesh(1, WorldMeshes.ribbon(AgilityArt.SOLID, chest, arc, widths(0.025D)).tint(SkillMaterial.GOLEMANCY_IRON.packed())
                .alpha(fade));
        MotionArt.halo(k, 2, k.ground(), Vec3.UP, height * 0.4D * (1.0D + MotionArt.through(k, 0, CHARGE_TICKS)),
                MotionArt.strength(k, 0, CHARGE_TICKS, 0.6D) * 0.7D, SkillMaterial.GOLEMANCY_IRON.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.attack", 0.7D, 0.8D);
            k.sound("minecraft:block.chain.place", 0.5D, 1.4D);
        }
    }

    /** The landing: ground cracks in iron grey, a copper ring runs out to the slam radius and an impact flash pops. */
    static void rallySlam(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 2.0D));
        Vec3 ground = k.ground();
        MotionArt.crack(k, 0, ground, radius, 0, SLAM_TICKS, SkillMaterial.GOLEMANCY_IRON.packed());
        MotionArt.gust(k, 1, ground, radius * 0.3D, radius, 0, SLAM_TICKS, SkillMaterial.GOLEMANCY_COPPER.packed());
        if (k.flag("hit")) {
            MotionArt.impact(k, 2, ground.add(0.0D, 0.3D, 0.0D), radius * 0.8D, 0, 6, SkillMaterial.GOLEMANCY_COPPER.packed());
        }
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.5D, 1.5D);
        }
    }

    /**
     * A ring closes on the spot where something just stood. The golem's end is copper, the runner's end iron grey, and
     * a flash and a clang mark where each arrives.
     */
    static void ironExchange(CueKit k) {
        boolean arrival = k.flag("arrival");
        double height = Math.max(0.5D, k.number("height", 1.8D));
        int tint = (arrival ? SkillMaterial.GOLEMANCY_COPPER : SkillMaterial.GOLEMANCY_IRON).packed();
        Vec3 chest = k.at(0.0D, height * 0.5D, 0.0D);
        double through = MotionArt.through(k, 0, EXCHANGE_TICKS);
        double strength = MotionArt.strength(k, 0, EXCHANGE_TICKS, 0.6D);
        MotionArt.halo(k, 0, chest, Vec3.UP, height * 0.55D * (1.0D - 0.5D * through), strength * 0.8D, tint);
        MotionArt.halo(k, 1, k.ground(), Vec3.UP, height * 0.5D * (0.4D + through), strength * 0.6D, tint);
        MotionArt.impact(k, 2, chest, height * 0.6D, 0, 6, tint);
        if (k.at(0)) {
            k.sound(arrival ? "minecraft:block.anvil.land" : "minecraft:entity.iron_golem.step", arrival ? 0.4D : 0.8D,
                    arrival ? 1.7D : 0.7D);
        }
    }

    /** A passing strike throws an iron lance along the knock with a flash on the creature; a footfall kicks a small crack. */
    static void ironStampede(CueKit k) {
        if (k.flag("strike")) {
            Vec3 push = AgilityArt.flatUnit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), k.heading());
            Vec3 chest = k.at(0.0D, Math.max(0.5D, k.number("height", 1.8D)) * 0.55D, 0.0D);
            MotionArt.thrust(k, 0, chest, chest.add(push.multiply(1.4D)), 0.05D, 0, STAMPEDE_TICKS,
                    SkillMaterial.GOLEMANCY_IRON.packed());
            MotionArt.impact(k, 1, chest, 0.7D, 0, 5, SkillMaterial.GOLEMANCY_COPPER.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.iron_golem.attack", 0.6D, 1.1D);
            }
            return;
        }
        MotionArt.crack(k, 0, k.ground(), Math.max(1.0D, k.number("height", 2.7D)) * 0.3D, 0, STAMPEDE_TICKS,
                SkillMaterial.GOLEMANCY_IRON.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.step", 0.5D, 1.2D);
        }
    }

    private static double[] widths(double peak) {
        double[] widths = new double[ARC_POINTS];
        for (int i = 0; i < ARC_POINTS; i++) {
            widths[i] = i == 0 || i == ARC_POINTS - 1 ? 0.001D : peak;
        }
        return widths;
    }
}
