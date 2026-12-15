package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Short, open folds. Local x runs across the traveller, z points along their path. */
enum RiftFolds {
    ACCESS_BIND(7, 0.05), ANCHOR(11, 0.08), ANCHOR_RIFT(9, 0.09), ARRIVAL_SPLASH(10, 0.13),
    BLINK_BULWARK(7, 0.16), BLINK_DRAW(6, 0.032), CHORUS_ESCAPE(10, 0.1), CORNERED_VOID(7, 0.09),
    CRATER_LANDING(9, 0.15), DESCENT(8, 0.06), GATE_SPRINT(7, 0.09), LANDING_PAD(11, 0.13),
    MAGNET(10, 0.045), ORE_TAGLOCK(8, 0.04), PACK_STEP(8, 0.06), PEARL_BANK(5, 0.05),
    PREDATOR_BLINK(6, 0.08), QUICK_GATE(7, 0.11), SALVAGE_PORTKEY(10, 0.05), SHORTCUT_THROUGH_HELL(10, 0.12),
    SPLITTING_ARRIVAL(8, 0.11), TAGLOCK_BIND(7, 0.045), TAGLOCK_MARK(6, 0.05), TAGLOCK_SHOCK(8, 0.08),
    VOID_KIP(7, 0.08), CRYSTAL_BREAK(10, 0.095);

    final int ticks;
    private final double width;

    RiftFolds(int ticks, double width) {
        this.ticks = ticks;
        this.width = width;
    }

    void play(CueKit k, Vec3 at, double scale) {
        play(k, at, scale, RiftArt.VOID.packed());
    }

    void play(CueKit k, Vec3 at, double scale, int tint) {
        Vec3 forward = k.heading();
        Vec3 side = CueKit.side(forward);
        double reach = Math.clamp(scale, 0.15, 4);
        k.flourish(ticks, age -> {
            double phase = (age + 1.0) / ticks;
            Vec3[] points = new Vec3[13];
            double[] widths = new double[points.length];
            for (int i = 0; i < points.length; i++) {
                double along = i / 12.0;
                Vec3 p = fold(along, phase);
                points[i] = side.multiply(p.x()).add(forward.multiply(p.z())).add(0, p.y(), 0).multiply(reach);
                widths[i] = 0.001 + width * Math.sin(Math.PI * along) * (1.1 - 0.65 * phase);
            }
            return WorldMeshes.ribbon(MeshArt.BAND, at, points, widths).tint(tint).alpha(MeshArt.fade(age, ticks));
        });
    }

    Vec3 fold(double u, double t) {
        double x = 2 * u - 1;
        double bow = 1 - x * x;
        double pull = (1 - t) * (1 - t);
        double surge = 1 - pull;
        double lift = 4 * t * (1 - t);
        return switch (this) {
            // A latch closes from above, leaving a little hook at the bottom.
            case ACCESS_BIND -> new Vec3(0.42 + x * pull - 0.32 * Math.sin(4 * u), 0.91 - 1.7 * u * surge, 0.45);
            case ANCHOR -> new Vec3(x * (0.2 + pull), 0.6 * x * x - 0.75 * surge, -0.32 * bow);
            case ANCHOR_RIFT -> new Vec3(0.24 * Math.sin(5 * u) * lift, 0.08 * bow, x * surge);
            case ARRIVAL_SPLASH -> new Vec3(x * surge, lift * (0.24 + u * bow), 0.37 * bow + 0.22 * t);
            // A buckling shield lip and a bowstring drawn sharply into the target.
            case BLINK_BULWARK -> new Vec3(x * surge, 0.25 + 0.7 * bow - 0.29 * t, 0.56 - 0.46 * lift * bow);
            case BLINK_DRAW -> new Vec3(0.06 * x, x * (0.35 + pull), Math.abs(x) * lift - 0.43 * t);
            case CHORUS_ESCAPE -> new Vec3(pull * Math.sin(5 * u), x * (1.2 - 0.85 * surge), 0.56 * x * bow);
            case CORNERED_VOID -> new Vec3(x * (0.3 + surge), 0.36 * lift * Math.abs(x), 0.9 * surge * (1 - Math.abs(x)));
            case CRATER_LANDING -> new Vec3(x * surge, (0.05 + 0.43 * lift) * x * x, 0.11 * Math.sin(9 * u) * surge);
            case DESCENT -> new Vec3(-0.26 * x * bow, (1.7 * (1 - u) + 0.1) * pull, 0.56 * x * t);
            case GATE_SPRINT -> new Vec3(0.37 + 0.26 * x * bow, 0.46 * u * u * lift, -u * (0.32 + 1.7 * surge));
            // The cloth dips under the landing and flicks its far corner back up.
            case LANDING_PAD -> new Vec3(x * (1 - 0.58 * t), 0.09 + x * x * (0.24 + 0.55 * u * lift), x * bow * surge);
            case MAGNET -> new Vec3((1 - u) * pull, 0.13 * bow * lift, 0.26 * x * pull - 0.14 * bow * t);
            case ORE_TAGLOCK -> new Vec3(0.82, 0.96 * x * surge, 0.32 * Math.sin(7 * u) * lift);
            case PACK_STEP -> new Vec3(0.31 * x * bow, 0.52 * bow * lift, x * (0.7 - 0.41 * t));
            case PEARL_BANK -> new Vec3(x * surge, 0.84 * Math.abs(x) + 0.17 * t, 0.36 * x * t);
            case PREDATOR_BLINK -> new Vec3(-0.68 + 1.35 * u * surge, 0.94 - 1.24 * u * u, 0.5 * bow);
            case QUICK_GATE -> new Vec3(0.48 * x * pull, 2 * u * surge, -0.47 * u * bow);
            case SALVAGE_PORTKEY -> new Vec3(0.34 * Math.sin(4 * u) * t, 1.8 * u * surge, x * x * pull);
            case SHORTCUT_THROUGH_HELL -> new Vec3(x * x * lift - 0.48, 1.6 * surge * u * u, -0.56 * x * bow);
            case SPLITTING_ARRIVAL -> new Vec3(Math.abs(x) * surge, 0.09 * lift * bow, x * (0.5 + 0.32 * surge));
            case TAGLOCK_BIND -> new Vec3(x * (0.34 + pull), 0.37 * x * lift, 0.36 - 0.69 * bow * pull);
            case TAGLOCK_MARK -> new Vec3(0.67 * x * surge, 0.74, 0.3 - 0.47 * Math.abs(x));
            case TAGLOCK_SHOCK -> new Vec3(0.18 * Math.sin(8 * u) * lift, 0.17 * bow, (1 - u * u) * surge);
            case VOID_KIP -> new Vec3(0.14 * x, surge * 1.48 * u * u, -0.56 * Math.sin(4.1 * u));
            case CRYSTAL_BREAK -> new Vec3(x * pull, (0.68 * Math.abs(x) - 0.59 * t) * (1 - t), x * x * pull);
        };
    }
}
