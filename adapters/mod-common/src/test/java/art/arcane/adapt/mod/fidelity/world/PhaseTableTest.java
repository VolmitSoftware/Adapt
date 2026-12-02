package art.arcane.adapt.mod.fidelity.world;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhaseTableTest {
    @Test
    void phasingLastsItsTicksThenEnds() {
        PhaseTable table = new PhaseTable();
        UUID entity = UUID.randomUUID();
        table.open(entity, 3, 0L);
        assertTrue(table.phasing(entity, 3L * PhaseTable.NANOS_PER_TICK));
        assertFalse(table.phasing(entity, (3L * PhaseTable.NANOS_PER_TICK) + 1L));
        assertTrue(table.isEmpty());
    }

    @Test
    void zeroTicksOpensNothing() {
        PhaseTable table = new PhaseTable();
        table.open(UUID.randomUUID(), 0, 0L);
        assertTrue(table.isEmpty());
    }
}
