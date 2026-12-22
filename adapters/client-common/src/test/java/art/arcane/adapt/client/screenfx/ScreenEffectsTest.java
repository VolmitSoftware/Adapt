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
        effects.start(new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 0.5F, 4, 2, 2, FxFrame.NO_COLOR), 0L);

        assertEquals(0.25F, effects.intensity(ScreenClient.VIGNETTE, 100L), DELTA);
        assertEquals(0.5F, effects.intensity(ScreenClient.VIGNETTE, 250L), DELTA);
        assertEquals(0.25F, effects.intensity(ScreenClient.VIGNETTE, 350L), DELTA);
        assertEquals(0.0F, effects.intensity(ScreenClient.VIGNETTE, 400L), DELTA);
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

        assertEquals(0.6F, effects.intensity(ScreenClient.VIGNETTE, 1_000L), DELTA);
        assertEquals(0.8F, effects.intensity(ScreenClient.VIGNETTE, 1_150L), DELTA);
        assertEquals(0xD63030, effects.color(ScreenClient.VIGNETTE, 0, 1_150L));
        assertEquals(2, effects.shown(1_150L).size());
        assertEquals(0.6F, effects.intensity(ScreenClient.VIGNETTE, 2_000L), DELTA);
        assertEquals(1, effects.shown(2_000L).size());
        assertEquals(0, effects.color(ScreenClient.VIGNETTE, 0, 2_000L));
    }

    @Test
    void aPulseSentWithNoFadeInStillRisesOverThreeTicks() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.6F, 0, 0, 6, FxFrame.NO_COLOR), 0L);

        assertEquals(0.0F, effects.intensity(ScreenClient.EDGE_TINT, 0L), DELTA);
        assertEquals(0.2F, effects.intensity(ScreenClient.EDGE_TINT, 50L), DELTA);
        assertEquals(0.6F, effects.intensity(ScreenClient.EDGE_TINT, 150L), DELTA);
        assertEquals(0.3F, effects.intensity(ScreenClient.EDGE_TINT, 300L), DELTA);
        assertEquals(0.0F, effects.intensity(ScreenClient.EDGE_TINT, 450L), DELTA);
    }

    @Test
    void aHeldEffectSentWithNoFadeInStillRisesOverThreeTicks() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 0.9F, 0, -1, 4, FxFrame.NO_COLOR), 0L);

        assertEquals(0.3F, effects.intensity(ScreenClient.VIGNETTE, 50L), DELTA);
        assertEquals(0.9F, effects.intensity(ScreenClient.VIGNETTE, 150L), DELTA);
    }

    @Test
    void aRepeatOfTheSamePulseWithinTenTicksIsDropped() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.4F, 3, 0, 10, FxFrame.NO_COLOR), 0L);
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.4F, 3, 0, 10, FxFrame.NO_COLOR), 200L);

        assertEquals(0.4F * 0.7F, effects.intensity(ScreenClient.EDGE_TINT, 300L), DELTA);

        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.3F, 3, 0, 10, FxFrame.NO_COLOR), 499L);
        assertEquals(0.4F * 0.3F, effects.intensity(ScreenClient.EDGE_TINT, 500L), DELTA);
    }

    @Test
    void aPulseInAnotherColourWithinTenTicksTakesOverFromTheCurrentLevel() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 0.5F, 3, 0, 10, 0x202028), 0L);
        effects.start(new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 0.8F, 3, 0, 10, 0xD63030), 250L);

        assertEquals(0xD63030, effects.color(ScreenClient.VIGNETTE, 0, 300L));
        assertEquals(0.8F, effects.intensity(ScreenClient.VIGNETTE, 400L), DELTA);
    }

    @Test
    void aStrongerPulseOfTheSameColourWithinTenTicksIsShown() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.4F, 3, 0, 10, FxFrame.NO_COLOR), 0L);
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 1.0F, 3, 0, 10, FxFrame.NO_COLOR), 200L);

        assertEquals(1.0F, effects.intensity(ScreenClient.EDGE_TINT, 350L), DELTA);
    }

    @Test
    void aLongHoldAfterAShortPulseOfAnotherColourKeepsTheWindowShowing() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.3F, 3, 0, 6, 0x6A8F3A), 0L);
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.25F, 4, 40, 8, 0xC8963C), 150L);

        assertEquals(0xC8963C, effects.color(ScreenClient.EDGE_TINT, 0, 1_500L));
        assertEquals(0.25F, effects.intensity(ScreenClient.EDGE_TINT, 2_000L), DELTA);
    }

    @Test
    void aResendThatHoldsLongerThanTheRunningPulseExtendsIt() {
        ScreenEffects effects = new ScreenEffects();
        FxFrame.ScreenFx window = new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.25F, 4, 20, 8, 0xC8963C);
        effects.start(window, 0L);
        effects.start(window, 250L);

        assertEquals(0.25F, effects.intensity(ScreenClient.EDGE_TINT, 1_400L), DELTA);
    }

    @Test
    void aPulseTenTicksAfterTheLastIsShown() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.4F, 3, 0, 10, FxFrame.NO_COLOR), 0L);
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 1.0F, 3, 0, 10, 0x00FF00), 500L);

        assertEquals(1.0F, effects.intensity(ScreenClient.EDGE_TINT, 650L), DELTA);
        assertEquals(0x00FF00, effects.color(ScreenClient.EDGE_TINT, 0, 650L));
    }

    @Test
    void theSpacingIsKeptPerEffect() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.4F, 3, 0, 10, FxFrame.NO_COLOR), 0L);
        effects.start(new FxFrame.ScreenFx(ScreenClient.VIGNETTE, 0.5F, 3, 0, 10, FxFrame.NO_COLOR), 50L);

        assertEquals(0.5F, effects.intensity(ScreenClient.VIGNETTE, 200L), DELTA);
    }

    @Test
    void theSpacingOutlastsAPulseThatHasAlreadyEnded() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.4F, 3, 0, 1, FxFrame.NO_COLOR), 0L);
        assertEquals(0.0F, effects.intensity(ScreenClient.EDGE_TINT, 300L), DELTA);

        effects.start(new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.4F, 3, 0, 1, FxFrame.NO_COLOR), 300L);
        assertEquals(0.0F, effects.intensity(ScreenClient.EDGE_TINT, 450L), DELTA);
    }

    @Test
    void aResendAtFullStrengthKeepsTheLevelAndExtendsTheHold() {
        ScreenEffects effects = new ScreenEffects();
        FxFrame.ScreenFx tint = new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.25F, 4, 20, 8, 0xC8963C);
        effects.start(tint, 0L);
        assertEquals(0.25F, effects.intensity(ScreenClient.EDGE_TINT, 1_000L), DELTA);

        effects.start(tint, 1_000L);
        for (long now = 1_000L; now <= 2_200L; now += 50L) {
            assertEquals(0.25F, effects.intensity(ScreenClient.EDGE_TINT, now), DELTA);
        }
        assertEquals(0.125F, effects.intensity(ScreenClient.EDGE_TINT, 2_400L), DELTA);
        assertEquals(0.0F, effects.intensity(ScreenClient.EDGE_TINT, 2_600L), DELTA);
        assertTrue(effects.active().isEmpty());
    }

    @Test
    void aResendDuringFadeOutRisesFromTheCurrentLevel() {
        ScreenEffects effects = new ScreenEffects();
        FxFrame.ScreenFx tint = new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.4F, 4, 20, 8, FxFrame.NO_COLOR);
        effects.start(tint, 0L);
        effects.start(tint, 1_400L);

        assertEquals(0.2F, effects.intensity(ScreenClient.EDGE_TINT, 1_400L), DELTA);
        assertEquals(0.3F, effects.intensity(ScreenClient.EDGE_TINT, 1_500L), DELTA);
        assertEquals(0.4F, effects.intensity(ScreenClient.EDGE_TINT, 1_600L), DELTA);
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

        ScreenOverlay.draw(draw, effects, 1_000L);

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
