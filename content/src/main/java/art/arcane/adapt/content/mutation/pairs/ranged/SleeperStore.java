package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The arrows Sleeper Shot keeps buried, per player oldest first and per chunk, so a chunk that unloads or a player who
 * leaves can hand every arrow back once. Records live in memory only.
 */
final class SleeperStore {
  private final Map<UUID, Deque<Armed>> byOwner = new HashMap<>();
  private final Map<ChunkKey, Set<Armed>> byChunk = new HashMap<>();

  /** One buried arrow: where it lies, what it carried and when it stops waiting. */
  static final class Armed {
    final UUID owner;
    final UUID world;
    final BlockPos block;
    final Loc surface;
    final double damage;
    final ArrowPickup pickup;
    final @Nullable ProjectileSnapshot snapshot;
    final @Nullable ItemRef item;
    final long expiresTick;
    long nextPuffTick;

    Armed(UUID owner, UUID world, BlockPos block, Loc surface, double damage, ArrowPickup pickup,
          @Nullable ProjectileSnapshot snapshot, @Nullable ItemRef item, long expiresTick, long firstPuffTick) {
      this.owner = owner;
      this.world = world;
      this.block = block;
      this.surface = surface;
      this.damage = damage;
      this.pickup = pickup;
      this.snapshot = snapshot;
      this.item = item;
      this.expiresTick = expiresTick;
      this.nextPuffTick = firstPuffTick;
    }

    ChunkKey chunk() {
      return new ChunkKey(world, block.x() >> 4, block.z() >> 4);
    }
  }

  record ChunkKey(UUID world, int x, int z) {
  }

  /** Buries {@code armed}; returns the oldest record of that player it pushed out beyond {@code cap}, or null. */
  synchronized @Nullable Armed add(Armed armed, int cap) {
    Deque<Armed> mine = byOwner.computeIfAbsent(armed.owner, (UUID id) -> new ArrayDeque<>());
    mine.addLast(armed);
    byChunk.computeIfAbsent(armed.chunk(), (ChunkKey key) -> new HashSet<>()).add(armed);
    return mine.size() > Math.max(1, cap) ? remove(mine.peekFirst()) : null;
  }

  /** Forgets {@code armed}; returns it, or null when it was already gone. */
  synchronized @Nullable Armed remove(Armed armed) {
    Deque<Armed> mine = byOwner.get(armed.owner);
    if (mine == null || !mine.remove(armed)) {
      return null;
    }
    if (mine.isEmpty()) {
      byOwner.remove(armed.owner);
    }
    Set<Armed> chunk = byChunk.get(armed.chunk());
    if (chunk != null) {
      chunk.remove(armed);
      if (chunk.isEmpty()) {
        byChunk.remove(armed.chunk());
      }
    }
    return armed;
  }

  synchronized List<Armed> all() {
    List<Armed> all = new ArrayList<>();
    for (Deque<Armed> mine : byOwner.values()) {
      all.addAll(mine);
    }
    return all;
  }

  synchronized List<Armed> of(UUID owner) {
    Deque<Armed> mine = byOwner.get(owner);
    return mine == null ? List.of() : new ArrayList<>(mine);
  }

  synchronized List<Armed> in(UUID world, int chunkX, int chunkZ) {
    Set<Armed> chunk = byChunk.get(new ChunkKey(world, chunkX, chunkZ));
    return chunk == null ? List.of() : new ArrayList<>(chunk);
  }

  synchronized List<Armed> inWorld(UUID owner, UUID world) {
    List<Armed> found = new ArrayList<>();
    for (Armed armed : of(owner)) {
      if (armed.world.equals(world)) {
        found.add(armed);
      }
    }
    return found;
  }

  synchronized boolean isEmpty() {
    return byOwner.isEmpty();
  }

  synchronized void clear() {
    byOwner.clear();
    byChunk.clear();
  }
}
