package art.arcane.adapt.client.ui.kit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiFrameClockTest {
    @Test
    void framesInsideOneTickAdvanceByTheirPartialTick() {
        UiFrameClock clock = new UiFrameClock();
        clock.tick();
        clock.frame(0.0F);
        long first = clock.millis();
        clock.frame(1.0F / 3.0F);
        long second = clock.millis();
        clock.frame(2.0F / 3.0F);
        long third = clock.millis();

        assertEquals(50L, first);
        assertEquals(67L, second);
        assertEquals(83L, third);
    }

    @Test
    void aTickMovesTimeOnByFiftyMillis() {
        UiFrameClock clock = new UiFrameClock();
        clock.tick();
        clock.tick();
        clock.frame(0.5F);

        assertEquals(125L, clock.millis());
    }

    @Test
    void timeNeverRunsBackwardsWhenTheNextTickStartsBelowTheLastPartial() {
        UiFrameClock clock = new UiFrameClock();
        clock.frame(0.9F);
        long late = clock.millis();
        clock.frame(0.2F);

        assertTrue(clock.millis() >= late);
    }

    @Test
    void badPartialTicksAreClamped() {
        UiFrameClock clock = new UiFrameClock();
        clock.frame(Float.NaN);
        assertEquals(0L, clock.millis());
        clock.frame(7.0F);
        assertEquals(50L, clock.millis());
    }

    @Test
    void openingAnimationProgressesBetweenTicks() {
        UiFrameClock clock = new UiFrameClock();
        UiMotion motion = new UiMotion(clock::millis, false);
        clock.frame(0.0F);
        long start = motion.now();
        clock.frame(0.5F);
        float halfway = motion.progress(start, 100L);

        assertTrue(halfway > 0.0F && halfway < 1.0F, "progress " + halfway);
    }
}
