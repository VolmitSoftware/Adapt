package art.arcane.adapt.mod.platform.world;

import art.arcane.adapt.platform.world.BlockStateRef;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;

/** Tests the blocks of chunk sections against a state filter, asking it once per block state. */
final class SectionFilter {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private final Predicate<BlockStateRef> filter;
    private final Predicate<BlockState> accepts = this::accepts;
    private final Map<BlockState, Boolean> answers = new IdentityHashMap<>();
    private @Nullable BlockState lastState;
    private boolean lastAnswer;

    SectionFilter(Predicate<BlockStateRef> filter) {
        this.filter = filter;
    }

    /** False when the section's palette holds no matching state. A palette may still list states no block has any more. */
    boolean mayMatch(LevelChunkSection section) {
        return section.hasOnlyAir() ? accepts(AIR) : section.maybeHas(accepts);
    }

    boolean matches(LevelChunkSection section, int x, int y, int z) {
        // The level reads any block of an emptied section as plain air, whatever kind of air is stored.
        return accepts(section.hasOnlyAir() ? AIR : section.getBlockState(x & 15, y & 15, z & 15));
    }

    private boolean accepts(BlockState state) {
        if (state == lastState) {
            return lastAnswer;
        }
        Boolean known = answers.get(state);
        if (known == null) {
            known = filter.test(new ModBlockStateRef(state));
            answers.put(state, known);
        }
        lastState = state;
        lastAnswer = known;
        return known;
    }
}
