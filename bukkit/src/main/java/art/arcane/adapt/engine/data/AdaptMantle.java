package art.arcane.adapt.engine.data;

import art.arcane.volmlib.util.cache.CacheKey;
import art.arcane.volmlib.util.function.Consumer4;
import art.arcane.volmlib.util.mantle.MantleClosedException;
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
import java.util.ArrayList;
import java.util.List;

/**
 * The mantle behind one {@link WorldData}. It knows its folder but not its world, so it may outlive the world. A value
 * changes only through {@link #set} and {@link #remove}, never in place, so a region without marks matches its file.
 */
final class AdaptMantle extends Mantle<Matter> {
  private static final int ENCODE_BUFFER_BYTES = 64 * 1024;

  private final HyperLockSupport regionLocks;
  private final RegionFiles files;
  private final ChangedChunks changes;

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
    this.changes = files.changes();
  }

  @Override
  public boolean hasTectonicPlate(int x, int z) {
    return getLoadedRegion(x, z) != null || !files.isAbsent(key(x, z));
  }

  /** Removes a stored value. A region without data stays without a file. */
  @Override
  public <T> void remove(int x, int y, int z, Class<T> type) {
    if (isClosed() || hasTectonicPlate(x >> 9, z >> 9)) {
      super.remove(x, y, z, type);
    }
  }

  @Override
  protected <T> void setChunkValue(MantleChunk<Matter> chunk, int x, int y, int z, T value) {
    changes.mark(chunk);
    super.setChunkValue(chunk, x, y, z, value);
  }

  @Override
  protected <T> void removeChunkValue(MantleChunk<Matter> chunk, int x, int y, int z, Class<T> type) {
    if (getChunkValue(chunk, x, y, z, type) == null) {
      return;
    }
    changes.mark(chunk);
    super.removeChunkValue(chunk, x, y, z, type);
  }

  /**
   * Reads a region that has a file and is not loaded. A loaded one keeps its idle time. Holding the monitor keeps
   * {@link #close} out, so nothing is read into a closed mantle.
   */
  synchronized void load(long region) {
    requireOpen();
    int regionX = CacheKey.keyX(region);
    int regionZ = CacheKey.keyZ(region);
    if (getLoadedRegion(regionX, regionZ) == null && files.isPresent(region)) {
      accessRegion(regionX, regionZ);
    }
  }

  /**
   * Writes a loaded region that changed and keeps it loaded. It is closed only while it is encoded, so no game thread
   * waits for the disk. False when something uses it right now; true when its file is up to date.
   */
  synchronized boolean save(long region) {
    requireOpen();
    TectonicPlate<Matter> plate = getLoadedRegions().get(region);
    if (plate == null || !changes.any(plate)) {
      return true;
    }
    List<MantleChunk<Matter>> taken = new ArrayList<>();
    boolean written = false;
    try {
      byte[] encoded = encode(region, plate, taken);
      if (encoded == null) {
        return false;
      }
      files.write(region, encoded);
      written = true;
    } catch (IOException | RuntimeException failure) {
      throw new IllegalStateException("Failed to save Tectonic Plate " + CacheKey.keyX(region) + " " + CacheKey.keyZ(region), failure);
    } finally {
      if (!written) {
        changes.restore(taken);
      }
    }
    oldFileForRegion(getDataFolder(), region).delete();
    return true;
  }

  /** Unloads a region, writing it first when it changed. False when something uses the region right now. */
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

  // The bytes of the region file, with their marks moved to taken, or null when the plate is in use. Evictions take the
  // monitor save() holds, so the plate stays the loaded one until its bytes are on disk.
  private byte[] encode(long region, TectonicPlate<Matter> plate, List<MantleChunk<Matter>> taken) throws IOException {
    int regionX = CacheKey.keyX(region);
    int regionZ = CacheKey.keyZ(region);
    regionLocks.lock(regionX, regionZ);
    try {
      if (!plate.trySeal()) {
        return null;
      }
      try {
        taken.addAll(changes.take(plate));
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

  private void requireOpen() {
    if (isClosed()) {
      throw new MantleClosedException("The Mantle is closed");
    }
  }
}
