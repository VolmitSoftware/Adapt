package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.ProgressMagic.Flight;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Short gestures anchored at an impact. The knots are offsets in tenths along side, up and heading. */
final class TimeThreads {
    static final int HONEY = 0xFBD792;
    static final int ICE = 0xB7E9F4;
    static final int INK = 0x896799;

    private TimeThreads() {
    }

    static void draw(CueKit k, Vec3 at, int tint, double reach, int ticks, double width, int... knots) {
        Vec3 ahead = k.heading();
        Vec3 side = CueKit.side(ahead);
        List<Vec3> points = new ArrayList<>(knots.length / 3);
        for (int i = 0; i < knots.length; i += 3) {
            points.add(side.multiply(knots[i]).add(0, knots[i + 1], 0).add(ahead.multiply(knots[i + 2]))
                    .multiply(reach * 0.1));
        }
        Flight thread = new Flight(0, ticks, width, false, points);
        int tail = Math.min(5, ticks - 1);
        k.flourish(ticks + tail, age -> {
            Vec3[] path = new Vec3[9];
            double[] widths = new double[path.length];
            double from = Math.max(0, age + 0.5 - tail);
            double to = Math.min(ticks, age + 0.5);
            for (int i = 0; i < path.length; i++) {
                double t = i / 8.0;
                path[i] = thread.point(from + (to - from) * t);
                widths[i] = 0.001 + width * t * t * (1 - t) * 6.75;
            }
            return WorldMeshes.ribbon(MeshArt.BAND, at, path, widths).tint(tint)
                    .alpha(0.86 * Math.min(1, (to - from) / 2.0));
        });
    }
}
