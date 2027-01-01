package art.arcane.adapt.mod.platform.world;

import art.arcane.adapt.platform.world.BlockProbe;
import art.arcane.adapt.platform.world.BlockStateRef;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/** Section reads on the server thread. A chunk that is not loaded, and any other thread, gets the answer true. */
final class ModBlockProbe implements BlockProbe {
    private final ServerLevel level;
    private final SectionFilter filter;
    private final int sectionZeroIndex;
    private final int sectionCount;
    private @Nullable LevelChunk chunk;
    private int chunkX;
    private int chunkZ;

    ModBlockProbe(ServerLevel level, Predicate<BlockStateRef> filter) {
        this.level = level;
        this.filter = new SectionFilter(filter);
        sectionZeroIndex = level.getSectionIndexFromSectionY(0);
        sectionCount = level.getSectionsCount();
    }

    @Override
    public boolean sectionMayMatch(int chunkX, int sectionY, int chunkZ) {
        int index = sectionY + sectionZeroIndex;
        if (index < 0 || index >= sectionCount) {
            return false;
        }
        LevelChunk loaded = chunk(chunkX, chunkZ);
        return loaded == null || filter.mayMatch(loaded.getSection(index));
    }

    @Override
    public boolean matches(int x, int y, int z) {
        int index = (y >> 4) + sectionZeroIndex;
        if (index < 0 || index >= sectionCount) {
            return false;
        }
        LevelChunk loaded = chunk(x >> 4, z >> 4);
        return loaded == null || filter.matches(loaded.getSection(index), x, y, z);
    }

    private @Nullable LevelChunk chunk(int chunkX, int chunkZ) {
        LevelChunk last = chunk;
        if (last == null || chunkX != this.chunkX || chunkZ != this.chunkZ) {
            last = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            chunk = last;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
        }
        return last;
    }
}
