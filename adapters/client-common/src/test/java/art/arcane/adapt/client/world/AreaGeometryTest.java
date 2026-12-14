package art.arcane.adapt.client.world;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AreaGeometryTest {
    private static final AreaGeometry.Box BOX = new AreaGeometry.Box(-2, 63, -2, 5, 5, 5, 0x169C9C, false);
    private static final AreaGeometry.Box EDITED = new AreaGeometry.Box(-2, 63, -2, 5, 5, 5, 0x169C9C, true);

    @Test
    void theCameraIsInsideOnlyStrictlyWithinTheBox() {
        assertTrue(AreaGeometry.inside(BOX, 0.5, 65, 0.5));
        assertFalse(AreaGeometry.inside(BOX, 3.0, 65, 0.5));
        assertFalse(AreaGeometry.inside(BOX, 0.5, 68.5, 0.5));
    }

    @Test
    void thePerimeterRunsRoundTheBoxABlockAtATimeAtTheHeightOfTheGround() {
        List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(BOX, flat(64), AreaGeometry.LIFT);
        assertEquals(20, pieces.size());
        double length = 0;
        int firsts = 0;
        for (AreaGeometry.Piece piece : pieces) {
            length += piece.length();
            assertEquals(64 + AreaGeometry.LIFT, piece.y(), 1e-9);
            double midX = (piece.x1() + piece.x2()) / 2 + piece.inX() * 0.5;
            double midZ = (piece.z1() + piece.z2()) / 2 + piece.inZ() * 0.5;
            assertTrue(midX > -2 && midX < 3 && midZ > -2 && midZ < 3);
            firsts += piece.first() ? 1 : 0;
        }
        assertEquals(20, length, 1e-9);
        assertEquals(4, firsts);
        AreaGeometry.Piece last = pieces.get(pieces.size() - 1);
        assertEquals(pieces.get(0).x1(), last.x2(), 1e-9);
        assertEquals(pieces.get(0).z1(), last.z2(), 1e-9);
    }

    @Test
    void wherePerimeterColumnsHaveNoGroundTheLineFallsToTheBoxFloor() {
        AreaGeometry.Footprint ground = flat(64);
        ground.surface()[0] = Double.NaN;
        List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(BOX, ground, 0);
        assertEquals(63, pieces.get(0).y(), 1e-9);
        assertEquals(64, pieces.get(1).y(), 1e-9);
        List<double[]> lines = new ArrayList<>();
        AreaGeometry.footprint(lines, pieces, 0x169C9C, 1, true);
        assertEquals(20 + 2, lines.size());
    }

    @Test
    void theFocusedFootprintIsThickAndBrightTheOthersThinAndFaint() {
        List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(BOX, flat(64), AreaGeometry.LIFT);
        List<double[]> focused = new ArrayList<>();
        List<double[]> faint = new ArrayList<>();
        AreaGeometry.footprint(focused, pieces, 0x169C9C, 1, true);
        AreaGeometry.footprint(faint, pieces, 0x169C9C, 1, false);
        assertTrue(focused.get(0)[7] > faint.get(0)[7]);
        assertTrue(alpha(focused.get(0)) > alpha(faint.get(0)) * 2);
    }

    @Test
    void ticksMarkEveryInnerBlockBoundaryAndPointInward() {
        List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(BOX, flat(64), AreaGeometry.LIFT);
        List<double[]> ticks = new ArrayList<>();
        AreaGeometry.ticks(ticks, pieces, 0x169C9C, 1);
        assertEquals(16, ticks.size());
        for (double[] tick : ticks) {
            assertEquals(AreaGeometry.TICK, Math.hypot(tick[3] - tick[0], tick[5] - tick[2]), 1e-9);
            assertTrue(tick[3] >= -2 && tick[3] <= 3 && tick[5] >= -2 && tick[5] <= 3);
        }
    }

    @Test
    void eachCornerGetsAnLBracketThickerThanTheLine() {
        List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(BOX, flat(64), AreaGeometry.LIFT);
        List<double[]> arms = new ArrayList<>();
        List<double[]> line = new ArrayList<>();
        AreaGeometry.corners(arms, pieces, 0x169C9C, 1, true);
        AreaGeometry.footprint(line, pieces, 0x169C9C, 1, true);
        assertEquals(8, arms.size());
        for (double[] arm : arms) {
            assertEquals(AreaGeometry.ARM, Math.hypot(arm[3] - arm[0], arm[5] - arm[2]), 1e-9);
            assertTrue(arm[7] > line.get(0)[7]);
            assertTrue((arm[0] == -2 || arm[0] == 3) && (arm[2] == -2 || arm[2] == 3));
        }
    }

    @Test
    void theCurtainIsStrongestAtTheGroundAndClearByABlockAndAHalfUp() {
        List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(BOX, flat(64), AreaGeometry.LIFT);
        AreaGeometry.Quads quads = new AreaGeometry.Quads();
        AreaGeometry.curtain(quads, pieces, BOX, 0x169C9C, 1);
        WorldMeshes.Batch batch = quads.batch(LineRibbons.TEXTURE);
        float[] points = BatchPoints.fromCamera(batch, 0, 0, 0);
        double ground = 64 + AreaGeometry.LIFT;
        int strongest = 0;
        for (int vertex = 0; vertex < batch.colors().length; vertex++) {
            double y = points[vertex * WorldMeshes.STRIDE + 1];
            int alpha = batch.colors()[vertex] >>> 24;
            assertTrue(y <= ground + AreaGeometry.CURTAIN + 1e-4);
            if (Math.abs(y - (ground + AreaGeometry.CURTAIN)) < 1e-4) {
                assertEquals(0, alpha);
            }
            if (Math.abs(y - ground) < 1e-4) {
                strongest = Math.max(strongest, alpha);
            }
            assertTrue(alpha <= strongest || Math.abs(y - ground) < 1e-4);
        }
        assertTrue(strongest > 100);
    }

    @Test
    void onlyTallAreasGetACurtainHangingFromTheRoof() {
        List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(BOX, flat(64), AreaGeometry.LIFT);
        AreaGeometry.Quads low = new AreaGeometry.Quads();
        AreaGeometry.valance(low, pieces, BOX, 0x169C9C, 1);
        assertEquals(0, low.vertices());
        AreaGeometry.Box tall = new AreaGeometry.Box(-2, 63, -2, 5, 9, 5, 0x169C9C, false);
        AreaGeometry.Quads high = new AreaGeometry.Quads();
        AreaGeometry.valance(high, AreaGeometry.perimeter(tall, flat(64), AreaGeometry.LIFT), tall, 0x169C9C, 1);
        assertEquals(20 * 4, high.vertices());
    }

    @Test
    void theRoofIsDrawnByItsEdgesAndCornerBracketsAlone() {
        List<double[]> roof = new ArrayList<>();
        AreaGeometry.roof(roof, BOX, 0x169C9C, 1);
        assertEquals(4 * 4, roof.size());
        for (double[] line : roof) {
            assertTrue(line[1] == 68);
            assertTrue(line[4] >= 68 - AreaGeometry.ARM - 1e-9);
        }
    }

    @Test
    void theSweepRunsOnePerimeterLapThenRests() {
        List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(BOX, flat(64), AreaGeometry.LIFT);
        List<double[]> moving = new ArrayList<>();
        AreaGeometry.sweep(moving, pieces, 0x169C9C, 1, AreaGeometry.SWEEP_TRAVEL / 2);
        assertFalse(moving.isEmpty());
        List<double[]> resting = new ArrayList<>();
        AreaGeometry.sweep(resting, pieces, 0x169C9C, 1, (AreaGeometry.SWEEP_TRAVEL + AreaGeometry.SWEEP_SECONDS) / 2);
        assertTrue(resting.isEmpty());
        double[] wrapped = AreaGeometry.along(pieces, 21, 20);
        assertEquals(-1, wrapped[0], 1e-9);
        assertEquals(-2, wrapped[2], 1e-9);
    }

    @Test
    void onlyAnEditedAreaScansAndTheBandClimbsFromTheGround() {
        List<AreaGeometry.Piece> pieces = AreaGeometry.perimeter(BOX, flat(64), AreaGeometry.LIFT);
        AreaGeometry.Quads quads = new AreaGeometry.Quads();
        List<double[]> idle = new ArrayList<>();
        AreaGeometry.scan(quads, idle, pieces, BOX, 0x169C9C, 1, 2);
        assertTrue(idle.isEmpty());
        List<double[]> halfway = new ArrayList<>();
        AreaGeometry.scan(quads, halfway, pieces, EDITED, 0x169C9C, 1, AreaGeometry.SCAN_SECONDS / 2);
        assertEquals(20, halfway.size());
        assertEquals((64 + AreaGeometry.LIFT + 68) / 2, halfway.get(0)[1], 1e-9);
        List<double[]> bottom = new ArrayList<>();
        AreaGeometry.scan(quads, bottom, pieces, EDITED, 0x169C9C, 1, 0);
        assertTrue(bottom.isEmpty());
    }

    @Test
    void theEditedAreaIsInFocusThenTheSmallestAroundTheCameraThenTheNearest() {
        AreaGeometry.Box small = new AreaGeometry.Box(-1, 64, -1, 2, 2, 2, 0xFFFFFF, false);
        AreaGeometry.Box far = new AreaGeometry.Box(20, 64, 20, 2, 2, 2, 0xFFFFFF, false);
        AreaGeometry.Box near = new AreaGeometry.Box(6, 64, 0, 2, 2, 2, 0xFFFFFF, false);
        AreaGeometry.Box edited = new AreaGeometry.Box(30, 64, 30, 2, 2, 2, 0xFFFFFF, true);
        double[] camera = {0.5, 65, 0.5};
        assertTrue(AreaVolumes.focusScore(small, camera[0], camera[1], camera[2]) < AreaVolumes.focusScore(BOX, camera[0], camera[1], camera[2]));
        assertTrue(AreaVolumes.focusScore(BOX, camera[0], camera[1], camera[2]) < AreaVolumes.focusScore(near, camera[0], camera[1], camera[2]));
        assertTrue(AreaVolumes.focusScore(near, camera[0], camera[1], camera[2]) < AreaVolumes.focusScore(far, camera[0], camera[1], camera[2]));
        assertTrue(AreaVolumes.focusScore(edited, camera[0], camera[1], camera[2]) < AreaVolumes.focusScore(small, camera[0], camera[1], camera[2]));
    }

    @Test
    void anAreaMarkBecomesABoxAndItsFullOpacityMarksItEdited() {
        AreaGeometry.Box box = AreaVolumes.box(new FxFrame.Mark("c", "k", FxFrame.Mark.Kind.AREA, new Vec3(-2, 63, -2),
                new Vec3(5, 5, 5), FxFrame.NO_ENTITY, "", 0x169C9C, 1.0F, 2.5F, true, false, 200));
        assertEquals(EDITED, box);
        assertNull(AreaVolumes.box(new FxFrame.Mark("c", "k", FxFrame.Mark.Kind.BOX, new Vec3(-2, 63, -2),
                new Vec3(5, 5, 5), FxFrame.NO_ENTITY, "", 0x169C9C, 1.0F, 2.5F, true, false, 200)));
        assertNull(AreaVolumes.box(new FxFrame.Mark("c", "k", FxFrame.Mark.Kind.AREA, new Vec3(-2, 63, -2),
                new Vec3(5, 0, 5), FxFrame.NO_ENTITY, "", 0x169C9C, 0.6F, 2.5F, true, false, 200)));
    }

    @Test
    void anAreaEasesInAndOutWithoutAStep() {
        assertEquals(0, AreaVolumes.strength(0, -1, 0F), 1e-9);
        assertEquals(1, AreaVolumes.strength(AreaVolumes.EASE_IN_TICKS, -1, 0F), 1e-9);
        assertEquals(0, AreaVolumes.strength(40, AreaVolumes.EASE_OUT_TICKS, 0F), 1e-9);
        double previous = 0;
        for (int age = 0; age <= AreaVolumes.EASE_IN_TICKS; age++) {
            double now = AreaVolumes.strength(age, -1, 0F);
            assertTrue(now >= previous);
            previous = now;
        }
    }

    private static AreaGeometry.Footprint flat(double surface) {
        double[] heights = new double[25];
        Arrays.fill(heights, surface);
        return new AreaGeometry.Footprint(-2, -2, 5, 5, heights);
    }

    private static int alpha(double[] line) {
        return (int) line[6] >>> 24;
    }
}
