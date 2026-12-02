package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.ui.RecordingDraw;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenEffectsTest {
    private static final float DELTA = 0.001F;

    @Test
    void anEffectFadesInHoldsAndFadesOut() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 0.5F, 2, 2, 2, FxFrame.NO_COLOR), 0L);

        assertEquals(0.25F, effects.intensity(ScreenClient.VIGNETTE, 50L), DELTA);
        assertEquals(0.5F, effects.intensity(ScreenClient.VIGNETTE, 150L), DELTA);
        assertEquals(0.25F, effects.intensity(ScreenClient.VIGNETTE, 250L), DELTA);
        assertEquals(0.0F, effects.intensity(ScreenClient.VIGNETTE, 300L), DELTA);
        assertTrue(effects.active().isEmpty());
    }

    @Test
    void aHeldEffectRunsUntilStoppedThenFadesFromWhereItWas() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 1.0F, 4, -1, 4, 0x223344), 0L);

        assertEquals(1.0F, effects.intensity(ScreenClient.EDGE_TINT, 10_000L), DELTA);
        effects.stop(ScreenClient.EDGE_TINT, 10_000L);
        assertEquals(0.5F, effects.intensity(ScreenClient.EDGE_TINT, 10_100L), DELTA);
        assertEquals(0x223344, effects.color(ScreenClient.EDGE_TINT, 0, 10_100L));
        assertEquals(0.0F, effects.intensity(ScreenClient.EDGE_TINT, 10_200L), DELTA);
    }

    @Test
    void aHeldEffectSentAgainKeepsItsLevelInsteadOfFadingInFromNothing() {
        ScreenEffects effects = new ScreenEffects();
        FxFrame.ScreenFx held = new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 0.6F, 10, -1, 12, FxFrame.NO_COLOR);
        effects.start(held, 0L);
        assertEquals(0.6F, effects.intensity(ScreenClient.VIGNETTE, 1_000L), DELTA);

        for (long now = 1_000L; now <= 3_000L; now += 50L) {
            effects.start(held, now);
            assertEquals(0.6F, effects.intensity(ScreenClient.VIGNETTE, now + 25L), DELTA);
        }
    }

    @Test
    void aHeldEffectSentHalfwayThroughItsFadeInCarriesOnFromWhereItWas() {
        ScreenEffects effects = new ScreenEffects();
        FxFrame.ScreenFx held = new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 1.0F, 4, -1, 4, FxFrame.NO_COLOR);
        effects.start(held, 0L);
        effects.start(held, 100L);

        assertEquals(0.5F, effects.intensity(ScreenClient.VIGNETTE, 100L), DELTA);
        assertEquals(1.0F, effects.intensity(ScreenClient.VIGNETTE, 300L), DELTA);
    }

    @Test
    void aStoppedEffectSentAgainRisesFromItsFadingLevel() {
        ScreenEffects effects = new ScreenEffects();
        FxFrame.ScreenFx held = new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 1.0F, 4, -1, 4, FxFrame.NO_COLOR);
        effects.start(held, 0L);
        effects.stop(ScreenClient.VIGNETTE, 1_000L);
        effects.start(held, 1_100L);

        assertEquals(0.5F, effects.intensity(ScreenClient.VIGNETTE, 1_100L), DELTA);
        assertEquals(1.0F, effects.intensity(ScreenClient.VIGNETTE, 1_400L), DELTA);
    }

    @Test
    void aPulseShowsOverAHeldEffectAndLeavesItRunning() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 0.6F, 0, -1, 4, FxFrame.NO_COLOR), 0L);
        effects.start(new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 0.8F, 0, 0, 10, 0xD63030), 1_000L);

        assertEquals(0.8F, effects.intensity(ScreenClient.VIGNETTE, 1_000L), DELTA);
        assertEquals(0xD63030, effects.color(ScreenClient.VIGNETTE, 0, 1_000L));
        assertEquals(2, effects.shown(1_000L).size());
        assertEquals(0.6F, effects.intensity(ScreenClient.VIGNETTE, 2_000L), DELTA);
        assertEquals(1, effects.shown(2_000L).size());
        assertEquals(0, effects.color(ScreenClient.VIGNETTE, 0, 2_000L));
    }

    @Test
    void theVeiledViewFadesInHoldsAndFadesOutWithTheVeilWhateverTheTickRate() {
        ScreenEffects effects = new ScreenEffects();
        for (long now = 0L; now <= 5_000L; now += 50L) {
            ScreenClient.follow(effects, true, now);
        }
        assertEquals(0.5F, effects.intensity(ScreenClient.VEIL, 250L), DELTA);
        assertEquals(1.0F, effects.intensity(ScreenClient.VEIL, 5_000L), DELTA);

        ScreenClient.follow(effects, false, 5_000L);
        ScreenClient.follow(effects, false, 5_050L);
        assertEquals(0.5F, effects.intensity(ScreenClient.VEIL, 5_350L), DELTA);
        assertEquals(0.0F, effects.intensity(ScreenClient.VEIL, 5_700L), DELTA);
    }

    @Test
    void theVeiledViewShadesOnlyAThinBandAtEveryEdge() {
        ScreenEffects effects = new ScreenEffects();
        ScreenClient.follow(effects, true, 0L);
        RecordingDraw draw = new RecordingDraw();

        ScreenOverlay.draw(draw, effects, 10_000L);

        assertTrue(draw.calls().size() > 4 * 30);
        assertTrue(draw.calls().size() <= 4 * 240 / 5);
        assertTrue(draw.calls().get(0).startsWith("fill 0,0,320,1 "));
    }

    @Test
    void aVignetteDrawsBandsFromEveryEdge() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 1.0F, 0, -1, 0, FxFrame.NO_COLOR), 0L);
        RecordingDraw draw = new RecordingDraw();

        ScreenOverlay.draw(draw, effects, 0L);

        assertTrue(draw.calls().size() > 4 * 30);
        assertTrue(draw.calls().size() <= 4 * 48);
        assertEquals(0, draw.calls().size() % 4);
        assertTrue(draw.calls().get(0).startsWith("fill 0,0,320,2 "));
        assertTrue(draw.calls().get(2).startsWith("fill 0,0,2,240 "));
    }

    @Test
    void noEffectCoversTheMiddleOfTheScreen() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 1.0F, 0, -1, 0, FxFrame.NO_COLOR), 0L);
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 1.0F, 0, -1, 0, FxFrame.NO_COLOR), 0L);
        effects.start(new FxFrame.ScreenFx(Id.adapt("screen/fog"), 1.0F, 0, -1, 0, 0xC8501E), 0L);
        effects.start(new FxFrame.ScreenFx(Id.adapt("screen/flash"), 1.0F, 0, -1, 0, FxFrame.NO_COLOR), 0L);
        ScreenClient.follow(effects, true, 0L);
        RecordingDraw draw = new RecordingDraw();

        ScreenOverlay.draw(draw, effects, 10_000L);

        assertTrue(!draw.calls().isEmpty());
        for (String call : draw.calls()) {
            String[] corners = call.split(" ")[1].split(",");
            boolean coversMiddle = Integer.parseInt(corners[0]) <= 160 && Integer.parseInt(corners[2]) > 160
                    && Integer.parseInt(corners[1]) <= 120 && Integer.parseInt(corners[3]) > 120;
            assertTrue(!coversMiddle, call);
        }
    }
}
