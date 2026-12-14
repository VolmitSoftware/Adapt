package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.ui.kit.KitScreen;
import art.arcane.adapt.client.ui.kit.UiMotion;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GolemStageMotionTest {
    private static final int[] SLOTS = {3, 4, 5};

    private final AtomicLong clock = new AtomicLong(1_000L);
    private final GolemStageMotion motion = new GolemStageMotion(new UiMotion(clock::get, false));
    private final Map<Integer, Object> held = new HashMap<>();

    @Test
    void openRunsFromTheFirstFrameAndEndsAtTheKitOpenLength() {
        assertEquals(0.0F, motion.open());
        clock.addAndGet(KitScreen.OPEN_MILLIS / 2);
        float half = motion.open();
        assertTrue(half > 0.5F && half < 1.0F, "eased out: " + half);
        clock.addAndGet(KitScreen.OPEN_MILLIS / 2);
        assertEquals(1.0F, motion.open());
    }

    @Test
    void healthStartsOnTheValueThenGlidesWithoutSteps() {
        assertEquals(40.0, motion.health(40L));
        double previous = 40.0;
        for (int frame = 0; frame < 60; frame++) {
            clock.addAndGet(8L);
            double shown = motion.health(20L);
            assertTrue(shown < previous && shown >= 20.0, "frame " + frame + ": " + shown);
            assertTrue(previous - shown < 2.0, "no jump at frame " + frame);
            previous = shown;
        }
        assertTrue(previous - 20.0 < 2.0);
    }

    @Test
    void healthSnapsWhenMotionIsReduced() {
        GolemStageMotion reduced = new GolemStageMotion(new UiMotion(clock::get, true));
        reduced.health(40L);
        clock.addAndGet(8L);
        assertEquals(12.0, reduced.health(12L));
    }

    @Test
    void anItemLandingAfterTheOpenPulsesItsSlotOnly() {
        openFully();
        held.put(4, "core");
        motion.track(SLOTS, held::get);
        assertEquals(0.0F, motion.pulse(4));
        assertEquals(-1.0F, motion.pulse(3));
        clock.addAndGet(GolemStageMotion.PULSE_MILLIS / 2);
        assertEquals(0.5F, motion.pulse(4), 0.001F);
        clock.addAndGet(GolemStageMotion.PULSE_MILLIS);
        assertEquals(-1.0F, motion.pulse(4));
    }

    @Test
    void theServerFillingTheWindowDoesNotPulse() {
        held.put(3, "rune");
        motion.track(SLOTS, held::get);
        held.put(4, "core");
        motion.track(SLOTS, held::get);
        assertEquals(-1.0F, motion.pulse(4), "during the open");
        clock.addAndGet(KitScreen.OPEN_MILLIS);
        held.put(5, "filter");
        held.put(3, "other");
        motion.track(SLOTS, held::get);
        assertEquals(-1.0F, motion.pulse(5), "two slots at once");
        assertEquals(-1.0F, motion.pulse(3));
    }

    @Test
    void takingAnItemOutOrRebasingDoesNotPulse() {
        held.put(4, "core");
        openFully();
        held.remove(4);
        motion.track(SLOTS, held::get);
        assertEquals(-1.0F, motion.pulse(4));
        motion.rebase();
        held.put(4, "core");
        motion.track(SLOTS, held::get);
        assertEquals(-1.0F, motion.pulse(4));
    }

    @Test
    void hoverFadesInAndOutOverNinetyMillis() {
        assertEquals(0.0F, motion.hover(7, true));
        clock.addAndGet(GolemStageMotion.HOVER_MILLIS);
        assertEquals(1.0F, motion.hover(7, true));
        assertEquals(1.0F, motion.hover(7, false));
        clock.addAndGet(GolemStageMotion.HOVER_MILLIS / 2);
        float leaving = motion.hover(7, false);
        assertTrue(leaving > 0.0F && leaving < 0.5F, "eased out: " + leaving);
        clock.addAndGet(GolemStageMotion.HOVER_MILLIS);
        assertEquals(0.0F, motion.hover(7, false));
    }

    private void openFully() {
        motion.track(SLOTS, held::get);
        clock.addAndGet(KitScreen.OPEN_MILLIS);
        motion.track(SLOTS, held::get);
    }
}
