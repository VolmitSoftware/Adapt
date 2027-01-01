package art.arcane.adapt.engine.data;

import art.arcane.adapt.Adapt;
import art.arcane.volmlib.util.mantle.io.IOWorkerCodecSupport;
import art.arcane.volmlib.util.mantle.runtime.IOWorker;
import art.arcane.volmlib.util.mantle.runtime.Mantle;
import art.arcane.volmlib.util.mantle.runtime.MantleChunk;
import art.arcane.volmlib.util.mantle.runtime.MantleDataAdapter;
import art.arcane.volmlib.util.mantle.runtime.MantleHooks;
import art.arcane.volmlib.util.mantle.runtime.TectonicPlate;
import art.arcane.volmlib.util.matter.Matter;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The region files of one mantle, which is the only writer of its folder while it is open. */
final class RegionFiles implements Mantle.RegionIO<TectonicPlate<Matter>> {
  private static final int MAX_ABSENT = 8_192;

  private final File dataFolder;
  private final int worldHeight;
  private final MantleDataAdapter<Matter> adapter;
  private final MantleHooks hooks;
  private final IOWorker<TectonicPlate<Matter>> worker;
  private final ChangedChunks changes = new ChangedChunks();
  // Regions known to have no file, so a lookup in land without data does not ask the disk every time.
  private final Map<Long, Boolean> absent = new ConcurrentHashMap<>();

  RegionFiles(File dataFolder, int worldHeight, MantleDataAdapter<Matter> adapter, MantleHooks hooks) {
    this.dataFolder = dataFolder;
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

  ChangedChunks changes() {
    return changes;
  }

  /** Whether the region certainly has no file. A file that cannot be checked is not absent, so its data is never ignored. */
  boolean isAbsent(Long region) {
    if (absent.containsKey(region)) {
      return true;
    }
    if (absent.size() >= MAX_ABSENT) {
      absent.clear();
    }
    // Atomic with the removal after a write: a file that appears during the check never stays recorded as absent.
    return absent.computeIfAbsent(region, this::absence) != null;
  }

  private Boolean absence(Long region) {
    boolean missing = Files.notExists(Mantle.fileForRegion(dataFolder, region, false).toPath())
        && Files.notExists(Mantle.oldFileForRegion(dataFolder, region).toPath());
    return missing ? Boolean.TRUE : null;
  }

  /** Whether the region certainly has a file. */
  boolean isPresent(Long region) {
    return !isAbsent(region) && Mantle.fileForRegion(dataFolder, region, true).exists();
  }

  @Override
  public TectonicPlate<Matter> read(String name) throws IOException {
    return worker.read(name, (regionName, in) -> TectonicPlate.read(worldHeight, in, true, adapter, hooks));
  }

  /** Writes a sealed region, or nothing when its file already holds what is loaded. */
  @Override
  public void write(String name, TectonicPlate<Matter> region) throws IOException {
    Long key = Mantle.key(region.getX(), region.getZ());
    List<MantleChunk<Matter>> taken = changes.take(region);
    // The mantle deletes a file under the older name after this call, so its data has to reach the current name first.
    if (taken.isEmpty() && Files.notExists(Mantle.oldFileForRegion(dataFolder, key).toPath())) {
      return;
    }
    boolean written = false;
    try {
      worker.write(name, "adapt", ".bin", region, TectonicPlate::write);
      written = true;
    } finally {
      if (!written) {
        changes.restore(taken);
      }
    }
    absent.remove(key);
  }

  void write(long region, byte[] encoded) throws IOException {
    String name = Mantle.fileForRegion(dataFolder, region, false).getName();
    worker.write(name, "adapt", ".bin", null, (plate, out) -> out.write(encoded));
    absent.remove(region);
  }

  @Override
  public void close() throws IOException {
    worker.close();
  }
}
