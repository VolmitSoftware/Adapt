package art.arcane.adapt.bukkit.section;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** A world from Y -64 to 319 with one loaded chunk at -1, 2. */
class ServerBlockProbeTest {
  private static final int CHUNK_X = -1;
  private static final int CHUNK_Z = 2;
  private static final int LOWEST_SECTION = -4;
  private static final int SECTIONS = 24;

  private final CraftWorld world = mock(CraftWorld.class);
  private final ServerChunkCache chunks = mock(ServerChunkCache.class);
  private final LevelChunkSection[] sections = new LevelChunkSection[SECTIONS];
  private final List<BlockState> asked = new ArrayList<>();

  @BeforeAll
  static void bootstrap() {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
  }

  @BeforeEach
  void loadOneChunk() {
    ServerLevel level = mock(ServerLevel.class);
    LevelChunk chunk = mock(LevelChunk.class);
    Arrays.setAll(sections, (int index) -> section());
    when(world.getHandle()).thenReturn(level);
    when(level.getSectionIndexFromSectionY(0)).thenReturn(-LOWEST_SECTION);
    when(level.getSectionsCount()).thenReturn(SECTIONS);
    when(level.getChunkSource()).thenReturn(chunks);
    when(chunks.getChunkNow(CHUNK_X, CHUNK_Z)).thenReturn(chunk);
    when(chunk.getSection(anyInt())).thenAnswer((InvocationOnMock call) -> sections[call.<Integer>getArgument(0)]);
  }

  @Test
  void onlyASectionWhosePaletteHoldsAMatchMayMatch() {
    set(-10, -50, 40, Blocks.STONE.defaultBlockState());
    set(-10, 5, 40, wheat(3));
    ServerBlockProbe probe = open();

    assertThat(probe.sectionMayMatch(CHUNK_X, -4, CHUNK_Z)).isFalse();
    assertThat(probe.sectionMayMatch(CHUNK_X, 0, CHUNK_Z)).isTrue();
    assertThat(probe.sectionMayMatch(CHUNK_X, 1, CHUNK_Z)).isFalse();
  }

  @Test
  void everyBlockGetsTheAnswerOfItsOwnState() {
    List<BlockState> states = List.of(Blocks.STONE.defaultBlockState(), Blocks.AIR.defaultBlockState(),
        Blocks.CAVE_AIR.defaultBlockState(), wheat(0), wheat(7), Blocks.CARROTS.defaultBlockState());
    Random random = new Random(5L);
    BlockState[][][] placed = new BlockState[16][16][16];
    for (int y = 0; y < 16; y++) {
      for (int z = 0; z < 16; z++) {
        for (int x = 0; x < 16; x++) {
          placed[y][z][x] = states.get(random.nextInt(states.size()));
          set(-16 + x, -64 + y, 32 + z, placed[y][z][x]);
        }
      }
    }
    ServerBlockProbe probe = open();

    for (int y = 0; y < 16; y++) {
      for (int z = 0; z < 16; z++) {
        for (int x = 0; x < 16; x++) {
          assertThat(probe.matches(-16 + x, -64 + y, 32 + z)).isEqualTo(placed[y][z][x].getBlock() == Blocks.WHEAT);
        }
      }
    }
    assertThat(asked).doesNotHaveDuplicates();
  }

  @Test
  void changesDuringTheSweepAreSeen() {
    ServerBlockProbe probe = open();
    assertThat(probe.sectionMayMatch(CHUNK_X, 0, CHUNK_Z)).isFalse();

    set(-3, 7, 33, wheat(7));
    assertThat(probe.sectionMayMatch(CHUNK_X, 0, CHUNK_Z)).isTrue();
    assertThat(probe.matches(-3, 7, 33)).isTrue();

    set(-3, 7, 33, Blocks.STONE.defaultBlockState());
    assertThat(probe.matches(-3, 7, 33)).isFalse();

    LevelChunkSection replacement = section();
    replacement.setBlockState(13, 7, 1, wheat(2), false);
    sections[-LOWEST_SECTION] = replacement;
    assertThat(probe.matches(-3, 7, 33)).isTrue();
  }

  @Test
  void anEmptiedSectionReadsAsPlainAir() {
    set(-3, 7, 33, wheat(7));
    set(-3, 7, 33, Blocks.CAVE_AIR.defaultBlockState());

    assertThat(open().sectionMayMatch(CHUNK_X, 0, CHUNK_Z)).isFalse();
    assertThat(ServerBlockProbe.open(world, (BlockData data) -> state(data) == Blocks.AIR.defaultBlockState())
        .matches(-3, 7, 33)).isTrue();
  }

  @Test
  void aSectionOnTheGlobalPaletteIsTestedBlockByBlock() {
    int placed = 0;
    for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
      if (state.getBlock() != Blocks.WHEAT && placed < 600) {
        set(-16 + (placed & 15), placed >> 8, 32 + (placed >> 4 & 15), state);
        placed++;
      }
    }
    set(-1, 15, 47, wheat(1));
    ServerBlockProbe probe = open();

    assertThat(probe.sectionMayMatch(CHUNK_X, 0, CHUNK_Z)).isTrue();
    assertThat(probe.matches(-1, 15, 47)).isTrue();
    assertThat(probe.matches(-16, 0, 32)).isFalse();
  }

  @Test
  void anUnloadedChunkIsNeitherRuledOutNorLoaded() {
    ServerBlockProbe probe = open();

    assertThat(probe.sectionMayMatch(5, 0, 5)).isTrue();
    assertThat(probe.matches(80, 3, 80)).isTrue();

    verify(chunks, atLeastOnce()).getChunkNow(5, 5);
    verifyNoMoreInteractions(chunks);
    assertThat(asked).isEmpty();
  }

  @Test
  void nothingMatchesOutsideTheWorldHeight() {
    ServerBlockProbe probe = open();

    assertThat(probe.sectionMayMatch(CHUNK_X, LOWEST_SECTION - 1, CHUNK_Z)).isFalse();
    assertThat(probe.sectionMayMatch(CHUNK_X, LOWEST_SECTION + SECTIONS, CHUNK_Z)).isFalse();
    assertThat(probe.matches(-3, -65, 33)).isFalse();
    assertThat(probe.matches(-3, 320, 33)).isFalse();
  }

  @Test
  void aWorldTheServerDoesNotOwnHasNoProbe() {
    assertThat(ServerBlockProbe.open(mock(World.class), (BlockData data) -> true)).isNull();
  }

  private ServerBlockProbe open() {
    return ServerBlockProbe.open(world, (BlockData data) -> {
      asked.add(state(data));
      return state(data).getBlock() == Blocks.WHEAT;
    });
  }

  private void set(int x, int y, int z, BlockState state) {
    sections[(y >> 4) - LOWEST_SECTION].setBlockState(x & 15, y & 15, z & 15, state, false);
  }

  private static BlockState state(BlockData data) {
    return ((CraftBlockData) data).getState();
  }

  private static BlockState wheat(int age) {
    return Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, age);
  }

  private static LevelChunkSection section() {
    PalettedContainer<BlockState> states = new PalettedContainer<>(Blocks.AIR.defaultBlockState(),
        Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY));
    return new LevelChunkSection(states, null);
  }
}
