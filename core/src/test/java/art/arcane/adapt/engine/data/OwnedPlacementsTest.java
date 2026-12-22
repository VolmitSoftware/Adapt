package art.arcane.adapt.engine.data;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.BlockSlice;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

public class OwnedPlacementsTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakeWorld world;
  private FakePlayer player;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Mason", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new MemoryBlockStore());
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aPlacementByAPlayerReadsBackItsOwnerAndType() {
    BlockRef block = world.set(3, 64, 0, "oak_planks").blockAt(3, 64, 0);

    XpProvenance.recordPlacement(block, player);

    OwnedPlacements.Mark mark = OwnedPlacements.at(block);
    assertThat(mark).isNotNull();
    assertThat(mark.owner()).isEqualTo(player.uuid());
    assertThat(mark.type()).isEqualTo(Id.minecraft("oak_planks"));
    assertThat(mark.tag()).isZero();
    assertThat(mark.placedAtMillis()).isPositive();
  }

  @Test
  void aPlacementWithoutAPlayerLeavesNoMarkAndDropsAnEarlierOne() {
    BlockRef block = world.set(3, 64, 0, "cobblestone").blockAt(3, 64, 0);
    XpProvenance.recordPlacement(block, player);

    XpProvenance.recordPlacement(block, null);

    assertThat(OwnedPlacements.at(block)).isNull();
    assertThat(XpProvenance.wasPlaced(block)).isTrue();
  }

  @Test
  void breakingTheBlockClearsTheMarkAfterTheBreakTicks() {
    BlockRef block = world.set(3, 64, 0, "stone").blockAt(3, 64, 0);
    XpProvenance.recordPlacement(block, player);

    assertThat(platform.protection().attemptBreak(player, block)).isTrue();
    platform.scheduler().advance(2);

    assertThat(OwnedPlacements.at(block)).isNull();
  }

  @Test
  void aBlockThatBecameAnotherTypeLosesItsMark() {
    BlockRef block = world.set(3, 64, 0, "dirt").blockAt(3, 64, 0);
    XpProvenance.recordPlacement(block, player);

    world.set(3, 64, 0, "water");

    assertThat(OwnedPlacements.at(block)).isNull();
    world.set(3, 64, 0, "dirt");
    assertThat(OwnedPlacements.at(block)).isNull();
  }

  @Test
  void aPistonCarriesTheMarkToTheNewSpot() {
    BlockRef source = world.set(3, 64, 0, "oak_planks").blockAt(3, 64, 0);
    XpProvenance.recordPlacement(source, player);

    art.arcane.adapt.engine.xp.XpProvenance.transferPistonMovement(List.of(source), BlockFace.EAST);
    world.set(3, 64, 0, "air");
    BlockRef moved = world.set(4, 64, 0, "oak_planks").blockAt(4, 64, 0);

    assertThat(OwnedPlacements.at(source)).isNull();
    OwnedPlacements.Mark mark = OwnedPlacements.at(moved);
    assertThat(mark).isNotNull();
    assertThat(mark.owner()).isEqualTo(player.uuid());
  }

  @Test
  void theTagRoundTripsAndNeedsAMark() {
    BlockRef owned = world.set(3, 64, 0, "glass").blockAt(3, 64, 0);
    BlockRef natural = world.set(5, 64, 0, "glass").blockAt(5, 64, 0);
    XpProvenance.recordPlacement(owned, player);

    OwnedPlacements.setTag(owned, (short) 7);
    OwnedPlacements.setTag(natural, (short) 7);

    assertThat(OwnedPlacements.at(owned).tag()).isEqualTo((short) 7);
    assertThat(OwnedPlacements.at(owned).owner()).isEqualTo(player.uuid());
    assertThat(OwnedPlacements.at(natural)).isNull();
  }

  @Test
  void bonemealIsReadBackThroughTheApi() {
    BlockRef crop = world.set(3, 64, 0, "wheat").blockAt(3, 64, 0);
    assertThat(XpProvenance.isBonemealed(crop)).isFalse();

    XpProvenance.recordBonemeal(crop);

    assertThat(XpProvenance.isBonemealed(crop)).isTrue();
  }

  /**
   * In-memory {@link BlockStorePort} that keeps each value as its codec bytes, so the slice codec runs as on a
   * platform. Shared by the block ledger tests.
   */
  public static final class MemoryBlockStore implements BlockStorePort {
    private final Map<Key, byte[]> values = new ConcurrentHashMap<>();

    @Override
    public <T> T get(WorldRef world, int x, int y, int z, BlockSlice<T> slice) {
      byte[] bytes = values.get(new Key(world.uid(), x, y, z, slice.id()));
      if (bytes == null) {
        return null;
      }
      try {
        return slice.codec().read(new DataInputStream(new ByteArrayInputStream(bytes)));
      } catch (IOException failure) {
        throw new UncheckedIOException(failure);
      }
    }

    @Override
    public <T> void set(WorldRef world, int x, int y, int z, BlockSlice<T> slice, T value) {
      if (value == null) {
        remove(world, x, y, z, slice);
        return;
      }
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      try {
        slice.codec().write(value, new DataOutputStream(bytes));
      } catch (IOException failure) {
        throw new UncheckedIOException(failure);
      }
      values.put(new Key(world.uid(), x, y, z, slice.id()), bytes.toByteArray());
    }

    @Override
    public <T> void remove(WorldRef world, int x, int y, int z, BlockSlice<T> slice) {
      values.remove(new Key(world.uid(), x, y, z, slice.id()));
    }

    @Override
    public <T> void iterateChunk(WorldRef world, int chunkX, int chunkZ, BlockSlice<T> slice, Visitor<T> visitor) {
      for (Key key : values.keySet()) {
        if (key.world().equals(world.uid()) && key.slice().equals(slice.id()) && key.x() >> 4 == chunkX
            && key.z() >> 4 == chunkZ) {
          visitor.accept(key.x(), key.y(), key.z(), get(world, key.x(), key.y(), key.z(), slice));
        }
      }
    }

    @Override
    public boolean savePlate(WorldRef world, int x, int z) {
      return true;
    }

    public int size() {
      return values.size();
    }

    private record Key(UUID world, int x, int y, int z, Id slice) {
    }
  }
}
