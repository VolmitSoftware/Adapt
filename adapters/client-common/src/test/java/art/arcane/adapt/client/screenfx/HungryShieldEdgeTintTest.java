package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Hungry Shield and Iron Stomach resend a held amber edge (fade in 4, hold 20, fade out 8) on every paid hit. */
class HungryShieldEdgeTintTest {
    private static final float DELTA = 0.001F;
    private static final int AMBER = 0xD28C28;

    private static FxFrame.ScreenFx amber() {
        return new FxFrame.ScreenFx(ScreenClient.EDGE_TINT, 0.25F, 4, 20, 8, AMBER);
    }

    @Test
    void aResendAtFullStrengthKeepsTheLevelAndExtendsTheHold() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(amber(), 0L);
        assertEquals(0.25F, effects.intensity(ScreenClient.EDGE_TINT, 900L), DELTA);

        effects.start(amber(), 1_000L);
        assertEquals(AMBER, effects.color(ScreenClient.EDGE_TINT, 0, 1_500L));
        for (long now = 1_000L; now <= 2_200L; now += 50L) {
            assertEquals(0.25F, effects.intensity(ScreenClient.EDGE_TINT, now), DELTA, "steady at " + now);
        }
        assertTrue(effects.intensity(ScreenClient.EDGE_TINT, 2_300L) < 0.25F);
        assertEquals(0.0F, effects.intensity(ScreenClient.EDGE_TINT, 1_000L + 32 * 50L), DELTA);
    }

    @Test
    void aResendDuringTheFadeOutRisesFromTheCurrentLevel() {
        ScreenEffects effects = new ScreenEffects();
        effects.start(amber(), 0L);
        float fading = effects.intensity(ScreenClient.EDGE_TINT, 1_400L);
        assertTrue(fading > 0.0F && fading < 0.25F);

        effects.start(amber(), 1_400L);

        assertEquals(fading, effects.intensity(ScreenClient.EDGE_TINT, 1_400L), DELTA);
        assertTrue(effects.intensity(ScreenClient.EDGE_TINT, 1_450L) > fading);
        assertEquals(0.25F, effects.intensity(ScreenClient.EDGE_TINT, 1_600L), DELTA);
    }
}
