package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * One ability's record of the blocks players placed: who placed each, when, and as what. Each player keeps at most
 * {@code capPerPlayer} placements, oldest forgotten first, and a placement is forgotten once its block changes type.
 */
public final class PlacedBlocks {
  private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST,
      BlockFace.UP, BlockFace.DOWN};
  private final Map<Key, Placement> placed = new ConcurrentHashMap<>();
  private final Map<UUID, ConcurrentLinkedDeque<Key>> order = new ConcurrentHashMap<>();
  private final int capPerPlayer;

  public PlacedBlocks(int capPerPlayer) {
    this.capPerPlayer = Math.max(1, capPerPlayer);
  }

  /** A block {@code owner} placed at {@code atMillis} as {@code type}. */
  public record Placement(UUID owner, long atMillis, Id type) {
    public boolean placedWithin(long now, long maxAgeMillis) {
      return now - atMillis <= maxAgeMillis;
    }
  }

  /** Records {@code block}, as it is now, as placed by {@code player} now. */
  public void record(PlayerRef player, BlockRef block) {
    record(player.uuid(), block, System.currentTimeMillis());
  }

  public void record(UUID owner, BlockRef block, long atMillis) {
    Key key = Key.of(block);
    Placement previous = placed.put(key, new Placement(owner, atMillis, block.type()));
    ConcurrentLinkedDeque<Key> keys = order.computeIfAbsent(owner, (UUID unused) -> new ConcurrentLinkedDeque<>());
    if (previous != null) {
      ConcurrentLinkedDeque<Key> old = order.get(previous.owner());
      if (old != null) {
        old.remove(key);
      }
    }
    keys.addLast(key);
    while (keys.size() > capPerPlayer) {
      Key oldest = keys.pollFirst();
      if (oldest != null) {
        placed.remove(oldest);
      }
    }
  }

  /** The placement at {@code block} while the block still has the placed type, else null. */
  public @Nullable Placement at(BlockRef block) {
    if (placed.isEmpty()) {
      return null;
    }
    Key key = Key.of(block);
    Placement placement = placed.get(key);
    if (placement == null) {
      return null;
    }
    if (!placement.type().equals(block.type())) {
      forget(block);
      return null;
    }
    return placement;
  }

  /** The placement recorded at {@code block} whatever the block is now, or null. */
  public @Nullable Placement recorded(BlockRef block) {
    return placed.isEmpty() ? null : placed.get(Key.of(block));
  }

  /** True when {@code owner} placed {@code block} at most {@code maxAgeMillis} ago and it is unchanged. */
  public boolean placedBy(BlockRef block, UUID owner, long maxAgeMillis) {
    Placement placement = at(block);
    return placement != null && placement.owner().equals(owner)
        && placement.placedWithin(System.currentTimeMillis(), maxAgeMillis);
  }

  /** True when {@code owner} placed {@code block} and it is unchanged, however long ago. */
  public boolean placedBy(BlockRef block, UUID owner) {
    return placedBy(block, owner, Long.MAX_VALUE);
  }

  public void forget(BlockRef block) {
    Placement removed = placed.remove(Key.of(block));
    if (removed != null) {
      ConcurrentLinkedDeque<Key> keys = order.get(removed.owner());
      if (keys != null) {
        keys.remove(Key.of(block));
      }
    }
  }

  /** Forgets everything {@code owner} placed. */
  public void forget(UUID owner) {
    ConcurrentLinkedDeque<Key> keys = order.remove(owner);
    if (keys != null) {
      for (Key key : keys) {
        placed.remove(key);
      }
    }
  }

  /** The unchanged blocks {@code owner} placed at most {@code maxAgeMillis} ago in loaded worlds, newest first. */
  public List<BlockRef> recent(UUID owner, long maxAgeMillis) {
    ConcurrentLinkedDeque<Key> keys = order.get(owner);
    if (keys == null) {
      return List.of();
    }
    long now = System.currentTimeMillis();
    List<BlockRef> blocks = new ArrayList<>();
    Iterator<Key> newest = keys.descendingIterator();
    while (newest.hasNext()) {
      Key key = newest.next();
      Placement placement = placed.get(key);
      if (placement == null) {
        continue;
      }
      if (!placement.placedWithin(now, maxAgeMillis)) {
        break;
      }
      WorldRef world = AdaptApi.platform().host().world(key.worldId());
      if (world != null && world.isChunkLoaded(key.pos().x() >> 4, key.pos().z() >> 4)) {
        BlockRef block = world.blockAt(key.pos());
        if (placement.type().equals(block.type())) {
          blocks.add(block);
        }
      }
    }
    return blocks;
  }

  /**
   * The blocks touching {@code start} face to face, and those touching them, that {@code owner} placed as the same type
   * as {@code start} at most {@code maxAgeMillis} ago; at most {@code most}, nearest first, {@code start} left out.
   */
  public List<BlockRef> connected(BlockRef start, UUID owner, long maxAgeMillis, int most) {
    List<BlockRef> found = new ArrayList<>();
    if (most <= 0) {
      return found;
    }
    Id type = start.type();
    Set<Key> seen = new HashSet<>();
    seen.add(Key.of(start));
    Deque<BlockRef> open = new ArrayDeque<>();
    open.add(start);
    while (!open.isEmpty() && found.size() < most) {
      BlockRef next = open.poll();
      for (BlockFace side : SIDES) {
        BlockRef neighbor = next.relative(side);
        if (!seen.add(Key.of(neighbor)) || !type.equals(neighbor.type()) || !placedBy(neighbor, owner, maxAgeMillis)) {
          continue;
        }
        found.add(neighbor);
        open.add(neighbor);
        if (found.size() >= most) {
          break;
        }
      }
    }
    return found;
  }

  public boolean isEmpty() {
    return placed.isEmpty();
  }

  public void clear() {
    placed.clear();
    order.clear();
  }

  private record Key(UUID worldId, BlockPos pos) {
    private static Key of(BlockRef block) {
      return new Key(block.world().uid(), block.pos());
    }
  }
}
