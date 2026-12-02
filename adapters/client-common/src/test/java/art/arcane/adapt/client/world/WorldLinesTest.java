package art.arcane.adapt.client.world;

import art.arcane.adapt.client.marks.ClientMark;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorldLinesTest {
    private static ClientMark mark(FxFrame.Mark.Kind kind, Vec3 a, Vec3 b) {
        return mark(kind, a, b, false);
    }

    private static ClientMark mark(FxFrame.Mark.Kind kind, Vec3 a, Vec3 b, boolean throughWalls) {
        return new ClientMark(new FxFrame.Mark("c", "k", kind, a, b, FxFrame.NO_ENTITY, null, 0x00FF00, 1.0F, 1.0F,
                false, throughWalls, 0), Long.MAX_VALUE);
    }

    @Test
    void marksSeenThroughWallsDrawTheSameDepthTestedLines() {
        List<double[]> lines = WorldLines.of(List.of(mark(FxFrame.Mark.Kind.LINE, new Vec3(0, 0, 0), new Vec3(5, 5, 5), true)),
                List.of(new double[]{0, 64, 0, 4, 1}));

        assertEquals(1 + WorldLines.RING_SEGMENTS, lines.size());
        for (double[] line : lines) {
            assertEquals(7, line.length);
        }
    }

    @Test
    void onlyLinesDrawSegmentsAndBoxesGhostsAndEntitiesDrawNone() {
        List<double[]> lines = WorldLines.of(List.of(mark(FxFrame.Mark.Kind.BOX, new Vec3(0, 0, 0), new Vec3(1, 2, 3)),
                mark(FxFrame.Mark.Kind.GHOST, new Vec3(0, 0, 0), new Vec3(0, 0, 0)),
                mark(FxFrame.Mark.Kind.LINE, new Vec3(0, 0, 0), new Vec3(5, 5, 5)),
                mark(FxFrame.Mark.Kind.ENTITY, new Vec3(0, 0, 0), new Vec3(0, 0, 0))), List.of());

        assertEquals(1, lines.size());
        assertEquals(0xFF00FF00, (int) (long) lines.get(0)[6]);
    }

    @Test
    void ringsCloseOnThemselves() {
        List<double[]> lines = WorldLines.of(List.of(), List.of(new double[]{0, 64, 0, 4, 1}));

        assertEquals(WorldLines.RING_SEGMENTS, lines.size());
        double[] last = lines.get(lines.size() - 1);
        assertEquals(lines.get(0)[0], last[3], 1.0E-9D);
    }
}
