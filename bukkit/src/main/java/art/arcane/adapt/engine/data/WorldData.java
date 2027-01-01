/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.engine.data;

import art.arcane.adapt.Adapt;
import art.arcane.adapt.engine.data.unit.Earnings;
import art.arcane.adapt.engine.tick.TickedObject;
import art.arcane.adapt.util.common.parallel.MultiBurst;
import art.arcane.adapt.util.common.scheduling.J;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.volmlib.util.bukkit.WorldIdentity;
import art.arcane.volmlib.util.collection.KMap;
import art.arcane.volmlib.util.format.Form;
import art.arcane.volmlib.util.function.Consumer4;
import art.arcane.volmlib.util.io.CountingDataInputStream;
import art.arcane.volmlib.util.mantle.runtime.Mantle;
import art.arcane.volmlib.util.mantle.runtime.MantleDataAdapter;
import art.arcane.volmlib.util.mantle.runtime.MantleHooks;
import art.arcane.volmlib.util.matter.IrisMatter;
import art.arcane.volmlib.util.matter.Matter;
import art.arcane.volmlib.util.matter.MatterSlice;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

public class WorldData extends TickedObject {
  private static final long TRACK_MILLIS = 1_000L;
  private static final long UPKEEP_MILLIS = 30_000L;
  private static final KMap<World, WorldData> mantles = new KMap<>();
  // Worlds that unloaded. Whatever a stale reference opens for one of them closes again on its next tick.
  private static final Set<World> retired = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
  // Held to open or close a world's data, so one folder never has two open mantles.
  private static final Object LIFECYCLE = new Object();

  static {
    AdaptSlices.register();
  }

  private final World world;
  private final NamespacedKey worldKey;
  private final int minHeight;
  private final AdaptMantle mantle;
  private final MantleUpkeep upkeep;
  private final PlayerRegions players = new PlayerRegions();
  private long nextUpkeep = System.currentTimeMillis() + UPKEEP_MILLIS;

  public WorldData(World world) {
    super("world-data", world.getUID().toString(), TRACK_MILLIS);
    this.world = world;
    this.minHeight = world.getMinHeight();
    this.worldKey = WorldIdentity.key(world);
    mantle = openMantle(
        world.getName(),
        Adapt.instance.getDataFolder("data", "mantle", worldKey.getNamespace(), worldKey.getKey()),
        world.getMaxHeight() - minHeight
    );
    upkeep = new MantleUpkeep(mantle, world.getName(), MultiBurst.burst, System::currentTimeMillis);
  }

  static AdaptMantle openMantle(String worldName, File dataFolder, int worldHeight) {
    AdaptMantle unsaved = UnsavedMantles.take(dataFolder, worldHeight);
    if (unsaved != null) {
      return unsaved;
    }
    MantleDataAdapter<Matter> adapter = createAdapter(WorldData::readSection);
    SpatialMantleMigration.migrate(worldName, dataFolder, worldHeight, adapter, createAdapter(WorldData::readSpatialSection));
    return new AdaptMantle(dataFolder, worldHeight, MultiBurst.burst, adapter, createHooks());
  }

  private static MantleDataAdapter<Matter> createAdapter(SectionReader reader) {
    return new MantleDataAdapter<>() {
      @Override
      public Matter createSection() {
        return new IrisMatter(16, 16, 16);
      }

      @Override
      public Matter readSection(CountingDataInputStream din) throws IOException {
        return reader.read(din);
      }

      @Override
      public void writeSection(Matter section, DataOutputStream dos) throws IOException {
        section.writeDos(dos);
      }

      @Override
      public void trimSection(Matter section) {
        section.trimSlices();
      }

      @Override
      public boolean isSectionEmpty(Matter section) {
        return section.getSliceMap().isEmpty();
      }

      @Override
      public Class<?> classifyValue(Object value) {
        return value == null ? Object.class : value.getClass();
      }

      @Override
      @SuppressWarnings("unchecked")
      public <T> void set(Matter section, int x, int y, int z, Class<?> type, T value) {
        MatterSlice<T> slice = (MatterSlice<T>) section.slice(section.getClass(value));
        slice.set(x, y, z, value);
      }

      @Override
      public <T> void remove(Matter section, int x, int y, int z, Class<T> type) {
        MatterSlice<T> slice = section.slice(type);
        slice.set(x, y, z, null);
      }

      @Override
      public <T> T get(Matter section, int x, int y, int z, Class<T> type) {
        MatterSlice<T> slice = section.slice(type);
        return slice.get(x, y, z);
      }

      @Override
      public <T> void iterate(Matter section, Class<T> type, art.arcane.volmlib.util.function.Consumer4<Integer, Integer, Integer, T> iterator) {
        MatterSlice<T> slice = section.getSlice(type);
        if (slice != null) {
          slice.iterateSync((x, y, z, value) -> iterator.accept(x, y, z, value));
        }
      }

      @Override
      public boolean hasSlice(Matter section, Class<?> type) {
        return section.hasSlice(type);
      }

      @Override
      public void deleteSlice(Matter section, Class<?> type) {
        section.deleteSlice(type);
      }
    };
  }

