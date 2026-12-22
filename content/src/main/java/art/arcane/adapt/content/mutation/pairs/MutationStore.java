package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.event.SkillUnmutateEvent;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.platform.data.DataCodec;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.data.DataValue;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Persistent records a mutation ability keeps for a player, a chunk or a world, stored under
 * {@code adapt:mut/<ability id path>/<key>} so two abilities never share data. Each slot refuses a value whose stored
 * form is larger than its byte cap. Splitting a mutation wipes the player slots of that pair's abilities; chunk and
 * world slots belong to the world and stay.
 */
public final class MutationStore {
  private static final Map<Id, Kind> KINDS = new ConcurrentHashMap<>();
  private static final Map<SkillPair, Set<Id>> PLAYER_KEYS = new ConcurrentHashMap<>();

  private MutationStore() {
  }

  private enum Kind {
    PLAYER, CHUNK, WORLD
  }

  /** A record saved with the player file. Read and write it on the player's thread. */
  public static <T> PlayerSlot<T> player(PairAbility<?> owner, String key, DataCodec<T> codec, int maxBytes) {
    DataKey<T> dataKey = key(owner, key, codec, Kind.PLAYER);
    PLAYER_KEYS.computeIfAbsent(owner.getSlot().pair(), (SkillPair ignored) -> ConcurrentHashMap.newKeySet())
        .add(dataKey.id());
    return new PlayerSlot<>(dataKey, maxBytes);
  }

  /** A record saved with one chunk. Read and write it on the chunk's region thread. */
  public static <T> ChunkSlot<T> chunk(PairAbility<?> owner, String key, DataCodec<T> codec, int maxBytes) {
    return new ChunkSlot<>(key(owner, key, codec, Kind.CHUNK), maxBytes);
  }

  /** A record saved with a world, in its spawn chunk. Read and write it on that chunk's region thread. */
  public static <T> WorldSlot<T> world(PairAbility<?> owner, String key, DataCodec<T> codec, int maxBytes) {
    return new WorldSlot<>(key(owner, key, codec, Kind.WORLD), maxBytes);
  }

  /** Subscribes the listener that wipes a pair's player slots when the player splits the mutation. */
  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Unmutate());
  }

  private static <T> DataKey<T> key(PairAbility<?> owner, String key, DataCodec<T> codec, Kind kind) {
    Id id = Id.adapt("mut/" + owner.getId().path() + "/" + key);
    Kind before = KINDS.putIfAbsent(id, kind);
    if (before != null && before != kind) {
      throw new IllegalArgumentException(id + " is already a " + before.name().toLowerCase(Locale.ROOT) + " slot");
    }
    return DataKey.of(id, codec);
  }

  private static <T> boolean write(DataHolder data, DataKey<T> key, int maxBytes, @Nullable T value) {
    if (value == null) {
      data.remove(key);
      return true;
    }
    if (bytes(key.codec().encode(value)) > maxBytes) {
      return false;
    }
    data.set(key, value);
    return true;
  }

  static int bytes(DataValue value) {
    return switch (value) {
      case DataValue.ByteValue ignored -> 1;
      case DataValue.ShortValue ignored -> 2;
      case DataValue.IntValue ignored -> 4;
      case DataValue.LongValue ignored -> 8;
      case DataValue.FloatValue ignored -> 4;
      case DataValue.DoubleValue ignored -> 8;
      case DataValue.StringValue text -> text.value().getBytes(StandardCharsets.UTF_8).length;
      case DataValue.ByteArrayValue array -> array.value().length;
      case DataValue.IntArrayValue array -> array.value().length * 4;
      case DataValue.LongArrayValue array -> array.value().length * 8;
      case DataValue.StringListValue list -> list.value().stream()
          .mapToInt((String line) -> line.getBytes(StandardCharsets.UTF_8).length + 2).sum();
    };
  }

  public static final class PlayerSlot<T> {
    private final DataKey<T> key;
    private final int maxBytes;

    private PlayerSlot(DataKey<T> key, int maxBytes) {
      this.key = key;
      this.maxBytes = maxBytes;
    }

    public @Nullable T get(PlayerRef player) {
      return player.data().get(key);
    }

    public T getOr(PlayerRef player, Supplier<T> empty) {
      T value = get(player);
      return value == null ? empty.get() : value;
    }

    /** Stores {@code value}; null removes it. False, with the old value kept, when it is over the byte cap. */
    public boolean set(PlayerRef player, @Nullable T value) {
      return write(player.data(), key, maxBytes, value);
    }

    public void clear(PlayerRef player) {
      player.data().remove(key);
    }
  }

  /** Reads and writes nothing while the chunk is unloaded; it never loads one. */
  public static final class ChunkSlot<T> {
    private final DataKey<T> key;
    private final int maxBytes;

    private ChunkSlot(DataKey<T> key, int maxBytes) {
      this.key = key;
      this.maxBytes = maxBytes;
    }

    public @Nullable T get(WorldRef world, int chunkX, int chunkZ) {
      return world.isChunkLoaded(chunkX, chunkZ) ? world.chunkData(chunkX, chunkZ).get(key) : null;
    }

    /** Stores {@code value}; null removes it. False when the chunk is unloaded or the value is over the byte cap. */
    public boolean set(WorldRef world, int chunkX, int chunkZ, @Nullable T value) {
      return world.isChunkLoaded(chunkX, chunkZ) && write(world.chunkData(chunkX, chunkZ), key, maxBytes, value);
    }
  }

  /** Kept in the chunk holding the world spawn; reads null and writes nothing while that chunk is unloaded. */
  public static final class WorldSlot<T> {
    private final DataKey<T> key;
    private final int maxBytes;

    private WorldSlot(DataKey<T> key, int maxBytes) {
      this.key = key;
      this.maxBytes = maxBytes;
    }

    public @Nullable T get(WorldRef world) {
      Loc spawn = world.spawnLocation();
      return world.isChunkLoaded(spawn.chunkX(), spawn.chunkZ())
          ? world.chunkData(spawn.chunkX(), spawn.chunkZ()).get(key) : null;
    }

    /** Stores {@code value}; null removes it. False when the spawn chunk is unloaded or the value is over the cap. */
    public boolean set(WorldRef world, @Nullable T value) {
      Loc spawn = world.spawnLocation();
      return world.isChunkLoaded(spawn.chunkX(), spawn.chunkZ())
          && write(world.chunkData(spawn.chunkX(), spawn.chunkZ()), key, maxBytes, value);
    }
  }

  public static final class Unmutate {
    @Handle(priority = EventPriority.MONITOR)
    public void on(SkillUnmutateEvent e) {
      Set<Id> keys = PLAYER_KEYS.get(e.pair());
      if (keys == null) {
        return;
      }
      DataHolder data = e.player().data();
      for (Id id : keys) {
        data.remove(id);
      }
    }
  }
}
