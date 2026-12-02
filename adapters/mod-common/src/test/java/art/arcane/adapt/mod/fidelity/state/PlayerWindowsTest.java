package art.arcane.adapt.mod.fidelity.state;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerWindowsTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Id BOW = Id.of("minecraft", "bow");

    @Test
    void aWindowLastsItsTicksAndThenCloses() {
        PlayerWindows table = new PlayerWindows();
        table.open(PLAYER, ClientStates.SWING_SPEED, 2.0D, null, 100, 10);

        assertEquals(2.0D, table.factor(PLAYER, ClientStates.SWING_SPEED, 109));
        assertEquals(1.0D, table.factor(PLAYER, ClientStates.SWING_SPEED, 110));
        assertNull(table.get(PLAYER, ClientStates.SWING_SPEED, 105));
    }

    @Test
    void aRespawnedPlayerWhoseClockRestartedIsOutsideTheWindow() {
        PlayerWindows table = new PlayerWindows();
        table.open(PLAYER, ClientStates.KEEP_SPRINT, 1.0D, null, 500, 100);

        assertFalse(table.active(PLAYER, ClientStates.KEEP_SPRINT, 3));
    }

    @Test
    void zeroTicksClosesAnOpenWindow() {
        PlayerWindows table = new PlayerWindows();
        table.open(PLAYER, ClientStates.SWING_SPEED, 0.5D, null, 0, 40);
        table.open(PLAYER, ClientStates.SWING_SPEED, 0.5D, null, 1, 0);

        assertFalse(table.active(PLAYER, ClientStates.SWING_SPEED, 2));
    }

    @Test
    void clearingUseTimeClosesEveryItemWindowButNotOtherKinds() {
        PlayerWindows table = new PlayerWindows();
        table.open(PLAYER, ClientStates.useKind(BOW), 2.0D, BOW, 0, 40);
        table.open(PLAYER, ClientStates.useKind(null), 2.0D, null, 0, 40);
        table.open(PLAYER, ClientStates.SWING_SPEED, 2.0D, null, 0, 40);

        table.closeAll(PLAYER, ClientStates.USE_TIME);

        assertFalse(table.active(PLAYER, ClientStates.useKind(BOW), 1));
        assertFalse(table.active(PLAYER, ClientStates.USE_TIME, 1));
        assertTrue(table.active(PLAYER, ClientStates.SWING_SPEED, 1));
    }

    @Test
    void useStepsCarryFractionsAcrossTicks() {
        PlayerWindows table = new PlayerWindows();
        table.open(PLAYER, ClientStates.USE_TIME, 1.5D, null, 0, 40);
        PlayerWindows.Window window = table.get(PLAYER, ClientStates.USE_TIME, 0);

        int total = 0;
        for (int tick = 0; tick < 10; tick++) {
            total += window.extraSteps();
        }

        assertEquals(5, total);
    }

    @Test
    void aSlowerUseHoldsTicksBack() {
        PlayerWindows table = new PlayerWindows();
        table.open(PLAYER, ClientStates.USE_TIME, 0.5D, null, 0, 40);
        PlayerWindows.Window window = table.get(PLAYER, ClientStates.USE_TIME, 0);

        int total = 0;
        for (int tick = 0; tick < 10; tick++) {
            total += window.extraSteps();
        }

        assertEquals(-5, total);
    }

    @Test
    void extraStepsNeverFinishAUseOnTheirOwn() {
        assertEquals(1, PlayerStates.remaining(3, 5));
        assertEquals(1, PlayerStates.remaining(1, 2));
        assertEquals(8, PlayerStates.remaining(10, 2));
        assertEquals(12, PlayerStates.remaining(10, -2));
    }
}