  static Matter readSection(CountingDataInputStream in) throws IOException {
    try {
      return Matter.readDin(in, size -> {
        if (size.getX() != 16 || size.getY() != 16 || size.getZ() != 16) {
          throw new IllegalArgumentException("Mantle section dimensions must be 16 by 16 by 16");
        }
        return new IrisMatter(16, 16, 16);
      });
    } catch (IllegalArgumentException | IllegalStateException failure) {
      throw new IOException("Could not read mantle section", failure);
    }
  }

  /**
   * Reads a section saved by the Spatial matter codec: each slice is named by its value class and carries no length prefix.
   * The palette and bit-packed cell data inside a slice use the same encoding as VolmLib.
   */
  static Matter readSpatialSection(CountingDataInputStream in) throws IOException {
    int width = in.readInt();
    int height = in.readInt();
    int depth = in.readInt();
    if (width != 16 || height != 16 || depth != 16) {
      throw new IOException("Mantle section dimensions must be 16 by 16 by 16");
    }
    Matter section = new IrisMatter(width, height, depth);
    int count = in.readUnsignedByte();
    section.getHeader().read(in);
    for (int index = 0; index < count; index++) {
      String name = in.readUTF();
      if (AdaptSlices.SPATIAL_SCAFFOLD.equals(name)) {
        try {
          new DroppedSlice(AdaptSlices.SPATIAL_SCAFFOLD_VALUE_BYTES).read(in);
        } catch (RuntimeException failure) {
          throw new IOException("Could not read mantle slice " + name, failure);
        }
        continue;
      }
      Class<?> type = AdaptSlices.spatialType(name);
      if (type == null) {
        throw new IOException("Unknown Spatial mantle slice " + name);
      }
      if (section.hasSlice(type)) {
        throw new IOException("Duplicate mantle slice " + name);
      }
      MatterSlice<?> slice = section.createSlice(type, section);
      if (slice == null) {
        throw new IOException("Unavailable mantle slice codec " + name);
      }
      try {
        slice.read(in);
      } catch (RuntimeException failure) {
        throw new IOException("Could not read mantle slice " + name, failure);
      }
      section.putSlice(type, slice);
    }
    return section;
  }

  private static MantleHooks createHooks() {
    return new MantleHooks() {
      @Override
      public String formatDuration(double millis) {
        return Form.duration(millis, 0);
      }

      @Override
      public void onDebug(String message) {
        Adapt.debug(message);
      }

      @Override
      public void onWarn(String message) {
        Adapt.warn(message);
      }

      @Override
      public void onError(Throwable throwable) {
        Adapt.error(throwable.getMessage() == null ? "Mantle error" : throwable.getMessage());
        Adapt.error(throwable);
      }
    };
  }

  /** Writes every loaded world's mantle while the content and API that encode its stored items still run. */
  public static void saveAll() {
    for (Map.Entry<World, WorldData> entry : List.copyOf(mantles.entrySet())) {
      try {
        entry.getValue().mantle.saveAll();
      } catch (RuntimeException failure) {
        Adapt.error("Could not save the mantle data of world " + entry.getKey().getName(), failure);
      }
    }
  }

  public static void stop() {
    for (Map.Entry<World, WorldData> entry : List.copyOf(mantles.entrySet())) {
      close(entry.getKey(), entry.getValue());
    }
    mantles.clear();
    UnsavedMantles.stop();
  }

  /** Opens the data of a world that loaded. */
  static void load(World world) {
    retired.remove(world);
    of(world);
  }

  /** Writes the data of a world that is being saved, off the game thread. Its regions stay loaded. */
  static void save(World world) {
    WorldData data = mantles.get(world);
    if (data != null) {
      data.upkeep.requestSave();
    }
  }

  /** Writes and closes the data of a world that is unloading. */
  static void unload(World world) {
    synchronized (LIFECYCLE) {
      retired.add(world);
      WorldData data = mantles.get(world);
      if (data != null) {
        close(world, data);
      }
    }
  }

  /** Reads the saved data around the place a player arrives at. Called on the thread that owns the player. */
  static void arrive(UUID player, Location location) {
    World world = location == null ? null : location.getWorld();
    WorldData data = world == null ? null : mantles.get(world);
    if (data != null) {
      data.track(player, location);
    }
  }

  private static void close(World world, WorldData data) {
    try {
      data.unregister();
    } catch (RuntimeException failure) {
      Adapt.error("Could not close the mantle data of world " + world.getName(), failure);
    }
  }

  public static Optional<WorldData> loaded(World world) {
    return Bukkit.getWorld(world.getUID()) == world ? Optional.of(of(world)) : Optional.empty();
  }

  public static WorldData of(World world) {
    WorldData data = mantles.get(world);
    return data == null ? open(world) : data;
  }

