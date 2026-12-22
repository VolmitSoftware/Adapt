package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.BlockSlice;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

class EnclosuresTest {
  private static final int Y = TemporaryTerrainTest.Y;
  private static final Enclosures.Rules RULES = new Enclosures.Rules(64, 8, false);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    for (int x = 9; x <= 13; x++) {
      for (int y = Y - 1; y <= Y + 2; y++) {
        for (int z = 9; z <= 13; z++) {
          boolean inside = x >= 10 && x <= 12 && y >= Y && y <= Y + 1 && z >= 10 && z <= 12;
          if (!inside) {
            bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("stone"));
          }
        }
      }
    }
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    bench.close();
  }

  @Test
  void aClosedRoomIsFoundWithItsShell() {
    Enclosures.Room room = find(RULES);

    assertThat(room).isNotNull();
    assertThat(room.interior()).isEqualTo(18);
    assertThat(room.bounds().minX()).isEqualTo(10D);
    assertThat(room.bounds().maxY()).isEqualTo(Y + 2D);
    assertThat(room.shellCounts()).containsEntry(Id.minecraft("stone"), room.shell().size());
    assertThat(room.shellByOwner()).isEmpty();
  }

  @Test
  void anOpenRoofIsRefused() {
    bench.world.set(new BlockPos(11, Y + 2, 11), FakeBlockState.of("air"));

    assertThat(find(RULES)).isNull();
  }

  @Test
  void aGlassRoofCountsOnlyWhenTheRulesSaySo() {
    bench.world.set(new BlockPos(11, Y + 2, 11), FakeBlockState.of("glass"));

    assertThat(find(RULES)).isNull();
    assertThat(find(new Enclosures.Rules(64, 8, true))).isNotNull();
  }

  @Test
  void aRoomPastTheCapIsRefused() {
    assertThat(find(new Enclosures.Rules(5, 2, false))).isNull();
  }

  @Test
  void theShellIsCountedByWhoPlacedIt() {
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new Store());
    BlockRef wall = bench.world.blockAt(9, Y, 11);
    XpProvenance.recordPlacement(wall, bench.player);
    assertThat(OwnedPlacements.at(wall)).isNotNull();

    Enclosures.Room room = find(RULES);

    assertThat(room).isNotNull();
    assertThat(room.shellByOwner()).hasSize(1).containsEntry(bench.player.uuid(), 1);
  }

  private Enclosures.Room find(Enclosures.Rules rules) {
    CompletableFuture<Enclosures.Room> found = Enclosures.find(bench.player, bench.world.blockAt(11, Y, 11), rules);
    bench.advance(20);
    assertThat(found).isDone();
    return found.join();
  }

  /** Block records kept in memory, as a world's block store keeps them. */
  private static final class Store implements BlockStorePort {
    private final Map<String, Object> values = new ConcurrentHashMap<>();

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(WorldRef world, int x, int y, int z, BlockSlice<T> slice) {
      return (T) values.get(key(world, x, y, z, slice));
    }

    @Override
    public <T> void set(WorldRef world, int x, int y, int z, BlockSlice<T> slice, T value) {
      values.put(key(world, x, y, z, slice), value);
    }

    @Override
    public <T> void remove(WorldRef world, int x, int y, int z, BlockSlice<T> slice) {
      values.remove(key(world, x, y, z, slice));
    }

    @Override
    public <T> void iterateChunk(WorldRef world, int chunkX, int chunkZ, BlockSlice<T> slice, Visitor<T> visitor) {
    }

    @Override
    public boolean savePlate(WorldRef world, int x, int z) {
      return true;
    }

    private static String key(WorldRef world, int x, int y, int z, BlockSlice<?> slice) {
      return world.uid() + "/" + x + "/" + y + "/" + z + "/" + slice.id();
    }
  }
}
