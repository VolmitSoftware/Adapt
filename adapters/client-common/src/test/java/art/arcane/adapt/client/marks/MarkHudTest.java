package art.arcane.adapt.client.marks;

import art.arcane.adapt.client.ui.UiCamera;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkHudTest {
    private static final UiCamera CAMERA = new UiCamera(0.0D, 64.0D, 0.0D, 0.0F, 0.0F, 70.0D);

    @Test
    void targetAheadSitsAtCompassCentre() {
        assertEquals(0.0D, MarkHud.compassOffset(CAMERA, 0.0D, 20.0D), 1.0E-9D);
    }

    @Test
    void targetBehindClampsToAStripEnd() {
        assertEquals(MarkHud.COMPASS_HALF_WIDTH, Math.abs(MarkHud.compassOffset(CAMERA, 0.1D, -20.0D)), 1.0E-6D);
    }

    @Test
    void targetToTheRightHasPositiveBearing() {
        assertEquals(90.0D, MarkHud.relativeYaw(CAMERA, -20.0D, 0.0D), 1.0E-9D);
    }

    @Test
    void onScreenTargetKeepsItsProjectedPoint() {
        double[] point = MarkHud.edgePoint(CAMERA, 0.0D, 64.0D, 20.0D, 320, 240);
        assertEquals(160.0D, point[0], 1.0E-6D);
        assertEquals(120.0D, point[1], 1.0E-6D);
    }

    @Test
    void offScreenTargetClampsInsideTheMargin() {
        double[] point = MarkHud.edgePoint(CAMERA, -40.0D, 64.0D, -1.0D, 320, 240);
        assertEquals(320 - MarkHud.EDGE_MARGIN, point[0], 1.0E-6D);
        assertTrue(point[1] >= MarkHud.EDGE_MARGIN && point[1] <= 240 - MarkHud.EDGE_MARGIN);
    }
}
