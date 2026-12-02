package art.arcane.adapt.mod.fidelity.motion;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoveToleranceTest {
    private static final int BODY = 11;
    private static final int WORLD = 22;

    @Test
    void allowsMovesWithinReachUntilTheWindowEnds() {
        UUID player = UUID.randomUUID();
        assertFalse(MoveTolerance.allows(player, BODY, WORLD, 100, 1.0D));
        MoveTolerance.open(player, BODY, WORLD, 100, 12.5D);
        assertTrue(MoveTolerance.allows(player, BODY, WORLD, 100, 12.0D));
        assertFalse(MoveTolerance.allows(player, BODY, WORLD, 100, 13.0D));
        assertTrue(MoveTolerance.allows(player, BODY, WORLD, 100 + MoveTolerance.WINDOW_TICKS, 12.0D));
        assertFalse(MoveTolerance.allows(player, BODY, WORLD, 101 + MoveTolerance.WINDOW_TICKS, 12.0D));
        assertFalse(MoveTolerance.allows(player, BODY, WORLD, 100, 12.0D));
    }

    @Test
    void aNewBodyAnotherWorldOrAnEarlierClockGetsNoTolerance() {
        UUID player = UUID.randomUUID();
        MoveTolerance.open(player, BODY, WORLD, 100, 12.0D);
        assertFalse(MoveTolerance.allows(player, BODY + 1, WORLD, 101, 1.0D));
        MoveTolerance.open(player, BODY, WORLD, 100, 12.0D);
        assertFalse(MoveTolerance.allows(player, BODY, WORLD + 1, 101, 1.0D));
        MoveTolerance.open(player, BODY, WORLD, 100, 12.0D);
        assertFalse(MoveTolerance.allows(player, BODY, WORLD, 99, 1.0D));
    }

    @Test
    void anActThatMovesNothingOpensNothing() {
        UUID player = UUID.randomUUID();
        MoveTolerance.open(player, BODY, WORLD, 100, 0.0D);
        assertFalse(MoveTolerance.allows(player, BODY, WORLD, 100, 0.0D));
    }

    @Test
    void laterSmallActsDoNotKeepAnEarlierReachAlive() {
        UUID player = UUID.randomUUID();
        MoveTolerance.open(player, BODY, WORLD, 100, 12.0D);
        for (int tick = 101; tick <= 100 + MoveTolerance.WINDOW_TICKS * 3; tick++) {
            MoveTolerance.open(player, BODY, WORLD, tick, 1.0D);
        }
        int late = 101 + MoveTolerance.WINDOW_TICKS * 3;
        assertFalse(MoveTolerance.allows(player, BODY, WORLD, late, 5.0D));
        assertTrue(MoveTolerance.allows(player, BODY, WORLD, late, 1.0D));
    }

    @Test
    void closeEndsEveryWindow() {
        UUID player = UUID.randomUUID();
        MoveTolerance.open(player, BODY, WORLD, 100, 12.0D);
        MoveTolerance.close(player);
        assertFalse(MoveTolerance.allows(player, BODY, WORLD, 100, 1.0D));
    }
}
