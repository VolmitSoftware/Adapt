package art.arcane.adapt.client.world;

import art.arcane.adapt.client.marks.ClientMark;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldLinesTest {
    private static ClientMark mark(FxFrame.Mark.Kind kind, Vec3 a, Vec3 b) {
        return mark(kind, a, b, false);
    }

    private static ClientMark mark(FxFrame.Mark.Kind kind, Vec3 a, Vec3 b, boolean throughWalls) {
        return new ClientMark(new FxFrame.Mark("c", "k", kind, a, b, FxFrame.NO_ENTITY, null, 0x00FF00, 1.0F, 1.0F,
                false, throughWalls, 0), Long.MAX_VALUE);
    }

    @Test
    void lavaReadingKeepsTheSameShoresAsTheCrestTravels() {
        var crossing = new ClientMark(new FxFrame.Mark("adapt:mutated/discovery/adapt/nether/signature/third",
                "crossing", FxFrame.Mark.Kind.LINE, new Vec3(5, 56, 2), new Vec3(11, 56, 2),
                FxFrame.NO_ENTITY, null, 0xFF8C1E, 1, 1, false, true, 100), 5000);
        var a = new ArrayList<double[]>();
        var b = new ArrayList<double[]>();
        WorldLines.crossing(a, crossing, crossing.bounds(), 0);
        WorldLines.crossing(b, crossing, crossing.bounds(), 800);
        assertEquals(24, WorldLines.of(List.of(crossing), List.of()).size());
        assertEquals(5, a.getFirst()[0]);
        assertEquals(11, a.getLast()[3]);
        assertEquals(56, b.getLast()[4]);
        assertNotEquals(a.get(11)[4], b.get(11)[4]);
        assertTrue(b.stream().allMatch(segment -> Math.abs(segment[5] - 2) < .15 && segment[4] < 56.25));
    }

    @Test
    void emberEyeOnlyLiftsAShortWispFromTreasure() {
        var lines = new ArrayList<double[]>();
        for (int color : new int[]{0xFFCD46, 0xAA5A3C, 0xFFBE28}) {
            var ore = new ClientMark(new FxFrame.Mark("adapt:mutated/discovery/adapt/nether/signature/first",
                    "target", FxFrame.Mark.Kind.BOX, Vec3.ZERO, new Vec3(1, 1, 1),
                    FxFrame.NO_ENTITY, null, color, 1, 1, false, true, 220), 11000);
            WorldLines.ember(lines, ore, ore.bounds(), 200);
            assertEquals(color == 0xFFCD46 ? 0 : 2, lines.size());
            lines.clear();
            WorldLines.ember(lines, ore, ore.bounds(), 1100);
            assertTrue(lines.isEmpty());
        }
    }

    @Test
    void marksSeenThroughWallsDrawTheSameDepthTestedLines() {
        List<double[]> lines = WorldLines.of(List.of(mark(FxFrame.Mark.Kind.LINE, new Vec3(0, 0, 0), new Vec3(5, 5, 5), true)),
                List.of(new double[]{0, 64, 0, 4, 1}));

        assertEquals(1 + WorldLines.RING_SEGMENTS, lines.size());
        assertEquals(8, lines.getFirst().length);
        for (double[] ring : lines.subList(1, lines.size())) {
            assertEquals(7, ring.length);
        }
    }

    @Test
    void aLineMarkKeepsTheWidthItAskedForButNeverDrawsThinnerThanTheDefault() {
        ClientMark beam = new ClientMark(new FxFrame.Mark("c", "beam", FxFrame.Mark.Kind.LINE, new Vec3(0, 64, 0),
                new Vec3(0, 160, 0), FxFrame.NO_ENTITY, null, 0x2DDCEB, 0.85F, 9.0F, false, true, 0), Long.MAX_VALUE);
        ClientMark hairline = mark(FxFrame.Mark.Kind.LINE, new Vec3(0, 0, 0), new Vec3(5, 5, 5));

        List<double[]> lines = WorldLines.of(List.of(beam, hairline), List.of());

        assertEquals(9.0D, lines.get(0)[7]);
        assertEquals(LineRibbons.DEFAULT_WIDTH, lines.get(1)[7]);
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
