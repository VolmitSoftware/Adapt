package art.arcane.adapt.bukkit.section;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Tests blocks against a filter in the server's own chunk sections, for one sweep on the thread that owns them. It never
 * loads a chunk, and answers true for one that is not loaded.
 */
public final class ServerBlockProbe {
  private static final BlockState AIR = Blocks.AIR.defaultBlockState();

  private final ServerLevel level;
  private final Predicate<BlockData> filter;
  private final Predicate<BlockState> accepts = this::accepts;
  private final Map<BlockState, Boolean> answers = new IdentityHashMap<>();
  private final int sectionZeroIndex;
  private final int sectionCount;
  private @Nullable LevelChunk chunk;
  private int chunkX;
  private int chunkZ;
  private @Nullable BlockState lastState;
  private boolean lastAnswer;

  private ServerBlockProbe(ServerLevel level, Predicate<BlockData> filter) {
    this.level = level;
    this.filter = filter;
    sectionZeroIndex = level.getSectionIndexFromSectionY(0);
    sectionCount = level.getSectionsCount();
  }

  /** Null when the world is not the server's own. The filter is asked once per block state. */
  public static @Nullable ServerBlockProbe open(World world, Predicate<BlockData> filter) {
    return world instanceof CraftWorld craft ? new ServerBlockProbe(craft.getHandle(), filter) : null;
  }

  /** False when the section's palette holds no matching state. A palette may still list states no block has any more. */
  public boolean sectionMayMatch(int chunkX, int sectionY, int chunkZ) {
    int index = sectionY + sectionZeroIndex;
    if (index < 0 || index >= sectionCount) {
      return false;
    }
    LevelChunk loaded = chunk(chunkX, chunkZ);
    if (loaded == null) {
      return true;
    }
    LevelChunkSection section = loaded.getSection(index);
    return section.hasOnlyAir() ? accepts(AIR) : section.maybeHas(accepts);
  }

  public boolean matches(int x, int y, int z) {
    int index = (y >> 4) + sectionZeroIndex;
    if (index < 0 || index >= sectionCount) {
      return false;
    }
    LevelChunk loaded = chunk(x >> 4, z >> 4);
    if (loaded == null) {
      return true;
    }
    LevelChunkSection section = loaded.getSection(index);
    // The level reads any block of an emptied section as plain air, whatever kind of air is stored.
    return accepts(section.hasOnlyAir() ? AIR : section.getBlockState(x & 15, y & 15, z & 15));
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

  private boolean accepts(BlockState state) {
    if (state == lastState) {
      return lastAnswer;
    }
    Boolean known = answers.get(state);
    if (known == null) {
      known = filter.test(CraftBlockData.createData(state));
      answers.put(state, known);
    }
    lastState = state;
    lastAnswer = known;
    return known;
  }
}
