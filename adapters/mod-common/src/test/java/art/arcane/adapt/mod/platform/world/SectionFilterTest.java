package art.arcane.adapt.mod.platform.world;

import art.arcane.adapt.platform.world.BlockStateRef;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Chunk sections need a bootstrapped registry, so this runs on Fabric only. */
class SectionFilterTest {
    private final List<BlockState> asked = new ArrayList<>();
    private final LevelChunkSection section = Sections.empty();
    private final SectionFilter crops = new SectionFilter((BlockStateRef state) -> {
        asked.add(((ModBlockStateRef) state).state());
        return state.age() >= 0;
    });

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aPaletteWithoutAMatchRulesTheSectionOut() {
        set(1, 2, 3, Blocks.STONE.defaultBlockState());
        assertFalse(crops.mayMatch(section));

        set(4, 5, 6, wheat(7));
        assertTrue(crops.mayMatch(section));
    }

    @Test
    void blocksAreReadLiveAtWorldCoordinates() {
        set(15, 0, 3, wheat(2));
        assertTrue(crops.matches(section, -1, -64, 35));
        assertFalse(crops.matches(section, -2, -64, 35));

        set(15, 0, 3, Blocks.STONE.defaultBlockState());
        assertFalse(crops.matches(section, -1, -64, 35));
    }

    @Test
    void anEmptiedSectionReadsAsPlainAir() {
        set(4, 5, 6, wheat(7));
        set(4, 5, 6, Blocks.CAVE_AIR.defaultBlockState());

        assertFalse(crops.mayMatch(section));
        assertFalse(crops.matches(section, 4, 5, 6));
        assertEquals(List.of(Blocks.AIR.defaultBlockState()), asked);
    }

    @Test
    void eachStateIsAskedOnce() {
        set(0, 0, 0, wheat(1));
        set(1, 0, 0, Blocks.STONE.defaultBlockState());
        for (int i = 0; i < 64; i++) {
            crops.matches(section, i, 0, 0);
        }

        assertEquals(List.of(wheat(1), Blocks.STONE.defaultBlockState(), Blocks.AIR.defaultBlockState()), asked);
    }

    private void set(int x, int y, int z, BlockState state) {
        section.setBlockState(x, y, z, state, false);
    }

    private static BlockState wheat(int age) {
        return Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, age);
    }
}
