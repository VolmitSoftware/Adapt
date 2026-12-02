package art.arcane.adapt.client.world;

import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The red streak a homing bolt is drawn as: a curve through its client-flown path, hot and widest at the head, deepening
 * to blood red and fading out within {@link #LENGTH} blocks.
 */
public final class BoltStreak {
    public static final double LENGTH = 7.0D;
    public static final int SUBDIVISIONS = 6;
    static final int HEAD_COLOR = 0xFF6A4A;
    static final int TAIL_COLOR = 0xC0081C;
    static final float HEAD_WIDTH = 6.0F;
    static final float TAIL_WIDTH = 1.5F;

    private BoltStreak() {
    }

    /** Adds the streak from {@code head} back along {@code path} (newest first) as segments. */
    static void add(List<double[]> lines, Vec3 head, List<Vec3> path) {
        List<Vec3> curve = curve(head, path);
        double traveled = 0.0D;
        for (int index = 0; index + 1 < curve.size() && traveled < LENGTH; index++) {
            Vec3 from = curve.get(index);
            Vec3 to = curve.get(index + 1);
            double step = Math.sqrt(from.distanceSquared(to));
            if (step < 1.0E-6D) {
                continue;
            }
            if (traveled + step > LENGTH) {
                to = from.add(to.subtract(from).multiply((LENGTH - traveled) / step));
                step = LENGTH - traveled;
            }
            double share = 1.0D - (traveled + step * 0.5D) / LENGTH;
            int alpha = (int) Math.round(255.0D * Math.sqrt(share));
            float width = TAIL_WIDTH + (HEAD_WIDTH - TAIL_WIDTH) * (float) (share * share);
            lines.add(new double[]{from.x(), from.y(), from.z(), to.x(), to.y(), to.z(),
                    ((long) alpha << 24) | blend(TAIL_COLOR, HEAD_COLOR, share * share), width});
            traveled += step;
        }
    }

    static int blend(int from, int to, double share) {
        int r = (int) Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * share);
        int g = (int) Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * share);
        int b = (int) Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * share);
        return (r << 16) | (g << 8) | b;
    }

    /** A Catmull-Rom curve through the head and the path, so tick corners read as one smooth bend. */
    public static List<Vec3> curve(Vec3 head, List<Vec3> path) {
        List<Vec3> points = new ArrayList<>(path.size() + 1);
        points.add(head);
        for (Vec3 point : path) {
            if (points.get(points.size() - 1).distanceSquared(point) > 1.0E-8D) {
                points.add(point);
            }
        }
        if (points.size() < 3) {
            return points;
        }
        List<Vec3> out = new ArrayList<>((points.size() - 1) * SUBDIVISIONS + 1);
        for (int index = 0; index + 1 < points.size(); index++) {
            Vec3 p0 = points.get(Math.max(0, index - 1));
            Vec3 p1 = points.get(index);
            Vec3 p2 = points.get(index + 1);
            Vec3 p3 = points.get(Math.min(points.size() - 1, index + 2));
            for (int step = 0; step < SUBDIVISIONS; step++) {
                out.add(catmullRom(p0, p1, p2, p3, (double) step / SUBDIVISIONS));
            }
        }
        out.add(points.get(points.size() - 1));
        return out;
    }

    static Vec3 catmullRom(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
        double t2 = t * t;
        double t3 = t2 * t;
        double a = -0.5D * t3 + t2 - 0.5D * t;
        double b = 1.5D * t3 - 2.5D * t2 + 1.0D;
        double c = -1.5D * t3 + 2.0D * t2 + 0.5D * t;
        double d = 0.5D * t3 - 0.5D * t2;
        return new Vec3(p0.x() * a + p1.x() * b + p2.x() * c + p3.x() * d,
                p0.y() * a + p1.y() * b + p2.y() * c + p3.y() * d,
                p0.z() * a + p1.z() * b + p2.z() * c + p3.z() * d);
    }
}
