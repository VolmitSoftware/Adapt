package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Brewing: Running Dose's steam, Carried Venom's mist and Apex Volley's falling bottles. */
final class AgilityPairCuesF {
    static final int DOSE_TICKS = 20;
    static final int VENOM_TICKS = 10;
    static final int VOLLEY_TICKS = 16;
    static final int VOLLEY_GAP = 2;
    private static final int THROW_TICKS = 6;
    private static final int BURST_TICKS = 8;

    private AgilityPairCuesF() {
    }

    static void register(CueSet cues) {
        cues.cue("running_dose", DOSE_TICKS, AgilityPairCuesF::runningDose);
        cues.cue("carried_venom", VENOM_TICKS, AgilityPairCuesF::carriedVenom);
        cues.cue("apex_volley", VOLLEY_TICKS, AgilityPairCuesF::apexVolley);
    }

    /** Steam streams back off both shoulders and a wind streak runs along the ground while the potion time is held. */
    static void runningDose(CueKit k) {
        Vec3 back = AgilityArt.flatUnit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), k.heading().multiply(-1.0D))
                .multiply(-1.0D);
        Vec3 side = CueKit.side(back);
        double fade = k.envelope(3, 6) * (0.6D + 0.1D * Math.min(4, Math.max(1, k.integer("held", 1))));
        for (int i = 0; i < 2; i++) {
            double lift = (k.age() + 1.0D) / DOSE_TICKS;
            Vec3 shoulder = k.at(0.0D, 1.35D, 0.0D).add(side.multiply(i == 0 ? 0.3D : -0.3D));
            Vec3[] steam = {Vec3.ZERO, back.multiply(0.5D).add(0.0D, 0.08D * lift, 0.0D),
                    back.multiply(1.0D).add(side.multiply(i == 0 ? 0.1D : -0.1D)).add(0.0D, 0.2D * lift, 0.0D),
                    back.multiply(1.5D).add(0.0D, 0.4D * lift, 0.0D)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, shoulder, steam, new double[]{0.001D, 0.07D, 0.06D, 0.001D})
                    .tint(SkillMaterial.BREWING_VAPOUR.packed()).alpha(0.4D * fade));
        }
        MotionArt.thrust(k, 2, k.at(0.0D, 0.1D, 0.0D), k.at(0.0D, 0.1D, 0.0D).add(back.multiply(1.6D)), 0.07D, 0, DOSE_TICKS,
                SkillMaterial.AGILITY_AIR.packed());
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.2D, 1.7D);
        }
    }

    /**
     * Without {@code hit}: a thin mist in the potion's colour streams behind the dash or slide. With it: a ring of the
     * potion's swirl closes round the creature it was handed to.
     */
    static void carriedVenom(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        if (k.flag("hit")) {
            double height = Math.max(0.5D, k.number("height", 1.8D));
            double width = Math.max(0.4D, k.number("width", 0.6D));
            Vec3 chest = k.at(0.0D, height * 0.5D, 0.0D);
            MotionArt.halo(k, 0, chest, Vec3.UP, width + 0.3D * (1.0D - MotionArt.through(k, 0, VENOM_TICKS)),
                    MotionArt.strength(k, 0, VENOM_TICKS, 0.6D) * 0.7D, potion.packed());
            if (k.at(0)) {
                k.scatter(k.dust(potion, 0.6F), chest, 6, width * 0.5D, 0.03D);
                k.sound("minecraft:entity.splash_potion.break", 0.35D, 1.4D);
            }
            return;
        }
        Vec3 back = AgilityArt.flatUnit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), k.heading().multiply(-1.0D))
                .multiply(-1.0D);
        Vec3 side = CueKit.side(back);
        double t = Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
        for (int i = 0; i < 2; i++) {
            Vec3[] mist = {Vec3.ZERO, back.multiply(0.8D * t).add(side.multiply(i == 0 ? 0.12D : -0.12D)),
                    back.multiply(1.8D * t).add(0.0D, 0.1D, 0.0D)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, k.at(0.0D, 0.6D + 0.4D * i, 0.0D), mist, new double[]{0.001D, 0.06D, 0.001D})
                    .tint(potion.packed()).alpha(0.45D * k.envelope(2, 5)));
        }
    }

    /**
     * One streak per bottle falls from the thrower's hand to its target a couple of ticks after the one before, and a
     * ring in the bottle's colour opens where it lands.
     */
    static void apexVolley(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        int order = Math.max(0, Math.min(2, k.integer("order", 0)));
        int start = order * VOLLEY_GAP;
        Vec3 to = k.vector("to", k.anchor());
        Vec3 hand = k.handPoint(true);
        Vec3 drop = to.add(0.0D, 2.5D, 0.0D);
        MotionArt.thrust(k, order, hand, drop, 0.05D, start, THROW_TICKS, SkillMaterial.AGILITY_AIR.packed());
        MotionArt.thrust(k, 3 + order, drop, to.add(0.0D, 0.2D, 0.0D), 0.07D, start + 3, THROW_TICKS, potion.packed());
        int land = start + THROW_TICKS;
        MotionArt.halo(k, 6 + order, to.add(0.0D, 0.1D, 0.0D), Vec3.UP, 1.0D + 1.5D * MotionArt.through(k, land, BURST_TICKS),
                MotionArt.strength(k, land, BURST_TICKS, 0.6D) * 0.8D, potion.packed());
        if (k.at(start)) {
            k.sound("minecraft:entity.splash_potion.throw", 0.6D, 1.1D);
        }
        if (k.at(land)) {
            k.scatter(k.dust(potion, 0.7F), to.add(0.0D, 0.3D, 0.0D), 6, 0.8D, 0.04D);
            k.sound("minecraft:entity.splash_potion.break", 0.5D, 1.0D);
        }
    }
}
