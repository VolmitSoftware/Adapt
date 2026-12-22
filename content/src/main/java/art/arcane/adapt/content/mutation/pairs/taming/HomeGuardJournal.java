package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.architect.BlockRestore;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Home Guard's blocks taken out of a blast while their owner was away, kept in the chunk they stood in until the owner
 * is back, and dropped once older than the rebuild window. Entries read {@code owner|millis|x|y|z|state}.
 */
final class HomeGuardJournal {
  private static final String SEPARATOR = "|";
  private static final int FIELDS = 6;

  private final MutationStore.ChunkSlot<List<String>> slot;
  /** World, then the chunks known to hold entries, so a returning owner need not read every loaded chunk. */
  private final Map<UUID, Set<ChunkPos>> known = new ConcurrentHashMap<>();

  HomeGuardJournal(PairAbility<?> owner, int maxBytes) {
    slot = MutationStore.chunk(owner, "journal", DataCodecs.STRING_LIST, maxBytes);
  }

  /** Keeps {@code saved} for {@code owner}; false for the blocks of a chunk whose journal is full. */
  boolean save(UUID owner, long now, long window, List<BlockRestore.Saved> saved) {
    Map<ChunkPos, List<BlockRestore.Saved>> byChunk = new LinkedHashMap<>();
    for (BlockRestore.Saved entry : saved) {
      byChunk.computeIfAbsent(new ChunkPos(entry.block().x() >> 4, entry.block().z() >> 4),
          (ChunkPos ignored) -> new ArrayList<>()).add(entry);
    }
    boolean all = true;
    for (Map.Entry<ChunkPos, List<BlockRestore.Saved>> chunk : byChunk.entrySet()) {
      WorldRef world = chunk.getValue().getFirst().block().world();
      ChunkPos pos = chunk.getKey();
      List<String> lines = fresh(read(world, pos), now, window);
      for (BlockRestore.Saved entry : chunk.getValue()) {
        lines.add(owner + SEPARATOR + now + SEPARATOR + entry.block().x() + SEPARATOR + entry.block().y() + SEPARATOR
            + entry.block().z() + SEPARATOR + entry.state().asString());
      }
      if (slot.set(world, pos.x(), pos.z(), lines)) {
        known.computeIfAbsent(world.uid(), (UUID ignored) -> ConcurrentHashMap.newKeySet()).add(pos);
      } else {
        all = false;
      }
    }
    return all;
  }

  /** Takes the entries of {@code owner} in the chunk that are still inside the window, and drops stale ones. */
  List<BlockRestore.Saved> take(WorldRef world, ChunkPos pos, UUID owner, long now, long window) {
    List<String> lines = read(world, pos);
    if (lines.isEmpty()) {
      return List.of();
    }
    List<String> kept = new ArrayList<>();
    List<BlockRestore.Saved> taken = new ArrayList<>();
    String prefix = owner + SEPARATOR;
    for (String line : fresh(lines, now, window)) {
      if (!line.startsWith(prefix)) {
        kept.add(line);
        continue;
      }
      BlockRestore.Saved saved = decode(world, line);
      if (saved != null) {
        taken.add(saved);
      }
    }
    slot.set(world, pos.x(), pos.z(), kept.isEmpty() ? null : kept);
    if (kept.isEmpty()) {
      Set<ChunkPos> chunks = known.get(world.uid());
      if (chunks != null) {
        chunks.remove(pos);
      }
    }
    return taken;
  }

  /** The owners with entries in the chunk; remembers the chunk when it has some. */
  Set<UUID> owners(WorldRef world, ChunkPos pos) {
    Set<UUID> owners = new HashSet<>();
    for (String line : read(world, pos)) {
      int end = line.indexOf(SEPARATOR);
      if (end > 0) {
        try {
          owners.add(UUID.fromString(line.substring(0, end)));
        } catch (IllegalArgumentException malformed) {
          AdaptApi.log().verbose("Home Guard skipped a malformed journal entry");
        }
      }
    }
    if (!owners.isEmpty()) {
      known.computeIfAbsent(world.uid(), (UUID ignored) -> ConcurrentHashMap.newKeySet()).add(pos);
    }
    return owners;
  }

  /** The chunks of {@code world} known to hold entries. */
  Set<ChunkPos> chunks(WorldRef world) {
    Set<ChunkPos> chunks = known.get(world.uid());
    return chunks == null ? Set.of() : Set.copyOf(chunks);
  }

  void clear() {
    known.clear();
  }

  private List<String> read(WorldRef world, ChunkPos pos) {
    List<String> lines = world.isChunkLoaded(pos.x(), pos.z()) ? slot.get(world, pos.x(), pos.z()) : null;
    return lines == null ? new ArrayList<>() : new ArrayList<>(lines);
  }

  private static List<String> fresh(List<String> lines, long now, long window) {
    List<String> kept = new ArrayList<>();
    for (String line : lines) {
      String[] parts = line.split("\\" + SEPARATOR, FIELDS);
      try {
        if (parts.length == FIELDS && now - Long.parseLong(parts[1]) < window) {
          kept.add(line);
        }
      } catch (NumberFormatException malformed) {
        AdaptApi.log().verbose("Home Guard dropped a malformed journal entry");
      }
    }
    return kept;
  }

  private static @Nullable BlockRestore.Saved decode(WorldRef world, String line) {
    String[] parts = line.split("\\" + SEPARATOR, FIELDS);
    try {
      BlockStateRef state = state(parts[5]);
      return state == null ? null : new BlockRestore.Saved(world.blockAt(Integer.parseInt(parts[2]),
          Integer.parseInt(parts[3]), Integer.parseInt(parts[4])), state);
    } catch (NumberFormatException malformed) {
      return null;
    }
  }

  /** Reads a state written by {@link BlockStateRef#asString()}: the block id and its bracketed properties. */
  private static @Nullable BlockStateRef state(String text) {
    int open = text.indexOf('[');
    Id type = Id.tryParse(open < 0 ? text : text.substring(0, open));
    BlockStateRef state = type == null ? null : AdaptApi.platform().host().items().blockState(type);
    if (state == null || open < 0 || !text.endsWith("]")) {
      return state;
    }
    for (String property : text.substring(open + 1, text.length() - 1).split(",")) {
      int equals = property.indexOf('=');
      if (equals > 0) {
        try {
          state = state.with(property.substring(0, equals), property.substring(equals + 1));
        } catch (IllegalArgumentException unknown) {
          AdaptApi.log().verbose("Home Guard skipped an unknown block property " + property);
        }
      }
    }
    return state;
  }
}
