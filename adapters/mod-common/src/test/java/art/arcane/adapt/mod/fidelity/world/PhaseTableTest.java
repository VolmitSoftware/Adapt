package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhaseTableTest {
    @Test
    void phasingLastsItsTicksThenEnds() {
        PhaseTable table = new PhaseTable();
        UUID entity = UUID.randomUUID();
        table.open(entity, 3, PhaseTable.NO_FLOOR, 0L);
        assertTrue(table.phasing(entity, 3L * PhaseTable.NANOS_PER_TICK));
        assertFalse(table.phasing(entity, (3L * PhaseTable.NANOS_PER_TICK) + 1L));
        assertTrue(table.isEmpty());
    }

    @Test
    void zeroTicksOpensNothing() {
        PhaseTable table = new PhaseTable();
        table.open(UUID.randomUUID(), 0, PhaseTable.NO_FLOOR, 0L);
        assertTrue(table.isEmpty());
    }

    @Test
    void aSinkingWindowLetsFloorsAboveItsFloorPassAndKeepsTheOnesBelow() {
        PhaseTable table = new PhaseTable();
        UUID entity = UUID.randomUUID();
        table.open(entity, 1, 63.1D, 0L);
        assertEquals(63.1D, table.floor(entity), 1.0E-9D);
        assertTrue(PhaseTable.sinksThrough(64.0D, table.floor(entity)));
        assertFalse(PhaseTable.sinksThrough(63.0D, table.floor(entity)));
        assertFalse(PhaseTable.sinksThrough(63.0D, 63.0D));
        assertFalse(PhaseTable.sinksThrough(64.0D, PhaseTable.NO_FLOOR));
    }

    @Test
    void aWindowWithoutAFloorKeepsEveryFloor() {
        PhaseTable table = new PhaseTable();
        UUID entity = UUID.randomUUID();
        table.open(entity, 2, PhaseTable.NO_FLOOR, 0L);
        assertEquals(PhaseTable.NO_FLOOR, table.floor(entity));
        assertEquals(PhaseTable.NO_FLOOR, table.floor(UUID.randomUUID()));
    }

    @Test
    void onlyASinkingDownwardMoveSetsASinkFloor() {
        MotionResult down = MotionResult.act(MotionState.IDLE, new Vec3(0.0D, -0.9D, 0.0D)).phasing(1);
        assertEquals(63.1D, PhaseTable.sinkFloor(64.0D, down.sinking()), 1.0E-9D);
        assertEquals(PhaseTable.NO_FLOOR, PhaseTable.sinkFloor(64.0D, down));
        assertEquals(PhaseTable.NO_FLOOR, PhaseTable.sinkFloor(64.0D,
            MotionResult.act(MotionState.IDLE, new Vec3(0.0D, 0.9D, 0.0D)).sinking()));
        assertEquals(PhaseTable.NO_FLOOR, PhaseTable.sinkFloor(64.0D, MotionResult.pass(MotionState.IDLE).sinking()));
    }
}
