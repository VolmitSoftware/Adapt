package art.arcane.adapt.client.world;

import art.arcane.adapt.client.marks.ClientMark;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;

import java.util.ArrayList;
import java.util.List;

/**
 * The line segments the world pass draws for LINE marks and shockwave rings, as {x1, y1, z1, x2, y2, z2, argb} with a
 * LINE mark's pixel width as an eighth value, all depth-tested. Boxes, ghosts and entities are glow outlines drawn elsewhere, never wire boxes.
 */
public final class WorldLines {
    /** Segments one shockwave ring is drawn with. */
    public static final int RING_SEGMENTS = 48;
    private static final int RING_COLOR = 0xC0FFFFFF;

    private WorldLines() {
    }

    public static List<double[]> of(List<ClientMark> marks, List<double[]> rings) {
        List<double[]> lines = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (ClientMark mark : marks) {
            FxFrame.Mark.Kind kind = mark.kind();
            double[] bounds = mark.bounds();
            if (kind == FxFrame.Mark.Kind.LINE && bounds.length == 6) {
                if ("crossing".equals(mark.frame().key()) && lavaChannel(mark.frame().channel(), "/third")) {
                    crossing(lines, mark, bounds, now);
                } else {
                    lines.add(new double[]{bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5], mark.argb(),
                            width(mark)});
                }
            } else if (kind == FxFrame.Mark.Kind.BOX && lavaChannel(mark.frame().channel(), "/first")) {
                ember(lines, mark, bounds, now);
            }
        }
        for (double[] ring : rings) {
            if (ring.length >= 4 && ring[3] > 0) {
                ring(lines, ring[0], ring[1], ring[2], ring[3]);
            }
        }
        return lines;
    }


    /** The pixel width the mark asked for, never thinner than the ribbon default. */
    static double width(ClientMark mark) {
        float width = mark.frame().width();
        return Float.isFinite(width) ? Math.max(LineRibbons.DEFAULT_WIDTH, width) : LineRibbons.DEFAULT_WIDTH;
    }

    private static boolean lavaChannel(String channel, String slot) {
        return channel.startsWith("adapt:mutated/discovery/adapt/nether/")
                && channel.endsWith(slot);
    }

    /** Keep both shores fixed. A low lick of light runs the route and never strays into the next block. */
    static void crossing(List<double[]> lines, ClientMark mark, double[] b, long now) {
        double dx = b[3] - b[0], dz = b[5] - b[2];
        double length = Math.hypot(dx, dz);
        if (length < .001) return;
        double age = Math.max(0, mark.frame().durationTicks() - (mark.expiresAt() - now) / 50.0);
        double lead = (age % 32) / 32;
        int steps = Math.clamp((int) Math.ceil(length * 4), 8, 48);
        double x = b[0], y = b[1], z = b[2];
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            double heat = Math.max(0, 1 - Math.abs(lead - t) * 9);
            double belly = 4 * t * (1 - t);
            double curl = belly * (.07 + .06 * Math.sin(11 * t - age * .21));
            double nextX = b[0] + dx * t - dz / length * curl;
            double nextY = b[1] + (b[4] - b[1]) * t + belly * (.08 + .15 * heat);
            double nextZ = b[2] + dz * t + dx / length * curl;
            int color = (mark.argb() & 0xFF000000) | (heat > .3 ? 0xFFF5BE : 0xFFB348);
            lines.add(new double[]{x, y, z, nextX, nextY, nextZ, color});
            x = nextX;
            y = nextY;
            z = nextZ;
        }
    }

    /** Ember Eye leaves the chest outline quiet. A brief wisp locates the hot ore above its buried face. */
    static void ember(List<double[]> lines, ClientMark mark, double[] bounds, long now) {
        int color = mark.argb() & 0xFFFFFF;
        if (color != 0xAA5A3C && color != 0xFFBE28) return;
        double t = (mark.frame().durationTicks() - (mark.expiresAt() - now) / 50.0) / 21;
        if (t < 0 || t >= 1) return;
        double x = bounds[0] + .5, y = bounds[4] + .04, z = bounds[2] + .5;
        double bend = .23 * Math.sin(5 * t);
        int tint = ((int) ((mark.argb() >>> 24) * (1 - t)) << 24) | 0xFFAD6F;
        lines.add(new double[]{x, y + t * .35, z, x + bend, y + .3 + t * .4, z + .09, tint});
        lines.add(new double[]{x + bend, y + .3 + t * .4, z + .09, x - .08, y + .58 + t * .72, z - .05, tint});
    }

    private static void ring(List<double[]> lines, double x, double y, double z, double radius) {
        for (int k = 0; k < RING_SEGMENTS; k++) {
            double a = Math.PI * 2.0D * k / RING_SEGMENTS;
            double b = Math.PI * 2.0D * (k + 1) / RING_SEGMENTS;
            lines.add(new double[]{x + Math.cos(a) * radius, y + 0.05D, z + Math.sin(a) * radius,
                    x + Math.cos(b) * radius, y + 0.05D, z + Math.sin(b) * radius, RING_COLOR});
        }
    }
}
