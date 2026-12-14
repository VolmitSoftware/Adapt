package art.arcane.adapt.client.layer;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Client scale tweens: frames between ticks blend the two values around them, the last value holds until the synced
 * scale arrives, and a tween that replaces another starts from what was on screen.
 */
class EntityTweenClientTest {
    @AfterEach
    void clear() {
        EntityTweenClient.reset();
    }

    @Test
    void framesBetweenTicksBlendTheValuesAroundThem() {
        float[] curve = {0.4F, 0.6F, 1.0F};

        assertEquals(0.4F, EntityTweenClient.blend(curve, 0.0F, 0.0F));
        assertEquals(0.5F, EntityTweenClient.blend(curve, 0.0F, 0.5F), 1.0E-6F);
        assertEquals(0.7F, EntityTweenClient.blend(curve, 0.0F, 1.25F), 1.0E-6F);
        assertEquals(1.0F, EntityTweenClient.blend(curve, 0.0F, 9.0F));
        assertEquals(0.6F, EntityTweenClient.blend(curve, 0.2F, 0.0F), 1.0E-6F);
        assertEquals(1.0F, EntityTweenClient.blend(curve, 0.2F, 2.0F));
    }

    @Test
    void theLastValueHoldsUntilTheSyncedScaleArrives() {
        EntityTweenClient.accept(new FxFrame.EntityTween(7, List.of(0.36F, 0.7F, 1.0F)));

        assertEquals(0.53F, EntityTweenClient.scale(7, 0.36F, 0.5F), 1.0E-6F);
        assertEquals(0.36F, EntityTweenClient.scale(8, 0.36F, 0.5F));
        EntityTweenClient.tick();
        EntityTweenClient.tick();
        assertEquals(1.0F, EntityTweenClient.scale(7, 0.5F, 0.0F));
        assertEquals(1.0F, EntityTweenClient.scale(7, 1.0F, 0.0F));
        assertEquals(0.36F, EntityTweenClient.scale(7, 0.36F, 0.0F));
    }

    @Test
    void aReplacingTweenStartsFromWhatWasOnScreen() {
        EntityTweenClient.accept(new FxFrame.EntityTween(3, List.of(1.0F, 2.0F, 3.0F, 4.0F, 5.0F)));
        EntityTweenClient.tick();
        EntityTweenClient.tick();
        float shown = EntityTweenClient.scale(3, 1.0F, 0.0F);
        EntityTweenClient.accept(new FxFrame.EntityTween(3, List.of(2.5F, 2.0F, 1.0F)));

        assertEquals(3.0F, shown);
        assertEquals(3.0F, EntityTweenClient.scale(3, 1.0F, 0.0F), 1.0E-6F);
    }

    @Test
    void anAbandonedTweenIsDroppedAfterItsSettleWindow() {
        EntityTweenClient.accept(new FxFrame.EntityTween(5, List.of(1.0F, 2.0F)));
        for (int tick = 0; tick < 50; tick++) {
            EntityTweenClient.tick();
        }

        assertEquals(1.0F, EntityTweenClient.scale(5, 1.0F, 0.0F));
    }
}
