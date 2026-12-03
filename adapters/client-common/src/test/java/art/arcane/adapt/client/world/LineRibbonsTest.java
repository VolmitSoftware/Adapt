package art.arcane.adapt.client.world;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LineRibbonsTest {
    private static final double PIXEL = 0.002D;
    private static final LineRibbons.View VIEW = new LineRibbons.View(0.0D, 0.0D, -1.0D, PIXEL);
    private static final int WHITE = 0xFFFFFFFF;

    private static double[] line(double x1, double y1, double z1, double x2, double y2, double z2, int argb, double width) {
        return new double[]{x1, y1, z1, x2, y2, z2, argb & 0xFFFFFFFFL, width};
    }

    /** A vertex in the world: the batch's origin plus the vertex. */
    private static double[] vertex(WorldMeshes.Batch batch, int index) {
        float[] vertices = batch.vertices();
        int at = index * WorldMeshes.STRIDE;
        return new double[]{batch.originX() + vertices[at], batch.originY() + vertices[at + 1], batch.originZ() + vertices[at + 2]};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] minus(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double length(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    @Test
    void shouldBuildOneQuadAcrossTheSegmentAndTheView() {
        WorldMeshes.Batch batch = LineRibbons.build(List.of(line(-1.0D, 0.0D, -10.0D, 1.0D, 0.0D, -10.0D, WHITE, 2.0D)),
                0.0D, 0.0D, 0.0D, VIEW);

        assertEquals(4, batch.colors().length);
        double[] left = vertex(batch, 0);
        double[] right = vertex(batch, 1);
        double[] side = minus(left, right);
        assertEquals(0.0D, side[0], 1.0E-6D);
        assertEquals(0.0D, side[2], 1.0E-6D);
        assertEquals(2.0D * PIXEL * 10.0D, length(side), 1.0E-6D);
    }

    @Test
    void shouldScaleWidthWithDepthSoPixelsStayTheSame() {
        WorldMeshes.Batch near = LineRibbons.build(List.of(line(-1.0D, 0.0D, -5.0D, 1.0D, 0.0D, -5.0D, WHITE, 3.0D)),
                0.0D, 0.0D, 0.0D, VIEW);
        WorldMeshes.Batch far = LineRibbons.build(List.of(line(-1.0D, 0.0D, -40.0D, 1.0D, 0.0D, -40.0D, WHITE, 3.0D)),
                0.0D, 0.0D, 0.0D, VIEW);

        double nearWidth = length(minus(vertex(near, 0), vertex(near, 1)));
        double farWidth = length(minus(vertex(far, 0), vertex(far, 1)));
        assertEquals(8.0D, farWidth / nearWidth, 1.0E-4D);
        assertEquals(3.0D * PIXEL * 5.0D, nearWidth, 1.0E-6D);
    }

    @Test
    void shouldReadTheWidthFromTheCameraNotTheWorldOrigin() {
        WorldMeshes.Batch batch = LineRibbons.build(List.of(line(99.0D, 50.0D, -10.0D, 101.0D, 50.0D, -10.0D, WHITE, 2.0D)),
                100.0D, 50.0D, 0.0D, VIEW);

        assertEquals(2.0D * PIXEL * 10.0D, length(minus(vertex(batch, 0), vertex(batch, 1))), 1.0E-6D);
        assertEquals(99.0D, vertex(batch, 0)[0], 0.05D);
    }

    @Test
    void shouldShareTheJoinBetweenConsecutiveSegments() {
        List<double[]> lines = List.of(
                line(-2.0D, 0.0D, -10.0D, 0.0D, 0.0D, -10.0D, WHITE, 2.0D),
                line(0.0D, 0.0D, -10.0D, 2.0D, 1.0D, -10.0D, WHITE, 2.0D));

        WorldMeshes.Batch batch = LineRibbons.build(lines, 0.0D, 0.0D, 0.0D, VIEW);

        assertEquals(8, batch.colors().length);
        assertArrayClose(vertex(batch, 3), vertex(batch, 4));
        assertArrayClose(vertex(batch, 2), vertex(batch, 5));
    }

    @Test
    void shouldMiterTheJoinSoTheRibbonKeepsItsWidth() {
        List<double[]> lines = List.of(
                line(-2.0D, 0.0D, -10.0D, 0.0D, 0.0D, -10.0D, WHITE, 2.0D),
                line(0.0D, 0.0D, -10.0D, 0.0D, 2.0D, -10.0D, WHITE, 2.0D));

        WorldMeshes.Batch batch = LineRibbons.build(lines, 0.0D, 0.0D, 0.0D, VIEW);

        double[] joinLeft = vertex(batch, 3);
        double[] joinRight = vertex(batch, 2);
        double half = PIXEL * 10.0D;
        assertEquals(2.0D * half * Math.sqrt(2.0D), length(minus(joinLeft, joinRight)), 1.0E-5D);
    }

    @Test
    void shouldCloseALoopWithoutANotch() {
        List<double[]> lines = List.of(
                line(-1.0D, -1.0D, -10.0D, 1.0D, -1.0D, -10.0D, WHITE, 2.0D),
                line(1.0D, -1.0D, -10.0D, 1.0D, 1.0D, -10.0D, WHITE, 2.0D),
                line(1.0D, 1.0D, -10.0D, -1.0D, 1.0D, -10.0D, WHITE, 2.0D),
                line(-1.0D, 1.0D, -10.0D, -1.0D, -1.0D, -10.0D, WHITE, 2.0D));

        WorldMeshes.Batch batch = LineRibbons.build(lines, 0.0D, 0.0D, 0.0D, VIEW);

        assertArrayClose(vertex(batch, 0), vertex(batch, 15));
        assertArrayClose(vertex(batch, 1), vertex(batch, 14));
    }

    @Test
    void shouldBreakTheRibbonWhereSegmentsDoNotMeet() {
        List<double[]> lines = List.of(
                line(-2.0D, 0.0D, -10.0D, 0.0D, 0.0D, -10.0D, WHITE, 2.0D),
                line(0.0D, 1.0D, -10.0D, 2.0D, 1.0D, -10.0D, WHITE, 2.0D));

        WorldMeshes.Batch batch = LineRibbons.build(lines, 0.0D, 0.0D, 0.0D, VIEW);

        assertEquals(0.0D, vertex(batch, 3)[1], 0.05D);
        assertEquals(1.0D, vertex(batch, 4)[1], 0.05D);
    }

    @Test
    void shouldKeepEachSegmentsColour() {
        List<double[]> lines = List.of(
                line(-2.0D, 0.0D, -10.0D, 0.0D, 0.0D, -10.0D, 0x80FF0000, 2.0D),
                line(0.0D, 0.0D, -10.0D, 2.0D, 0.0D, -10.0D, 0x2000FF00, 2.0D));

        int[] colors = LineRibbons.build(lines, 0.0D, 0.0D, 0.0D, VIEW).colors();

        for (int index = 0; index < 4; index++) {
            assertEquals(0x80FF0000, colors[index]);
            assertEquals(0x2000FF00, colors[index + 4]);
        }
    }

    @Test
    void shouldDefaultTheWidthOfASevenValueLine() {
        WorldMeshes.Batch batch = LineRibbons.build(List.of(new double[]{-1.0D, 0.0D, -10.0D, 1.0D, 0.0D, -10.0D, WHITE & 0xFFFFFFFFL}),
                0.0D, 0.0D, 0.0D, VIEW);

        assertEquals(LineRibbons.DEFAULT_WIDTH * PIXEL * 10.0D, length(minus(vertex(batch, 0), vertex(batch, 1))), 1.0E-6D);
    }

    @Test
    void shouldStayFiniteForDegenerateSegments() {
        List<double[]> lines = List.of(
                line(0.0D, 0.0D, -10.0D, 0.0D, 0.0D, -10.0D, WHITE, 2.0D),
                line(0.0D, 0.0D, -5.0D, 0.0D, 0.0D, -9.0D, WHITE, 2.0D),
                line(0.0D, 0.0D, 0.0D, 1.0D, 0.0D, 0.0D, WHITE, 2.0D),
                line(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, WHITE, 2.0D),
                line(1.0D, 0.0D, 3.0D, 2.0D, 0.0D, 3.0D, WHITE, 2.0D));

        WorldMeshes.Batch batch = LineRibbons.build(lines, 0.0D, 0.0D, 0.0D, VIEW);

        for (float value : batch.vertices()) {
            assertFalse(Float.isNaN(value) || Float.isInfinite(value));
        }
        assertEquals(12, batch.colors().length);
    }

    @Test
    void shouldDrawNothingForNoLinesOrClearSegments() {
        assertNull(LineRibbons.build(List.of(), 0.0D, 0.0D, 0.0D, VIEW));
        assertNull(LineRibbons.build(List.of(line(-1.0D, 0.0D, -10.0D, 1.0D, 0.0D, -10.0D, 0x00FFFFFF, 2.0D)),
                0.0D, 0.0D, 0.0D, VIEW));
    }

    @Test
    void shouldRunTheTextureAcrossTheRibbon() {
        float[] vertices = LineRibbons.build(List.of(line(-1.0D, 0.0D, -10.0D, 1.0D, 0.0D, -10.0D, WHITE, 2.0D)),
                0.0D, 0.0D, 0.0D, VIEW).vertices();

        assertEquals(0.0F, vertices[3]);
        assertEquals(1.0F, vertices[WorldMeshes.STRIDE + 3]);
        assertEquals(1.0F, vertices[2 * WorldMeshes.STRIDE + 3]);
        assertEquals(0.0F, vertices[3 * WorldMeshes.STRIDE + 3]);
        assertTrue(LineRibbons.TEXTURE.path().endsWith(".png"));
    }

    private static void assertArrayClose(double[] expected, double[] actual) {
        for (int index = 0; index < expected.length; index++) {
            assertEquals(expected[index], actual[index], 1.0E-5D);
        }
    }

    @Test
    void shouldPlaceTheBatchWhereItsFirstDrawnLineStarts() {
        List<double[]> lines = List.of(
                line(5.0D, 5.0D, 5.0D, 5.0D, 5.0D, 5.0D, WHITE, 2.0D),
                line(1200.5D, 70.0D, -3400.0D, 1202.5D, 70.0D, -3400.0D, WHITE, 2.0D),
                line(1210.0D, 71.0D, -3395.0D, 1211.0D, 73.0D, -3395.0D, WHITE, 2.0D));

        WorldMeshes.Batch batch = LineRibbons.build(lines, 1201.0D, 71.5D, -3380.0D, VIEW);

        assertEquals(1200.5D, batch.originX());
        assertEquals(70.0D, batch.originY());
        assertEquals(-3400.0D, batch.originZ());
        assertEquals(8, batch.colors().length);
        float[] vertices = batch.vertices();
        for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
            assertTrue(Math.abs(vertices[at]) < 12.0F && Math.abs(vertices[at + 1]) < 4.0F && Math.abs(vertices[at + 2]) < 6.0F,
                    "vertices stay near the origin however far the world coordinates run");
        }
        double[] middle = new double[3];
        for (int index = 4; index < 8; index++) {
            double[] corner = vertex(batch, index);
            for (int axis = 0; axis < 3; axis++) {
                middle[axis] += corner[axis] / 4.0D;
            }
        }
        assertEquals(1210.5D, middle[0], 1.0E-3D);
        assertEquals(72.0D, middle[1], 1.0E-3D);
        assertEquals(-3395.0D, middle[2], 1.0E-3D);
    }

    @Test
    void shouldBuildTheSameRibbonWhenCameraAndLinesMoveTogether() {
        double[] move = {4096.0D, -32.0D, -8192.0D};
        List<double[]> lines = List.of(
                line(-2.0D, 1.0D, -10.0D, 0.0D, 0.5D, -11.0D, WHITE, 3.0D),
                line(0.0D, 0.5D, -11.0D, 2.0D, 1.5D, -9.0D, WHITE, 3.0D));
        List<double[]> moved = List.of(
                line(-2.0D + move[0], 1.0D + move[1], -10.0D + move[2], move[0], 0.5D + move[1], -11.0D + move[2], WHITE, 3.0D),
                line(move[0], 0.5D + move[1], -11.0D + move[2], 2.0D + move[0], 1.5D + move[1], -9.0D + move[2], WHITE, 3.0D));

        WorldMeshes.Batch here = LineRibbons.build(lines, 0.25D, 1.0D, 0.5D, VIEW);
        WorldMeshes.Batch there = LineRibbons.build(moved, 0.25D + move[0], 1.0D + move[1], 0.5D + move[2], VIEW);

        assertEquals(here.originX() + move[0], there.originX());
        assertEquals(here.originY() + move[1], there.originY());
        assertEquals(here.originZ() + move[2], there.originZ());
        assertArrayEquals(here.vertices(), there.vertices(), 1.0E-5F);
    }

    @Test
    void shouldReadTheSameViewFromAProjectionAsFromItsFieldOfView() {
        double focal = 1.0D / Math.tan(Math.toRadians(90.0D) * 0.5D);

        LineRibbons.View fromFov = LineRibbons.View.of(0.0D, 0.6D, -0.8D, 90.0D, 1080);
        LineRibbons.View fromFocal = LineRibbons.View.ofFocal(0.0D, 1.2D, -1.6D, focal, 1080);

        assertEquals(fromFov.pixel(), fromFocal.pixel(), 1.0E-12D);
        assertEquals(fromFov.forwardX(), fromFocal.forwardX(), 1.0E-12D);
        assertEquals(fromFov.forwardY(), fromFocal.forwardY(), 1.0E-12D);
        assertEquals(fromFov.forwardZ(), fromFocal.forwardZ(), 1.0E-12D);
    }
}