  private static WorldData open(World world) {
    synchronized (LIFECYCLE) {
      WorldData present = mantles.get(world);
      if (present != null) {
        return present;
      }
      NamespacedKey key = WorldIdentity.key(world);
      for (Map.Entry<World, WorldData> entry : mantles.entrySet()) {
        WorldData other = entry.getValue();
        if (!key.equals(other.worldKey)) {
          continue;
        }
        // The same folder under another World object: a world that loaded again, or a stale reference to the old one.
        if (retired.contains(world) || !retired.contains(entry.getKey())) {
          return other;
        }
        close(entry.getKey(), other);
      }
      WorldData data = new WorldData(world);
      try {
        data.activateRuntime();
      } catch (RuntimeException | Error failure) {
        close(world, data);
        throw failure;
      }
      mantles.put(world, data);
      return data;
    }
  }

  public double getEarningsMultiplier(Block block) {
    Earnings e = get(block, Earnings.class);

    if (e == null) {
      return 1;
    }

    return 1 / (double) (e.getEarnings() == 0 ? 1 : e.getEarnings());
  }

  public <T> T get(Block block, Class<T> type) {
    return get(block.getX(), block.getY(), block.getZ(), type);
  }

  public <T> T get(int x, int y, int z, Class<T> type) {
    return mantle.get(x, y - minHeight, z, type);
  }

  public <T> void set(Block block, T value) {
    set(block.getX(), block.getY(), block.getZ(), value);
  }

  public <T> void set(int x, int y, int z, T value) {
    mantle.set(x, y - minHeight, z, value);
  }

  public <T> void remove(Block block, Class<T> type) {
    remove(block.getX(), block.getY(), block.getZ(), type);
  }

  public <T> void remove(int x, int y, int z, Class<T> type) {
    mantle.remove(x, y - minHeight, z, type);
  }

  public <T> void iterateChunk(int chunkX, int chunkZ, Class<T> type, Consumer4<Integer, Integer, Integer, T> visitor) {
    int baseX = chunkX << 4;
    int baseZ = chunkZ << 4;
    mantle.iterateExisting(chunkX, chunkZ, type, (x, y, z, value) -> visitor.accept(baseX + x, y + minHeight, baseZ + z, value));
  }

  /** Writes the region of block column {@code x, z} now and keeps it loaded. False when it is in use. */
  public boolean savePlate(int x, int z) {
    return mantle.save(Mantle.key(x >> 9, z >> 9));
  }

  public double reportEarnings(Block block) {
    Earnings e = get(block, Earnings.class);
    e = e == null ? new Earnings(0) : e;

    if (e.getEarnings() >= 127) {
      return 1 / (double) (e.getEarnings() == 0 ? 1 : e.getEarnings());
    }

    set(block, e.increment());
    return 1 / (double) (e.getEarnings() == 0 ? 1 : e.getEarnings());
  }

  @Override
  public void unregister() {
    synchronized (LIFECYCLE) {
      try {
        super.unregister();
      } finally {
        mantles.remove(world, this);
        upkeep.stop();
        closeMantle();
      }
    }
  }

  private void closeMantle() {
    try {
      mantle.close();
    } catch (RuntimeException | Error failure) {
      UnsavedMantles.keep(mantle);
      throw failure;
    }
  }

  @Override
  public void onTick() {
    if (retired.contains(world)) {
      close(world, this);
      return;
    }
    trackPlayers();
    long now = System.currentTimeMillis();
    if (now < nextUpkeep) {
      return;
    }
    nextUpkeep = now + UPKEEP_MILLIS;
    UnsavedMantles.retry(MultiBurst.burst, now);
    if (mantle.getLoadedRegionCount() > 0) {
      upkeep.requestEviction(occupiedRegions());
    }
  }

  // Each position is read on the thread that owns the player. On Folia that is rarely the one this runs on.
  void trackPlayers() {
    List<Player> present = world.getPlayers();
    Set<UUID> ids = new HashSet<>();
    for (Player player : present) {
      ids.add(player.getUniqueId());
    }
    players.retain(ids);
    boolean regionized = Tasks.isFoliaThreading();
    for (Player player : present) {
      if (regionized && !J.isOwnedByCurrentRegion(player)) {
        J.runEntity(player, () -> track(player));
      } else {
        track(player);
      }
    }
  }

  private void track(Player player) {
    Location location = player.getLocation();
    if (location.getWorld() == world) {
      track(player.getUniqueId(), location);
    }
  }

  private void track(UUID player, Location location) {
    upkeep.requestLoads(players.move(player, location.getBlockX(), location.getBlockZ()));
  }

  Set<Long> occupiedRegions() {
    return players.occupied();
  }

  @FunctionalInterface
  private interface SectionReader {
    Matter read(CountingDataInputStream in) throws IOException;
  }

  // Consumes a Spatial slice whose values are a fixed number of bytes each and keeps none of them.
  private static final class DroppedSlice extends AdaptMatter<Object> {
    private final int valueBytes;

    private DroppedSlice(int valueBytes) {
      super(16, 16, 16, Object.class);
      this.valueBytes = valueBytes;
    }

    @Override
    public void writeNode(Object value, DataOutputStream dos) {
      throw new UnsupportedOperationException("A dropped slice is never written");
    }

    @Override
    public Object readNode(DataInputStream din) throws IOException {
      din.skipNBytes(valueBytes);
      return new Object();
    }
  }
}
