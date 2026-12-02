package art.arcane.adapt.client.world;

import art.arcane.adapt.client.marks.ClientMark;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;

import java.util.ArrayList;
import java.util.List;

/**
 * The line segments the world pass draws for LINE marks and shockwave rings, as {x1, y1, z1, x2, y2, z2, argb}, all
 * depth-tested. Boxes, ghosts and entities are glow outlines drawn elsewhere, never wire boxes.
 */
public final class WorldLines {
    /** Segments one shockwave ring is drawn with. */
    public static final int RING_SEGMENTS = 48;
    private static final int RING_COLOR = 0xC0FFFFFF;

    private WorldLines() {
    }

    public static List<double[]> of(List<ClientMark> marks, List<double[]> rings) {
        List<double[]> lines = new ArrayList<>();
        for (ClientMark mark : marks) {
            FxFrame.Mark.Kind kind = mark.kind();
            double[] bounds = mark.bounds();
            if (kind == FxFrame.Mark.Kind.LINE && bounds.length == 6) {
                lines.add(new double[]{bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5], mark.argb()});
            }
        }
        for (double[] ring : rings) {
            if (ring.length >= 4 && ring[3] > 0) {
                ring(lines, ring[0], ring[1], ring[2], ring[3]);
            }
        }
        return lines;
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
