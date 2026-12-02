package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.ui.RecordingDraw;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DetectionHudTest {
    @Test
    void eyeEasesOpenAndShutWithoutJumping() {
        DetectionHud hud = new DetectionHud();
        hud.advance(1_000L);
        hud.accept(FxArgs.builder().number(HudWidgets.VALUE, 1.0D).build());
        hud.advance(1_050L);
        float first = hud.open();
        hud.advance(1_100L);
        float second = hud.open();

        assertTrue(first > 0.0F && first < 0.2F);
        assertTrue(second > first);
        hud.advance(1_350L);
        hud.advance(1_600L);
        assertEquals(1.0F, hud.open());

        hud.accept(FxArgs.builder().number(HudWidgets.VALUE, 0.0D).build());
        hud.advance(1_650L);
        assertTrue(hud.open() > 0.9F && hud.open() < 1.0F);
    }

    @Test
    void sourceMissingFromAnUpdateFadesOutThenDrops() {
        DetectionHud hud = new DetectionHud();
        UUID husk = UUID.randomUUID();
        hud.advance(1_000L);
        hud.accept(FxArgs.builder().number(HudWidgets.VALUE, 0.5D).integer(HudWidgets.COUNT, 1)
                .entity(HudWidgets.SOURCE + 0, husk).vector(HudWidgets.AT + 0, new Vec3(0.0D, 0.0D, 5.0D))
                .number(HudWidgets.AWARE + 0, 0.5D).build());
        hud.advance(1_250L);
        assertEquals(1, hud.sources().size());
        assertEquals(0.5F, hud.sources().get(0).shown(), 1.0E-4F);

        hud.accept(FxArgs.builder().number(HudWidgets.VALUE, 0.0D).integer(HudWidgets.COUNT, 0).build());
        hud.advance(1_300L);
        assertEquals(1, hud.sources().size());
        hud.advance(1_550L);
        assertTrue(hud.sources().isEmpty());
    }

    @Test
    void clearFadesTheWholeHudAway() {
        DetectionHud hud = new DetectionHud();
        hud.advance(1_000L);
        hud.accept(FxArgs.builder().number(HudWidgets.VALUE, 0.0D).build());
        hud.advance(1_250L);
        assertEquals(1.0F, hud.alpha());
        hud.clear();
        hud.advance(1_300L);
        assertTrue(hud.alpha() > 0.0F && hud.alpha() < 1.0F);
        hud.advance(1_550L);
        assertTrue(hud.idle());
    }

    @Test
    void bearingIsZeroAheadPositiveRightAndHalfTurnBehind() {
        assertEquals(0.0D, DetectionHud.bearing(0.0D, 0.0D, 0.0F, 0.0D, 5.0D), 1.0E-6D);
        assertEquals(90.0D, DetectionHud.bearing(0.0D, 0.0D, 0.0F, -5.0D, 0.0D), 1.0E-6D);
        assertEquals(-90.0D, DetectionHud.bearing(0.0D, 0.0D, 0.0F, 5.0D, 0.0D), 1.0E-6D);
        assertEquals(180.0D, Math.abs(DetectionHud.bearing(0.0D, 0.0D, 0.0F, 0.0D, -5.0D)), 1.0E-6D);
        assertEquals(0.0D, DetectionHud.bearing(0.0D, 0.0D, 90.0F, -5.0D, 0.0D), 1.0E-6D);
    }

    @Test
    void wedgeDrawsOnlyOnTheEdgeItPointsAt() {
        RecordingDraw draw = new RecordingDraw();
        DetectionHud.wedge(draw, 90.0D, 0.8F);
        assertTrue(!draw.calls().isEmpty());
        for (String call : draw.calls()) {
            String[] parts = call.split(" ")[1].split(",");
            assertTrue(Integer.parseInt(parts[0]) >= draw.width() / 2, call);
        }
        assertEquals(1.0F, DetectionHud.weight(30.0D, 30.0D));
        assertEquals(0.0F, DetectionHud.weight(30.0D, 30.0D + 180.0D));
    }

    @Test
    void wedgeTowardACornerCoversEachPointOnce() {
        for (double bearing = -180.0D; bearing < 180.0D; bearing += 5.0D) {
            RecordingDraw draw = new RecordingDraw();
            DetectionHud.wedge(draw, bearing, 1.0F);
            int[] covered = new int[draw.width() * draw.height()];
            for (String call : draw.calls()) {
                String[] parts = call.split(" ")[1].split(",");
                for (int y = Integer.parseInt(parts[1]); y < Integer.parseInt(parts[3]); y++) {
                    for (int x = Integer.parseInt(parts[0]); x < Integer.parseInt(parts[2]); x++) {
                        covered[y * draw.width() + x]++;
                        assertEquals(1, covered[y * draw.width() + x], "bearing " + bearing + " at " + x + "," + y);
                    }
                }
            }
        }
    }

    @Test
    void wedgeCostStaysBoundedOnALargeScreen() {
        for (double bearing = -180.0D; bearing < 180.0D; bearing += 15.0D) {
            RecordingDraw draw = new RecordingDraw(1280, 800);
            DetectionHud.wedge(draw, bearing, 1.0F);
            assertTrue(draw.calls().size() <= 900, "bearing " + bearing + " drew " + draw.calls().size());
        }
    }

    @Test
    void wedgeSpreadsItsFillsOverShortLayers() {
        RecordingDraw draw = new RecordingDraw(1280, 800);
        DetectionHud.wedge(draw, 45.0D, 1.0F);
        int previous = 0;
        for (int at : draw.layers()) {
            assertTrue(at - previous <= DetectionHud.FILLS_PER_LAYER + 24, "layer of " + (at - previous));
            previous = at;
        }
        assertTrue(draw.calls().size() - previous <= DetectionHud.FILLS_PER_LAYER + 24);
        assertTrue(draw.layers().size() > 1);
    }

    @Test
    void eyeShutDrawsLidAndLashesAndOpenDrawsAnIris() {
        RecordingDraw shut = new RecordingDraw();
        DetectionHud.eye(shut, 100, 100, 0.0F, 1.0F);
        RecordingDraw open = new RecordingDraw();
        DetectionHud.eye(open, 100, 100, 1.0F, 1.0F);
        assertEquals(15 + 3, shut.calls().size());
        assertTrue(open.calls().size() > shut.calls().size());
    }
}
