package art.arcane.adapt.client.world;

import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Draws world line segments as depth-tested gizmos of the frame being collected; an eighth value sets the width. */
final class WorldDraw {
    private static final float LINE_WIDTH = 2.0F;

    private WorldDraw() {
    }

    static void lines(WorldLayers.Frame frame, List<double[]> lines) {
        for (double[] line : lines) {
            Gizmos.line(new Vec3(line[0], line[1], line[2]), new Vec3(line[3], line[4], line[5]), (int) (long) line[6],
                    line.length > 7 ? (float) line[7] : LINE_WIDTH);
        }
    }
}
