package art.arcane.adapt.mod.fidelity.hold;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HoldViewersTest {
    private static final UUID HELD = new UUID(0L, 1L);
    private static final UUID WATCHER = new UUID(0L, 2L);
    private static final UUID NEW_WORLD = new UUID(0L, 3L);

    @Test
    void theEndReachesEveryoneToldOfTheHoldAndTheHeldPlayerThoughNoneIsNearTheHolderNow() {
        Set<UUID> told = Set.of(HELD, WATCHER);

        assertEquals(Set.of(HELD, WATCHER, NEW_WORLD), HoldRuntime.recipients(told, List.of(NEW_WORLD), HELD));
    }

    @Test
    void theHeldPlayerHearsOfItsHoldEvenOutOfViewRange() {
        assertEquals(Set.of(HELD), HoldRuntime.recipients(Set.of(), List.of(), HELD));
    }
}
