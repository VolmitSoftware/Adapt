package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.BlockSlice;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakePlacements;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory placement marks for a test world: {@link #own} reads back through OwnedPlacements as a real placement does. */
final class OwnedWorld implements AutoCloseable {
  OwnedWorld() {
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new Store());
  }

  /** Marks {@code block} as placed by {@code player}. */
  void own(BlockRef block, PlayerRef player) {
    XpProvenance.recordPlacement(block, player);
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
  }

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
