package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurfaceTableTest {
    private static final Id LAVA = Id.adapt("nether/lava_walker");
    private static final Id WATER = Id.adapt("seaborne/water_walk");
    private static final Id CELLS = Id.adapt("architect/foundation");

    private final SurfaceTable table = new SurfaceTable();
    private final UUID player = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();

    @Test
    void emptyTableIsSolidNowhere() {
        assertTrue(table.isEmpty());
        assertFalse(table.fluidSolid(player, SurfaceSpec.Medium.LAVA, 0, 63, 0, 0.5D, 0.5D, false));
        assertFalse(table.cellSolid(player, 0, 63, 0));
    }

    @Test
    void fluidSurfaceIsSolidOnlyForItsHolderAndMedium() {
        table.put(player, LAVA, SurfaceSpec.Medium.LAVA, 0.0D, List.of());
        assertFalse(table.isEmpty());
        assertTrue(table.fluidSolid(player, SurfaceSpec.Medium.LAVA, 100, 63, -40, 0.0D, 0.0D, false));
        assertFalse(table.fluidSolid(other, SurfaceSpec.Medium.LAVA, 100, 63, -40, 0.0D, 0.0D, false));
        assertFalse(table.fluidSolid(player, SurfaceSpec.Medium.WATER, 100, 63, -40, 0.0D, 0.0D, false));
    }

    @Test
    void reachLimitsTheSurfaceAroundThePlayer() {
        table.put(player, WATER, SurfaceSpec.Medium.WATER, 2.0D, List.of());
        assertTrue(table.fluidSolid(player, SurfaceSpec.Medium.WATER, 1, 62, 0, 0.5D, 0.5D, false));
        assertTrue(table.fluidSolid(player, SurfaceSpec.Medium.WATER, 2, 62, 0, 0.5D, 0.5D, false));
        assertFalse(table.fluidSolid(player, SurfaceSpec.Medium.WATER, 3, 62, 0, 0.5D, 0.5D, false));
        assertFalse(table.fluidSolid(player, SurfaceSpec.Medium.WATER, 2, 62, 2, 0.5D, 0.5D, false));
    }

    @Test
    void sneakingSinksThroughWaterAndSnowButNotLava() {
        table.put(player, WATER, SurfaceSpec.Medium.WATER, 0.0D, List.of());
        table.put(player, LAVA, SurfaceSpec.Medium.LAVA, 0.0D, List.of());
        table.put(player, Id.adapt("snow"), SurfaceSpec.Medium.POWDER_SNOW, 0.0D, List.of());
        assertFalse(table.fluidSolid(player, SurfaceSpec.Medium.WATER, 0, 62, 0, 0.5D, 0.5D, true));
        assertFalse(table.fluidSolid(player, SurfaceSpec.Medium.POWDER_SNOW, 0, 62, 0, 0.5D, 0.5D, true));
        assertTrue(table.fluidSolid(player, SurfaceSpec.Medium.LAVA, 0, 62, 0, 0.5D, 0.5D, true));
    }

    @Test
    void cellsAreSolidOnlyWhereAdded() {
        table.put(player, CELLS, SurfaceSpec.Medium.CELLS, 0.0D, List.of(new BlockPos(5, 70, -5)));
        assertTrue(table.cellSolid(player, 5, 70, -5));
        assertFalse(table.cellSolid(player, 5, 71, -5));
        assertFalse(table.cellSolid(other, 5, 70, -5));
        assertFalse(table.fluidSolid(player, SurfaceSpec.Medium.CELLS, 5, 70, -5, 5.5D, -4.5D, false));
        assertTrue(table.addCell(player, CELLS, new BlockPos(-3, -60, 7)));
        assertTrue(table.cellSolid(player, -3, -60, 7));
        assertTrue(table.removeCell(player, CELLS, new BlockPos(5, 70, -5)));
        assertFalse(table.cellSolid(player, 5, 70, -5));
        assertFalse(table.addCell(player, Id.adapt("missing"), new BlockPos(0, 0, 0)));
        assertEquals(List.of(new BlockPos(-3, -60, 7)), table.get(player, CELLS).cellList());
    }

    @Test
    void replacingUnderTheSameKeyDropsOldCells() {
        table.put(player, CELLS, SurfaceSpec.Medium.CELLS, 0.0D, List.of(new BlockPos(1, 1, 1)));
        table.put(player, CELLS, SurfaceSpec.Medium.CELLS, 0.0D, List.of(new BlockPos(2, 2, 2)));
        assertFalse(table.cellSolid(player, 1, 1, 1));
        assertTrue(table.cellSolid(player, 2, 2, 2));
    }

    @Test
    void removingTheLastSurfaceEmptiesTheTable() {
        table.put(player, LAVA, SurfaceSpec.Medium.LAVA, 0.0D, List.of());
        table.put(other, WATER, SurfaceSpec.Medium.WATER, 0.0D, List.of());
        table.remove(player, LAVA);
        assertNull(table.get(player, LAVA));
        assertFalse(table.isEmpty());
        table.removeAll(other);
        assertTrue(table.isEmpty());
    }

    @Test
    void lookupFromAnotherLevelClearsTheTable() {
        Object first = new Object();
        Object second = new Object();
        table.bind(first);
        table.put(player, LAVA, SurfaceSpec.Medium.LAVA, 0.0D, List.of());
        assertTrue(table.bound(first));
        assertFalse(table.bound(second));
        assertTrue(table.isEmpty());
        assertTrue(table.bound(second));
    }

    @Test
    void packingRoundTripsWorldCoordinates() {
        int[][] cells = {{0, 0, 0}, {-1, -64, -1}, {29999999, 319, -29999999}, {-29999999, 2047, 29999999},
            {123, -2048, -456}};
        for (int[] cell : cells) {
            BlockPos pos = new BlockPos(cell[0], cell[1], cell[2]);
            assertEquals(pos, SurfaceTable.unpack(SurfaceTable.pack(cell[0], cell[1], cell[2])));
        }
    }
}
