package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.hud.HudVanilla;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscoveryHudTest {
    private static final int PANEL_HEIGHT = 46;
    private static final double[] NONE = new double[0];

    @Test
    void notesShowTheBankedDamageInPoints() {
        assertEquals("+0.15", DiscoveryHud.damageBonus(.15));
        assertEquals("+0.3", DiscoveryHud.damageBonus(.15 * 2));
        assertEquals("+1", DiscoveryHud.damageBonus(1));
        assertEquals("", DiscoveryHud.damageBonus(0));
        assertEquals("", DiscoveryHud.damageBonus(Double.NaN));
    }

    @Test
    void notesSitJustAboveTheMiddleOnTallScreens() {
        assertEquals(270 / 2 - PANEL_HEIGHT - 8, DiscoveryHud.notesTop(480, 270, NONE, 0));
        assertEquals(360 / 2 - PANEL_HEIGHT - 8, DiscoveryHud.notesTop(640, 360, NONE, 0));
    }

    @Test
    void notesStayAboveChatAtEveryCommonGuiScale() {
        int[][] screens = {{1920, 1080}, {2560, 1440}, {1280, 720}, {1366, 768}, {854, 480}, {3840, 2160}};
        for (int[] screen : screens) {
            for (int scale = 1; scale <= 6; scale++) {
                int width = screen[0] / scale;
                int height = screen[1] / scale;
                if (width < 320 || height < 200) {
                    continue;
                }
                int top = DiscoveryHud.notesTop(width, height, NONE, 0);
                assertTrue(top >= 0, screen[0] + "x" + screen[1] + " @" + scale);
                assertTrue(top + PANEL_HEIGHT <= height - HudVanilla.CHAT_RISE, screen[0] + "x" + screen[1] + " @" + scale + " top " + top);
            }
        }
    }

    @Test
    void notesMoveOffAGlyphColumnAtTheLeftEdge() {
        double[] glyphs = {4, 62, 20, 20, 4, 84, 20, 20};
        int top = DiscoveryHud.notesTop(480, 270, glyphs, 2);
        assertTrue(top >= 84 + 20 + 4 || top + PANEL_HEIGHT + 4 <= 62, "top " + top);
    }

    @Test
    void notesIgnoreBoxesAwayFromTheLeftEdge() {
        double[] glyphs = {230, 120, 20, 20};
        assertEquals(270 / 2 - PANEL_HEIGHT - 8, DiscoveryHud.notesTop(480, 270, glyphs, 1));
    }

    @Test
    void theCompassAndBannerKeepTheirTopWhenNothingIsInTheWay() {
        assertEquals(52, DiscoveryHud.clearTop(240, 160, 38, 52, 120, NONE, 0));
    }

    @Test
    void theCompassAndBannerMoveDownOffAHudBox() {
        double[] toast = {250.0D, 50.0D, 100.0D, 20.0D};
        int top = DiscoveryHud.clearTop(240, 160, 38, 52, 120, toast, 1);
        assertEquals(74, top);
    }

    @Test
    void theCompassNarrowsToClearTheToastsOnSmallScreens() {
        assertEquals(80, DiscoveryHud.compassHalf(640));
        assertEquals(49, DiscoveryHud.compassHalf(427));
        assertEquals(40, DiscoveryHud.compassHalf(320));
    }
}
