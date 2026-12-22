package art.arcane.adapt.client.fx.cues;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A cue's fallback draws only for the clients that did not draw the cue: through the emitter it is handed, an emitter or
 * timeline it opens, or a display whose audience is {@code DisplayRig::fallbackViewer}. A display for everyone, or a cue
 * started inside a fallback, reaches the clients that drew the cue as well.
 */
class FallbackLeakTest {
    @Test
    void noFallbackReachesTheClientsThatDrewTheCue() {
        List<String> leaks = CueSources.read().fallbackLeaks();

        assertTrue(leaks.isEmpty(), leaks.size() + " cue fallbacks open a display for everyone or start a cue of their "
                + "own; use GearRigs.FALLBACK, DisplayRig::fallbackViewer or the handed emitter:\n" + String.join("\n", leaks));
    }
}
