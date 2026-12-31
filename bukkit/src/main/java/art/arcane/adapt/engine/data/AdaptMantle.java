package art.arcane.adapt.engine.data;

import art.arcane.adapt.Adapt;
import art.arcane.volmlib.util.cache.CacheKey;
import art.arcane.volmlib.util.function.Consumer4;
import art.arcane.volmlib.util.mantle.MantleClosedException;
import art.arcane.volmlib.util.mantle.io.IOWorkerCodecSupport;
import art.arcane.volmlib.util.mantle.runtime.IOWorker;
import art.arcane.volmlib.util.mantle.runtime.Mantle;
import art.arcane.volmlib.util.mantle.runtime.MantleChunk;
import art.arcane.volmlib.util.mantle.runtime.MantleDataAdapter;
import art.arcane.volmlib.util.mantle.runtime.MantleHooks;
import art.arcane.volmlib.util.mantle.runtime.TectonicPlate;
import art.arcane.volmlib.util.matter.Matter;
import art.arcane.volmlib.util.parallel.HyperLockSupport;
import art.arcane.volmlib.util.parallel.MultiBurstSupport;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.List;

/** The mantle behind one {@link WorldData}. It knows its folder but not its world, so it may outlive the world. */
final class AdaptMantle extends Mantle<Matter> {
  private static final int ENCODE_BUFFER_BYTES = 64 * 1024;

  private final HyperLockSupport regionLocks;
  private final RegionFiles files;

  AdaptMantle(File dataFolder, int worldHeight, MultiBurstSupport ioBurst, MantleDataAdapter<Matter> adapter, MantleHooks hooks) {
    this(dataFolder, worldHeight, new HyperLockSupport(), ioBurst, new RegionFiles(dataFolder, worldHeight, adapter, hooks), adapter, hooks);
  }

  private AdaptMantle(File dataFolder,
                      int worldHeight,
                      HyperLockSupport regionLocks,
                      MultiBurstSupport ioBurst,
                      RegionFiles files,
                      MantleDataAdapter<Matter> adapter,
                      MantleHooks hooks) {
    super(dataFolder, worldHeight, regionLocks, ioBurst, files, adapter, hooks);
    this.regionLocks = regionLocks;
    this.files = files;
  }

  /**
   * Writes a loaded region and keeps it loaded. The region is closed only while it is encoded, so a game thread that
   * needs it does not wait for the disk. False when something uses the region right now; true when it is not loaded.
   */
  synchronized boolean save(long region) {
    if (isClosed()) {
      throw new MantleClosedException("The Mantle is closed");
    }
    TectonicPlate<Matter> plate = getLoadedRegions().get(region);
    if (plate == null) {
      return true;
    }
    try {
      byte[] encoded = encode(region, plate);
      if (encoded == null) {
        return false;
      }
      files.write(fileForRegion(getDataFolder(), region, false).getName(), encoded);
    } catch (IOException | RuntimeException failure) {
      throw new IllegalStateException("Failed to save Tectonic Plate " + CacheKey.keyX(region) + " " + CacheKey.keyZ(region), failure);
    }
    oldFileForRegion(getDataFolder(), region).delete();
    return true;
  }

  /** Writes a loaded region and unloads it. False when something uses the region right now. */
  boolean evict(long region) {
    return saveIdleTectonicPlates(List.of(region)).isEmpty();
  }

  <T> void iterateExisting(int chunkX, int chunkZ, Class<T> type, Consumer4<Integer, Integer, Integer, T> visitor) {
    int regionX = chunkX >> 5;
    int regionZ = chunkZ >> 5;
    if (isClosed() || !hasTectonicPlate(regionX, regionZ)) {
      return;
    }
    TectonicPlate<Matter> plate = accessRegion(regionX, regionZ);
    while (!plate.pin()) {
      plate = accessRegion(regionX, regionZ);
    }
    try {
      MantleChunk<Matter> chunk = plate.get(chunkX & 31, chunkZ & 31);
      if (chunk != null && !chunk.isClosed()) {
        chunk.iterate(type, visitor);
      }
    } finally {
      plate.unpin();
    }
  }

  // The bytes of the region file, or null when the plate is in use. Every eviction takes the monitor save() holds, so
  // the plate is still the loaded one here and until its bytes are on disk.
  private byte[] encode(long region, TectonicPlate<Matter> plate) throws IOException {
    int regionX = CacheKey.keyX(region);
    int regionZ = CacheKey.keyZ(region);
    regionLocks.lock(regionX, regionZ);
    try {
      if (!plate.trySeal()) {
        return null;
      }
      try {
        ByteArrayOutputStream encoded = new ByteArrayOutputStream(ENCODE_BUFFER_BYTES);
        plate.write(new DataOutputStream(encoded));
        return encoded.toByteArray();
      } finally {
        plate.reopen();
      }
    } finally {
      regionLocks.unlock(regionX, regionZ);
    }
  }

  private static final class RegionFiles implements Mantle.RegionIO<TectonicPlate<Matter>> {
    private final int worldHeight;
    private final MantleDataAdapter<Matter> adapter;
    private final MantleHooks hooks;
    private final IOWorker<TectonicPlate<Matter>> worker;

    private RegionFiles(File dataFolder, int worldHeight, MantleDataAdapter<Matter> adapter, MantleHooks hooks) {
      this.worldHeight = worldHeight;
      this.adapter = adapter;
      this.hooks = hooks;
      this.worker = new IOWorker<>(
          dataFolder,
          IOWorkerCodecSupport.identity(),
          128,
          (name, millis) -> Adapt.debug("Acquired mantle channel for " + name + " in " + millis + "ms")
      );
    }

    @Override
    public TectonicPlate<Matter> read(String name) throws IOException {
      return worker.read(name, (regionName, in) -> TectonicPlate.read(worldHeight, in, true, adapter, hooks));
    }

    @Override
    public void write(String name, TectonicPlate<Matter> region) throws IOException {
      worker.write(name, "adapt", ".bin", region, TectonicPlate::write);
    }

    private void write(String name, byte[] encoded) throws IOException {
      worker.write(name, "adapt", ".bin", null, (region, out) -> out.write(encoded));
    }

    @Override
    public void close() throws IOException {
      worker.close();
    }
  }
}
