package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.client.ui.RecordingDraw;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenOverlayTest {
    @Test
    void edgeCostStaysBoundedOnALargeScreen() {
        RecordingDraw draw = new RecordingDraw(1280, 800);
        ScreenOverlay.edges(draw, 0x1A1428, 1.0F, 0.36F);
        assertTrue(draw.calls().size() <= 4 * 48, "drew " + draw.calls().size());
        assertTrue(draw.calls().size() >= 4 * 24, "drew " + draw.calls().size());
    }
}
