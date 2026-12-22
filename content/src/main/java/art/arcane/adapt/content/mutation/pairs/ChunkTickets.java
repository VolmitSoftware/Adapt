package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Chunk tickets shared by every Adapt feature that keeps a chunk loaded. The first holder of a chunk adds the
 * ticket and the last one to let go removes it, so a Rift view and a golem job in the same chunk never drop each
 * other's ticket. Everything is let go when Adapt stops.
 */
public final class ChunkTickets {
  private static final Map<ChunkKey, Held> HELD = new HashMap<>();

  private ChunkTickets() {
  }

  private record ChunkKey(UUID world, int x, int z) {
  }

  private record Held(WorldRef world, Set<Object> holders) {
  }

  /** Subscribes the stop listener that lets every ticket go. */
  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Stop());
  }

  /**
   * Keeps the chunk loaded for {@code holder}. True when the ticket is held, already was, or another holder had it;
   * false when the platform refused the ticket, and then nothing is recorded.
   */
  public static boolean hold(WorldRef world, int chunkX, int chunkZ, Object holder) {
    ChunkKey key = new ChunkKey(world.uid(), chunkX, chunkZ);
    synchronized (HELD) {
      Held held = HELD.get(key);
      if (held != null) {
        held.holders().add(holder);
        return true;
      }
      boolean added;
      try {
        added = world.addChunkTicket(chunkX, chunkZ);
      } catch (RuntimeException error) {
        AdaptApi.log().error("Could not add a chunk ticket at " + world.name() + " " + chunkX + ", " + chunkZ, error);
        return false;
      }
      if (!added) {
        return false;
      }
      Set<Object> holders = new HashSet<>();
      holders.add(holder);
      HELD.put(key, new Held(world, holders));
      return true;
    }
  }

  /**
   * Lets go of {@code holder}'s hold on the chunk. The ticket goes when no holder is left, and then
   * {@code requestUnload} asks the world to unload the chunk if nothing else keeps it.
   */
  public static void release(WorldRef world, int chunkX, int chunkZ, Object holder, boolean requestUnload) {
    ChunkKey key = new ChunkKey(world.uid(), chunkX, chunkZ);
    synchronized (HELD) {
      Held held = HELD.get(key);
      if (held == null || !held.holders().remove(holder) || !held.holders().isEmpty()) {
        return;
      }
      HELD.remove(key);
      drop(key, held.world(), requestUnload);
    }
  }

  /** Lets go of every chunk {@code holder} holds, in every world. */
  public static void releaseAll(Object holder) {
    List<Map.Entry<ChunkKey, Held>> emptied = new ArrayList<>();
    synchronized (HELD) {
      Iterator<Map.Entry<ChunkKey, Held>> each = HELD.entrySet().iterator();
      while (each.hasNext()) {
        Map.Entry<ChunkKey, Held> entry = each.next();
        if (entry.getValue().holders().remove(holder) && entry.getValue().holders().isEmpty()) {
          emptied.add(entry);
          each.remove();
        }
      }
      for (Map.Entry<ChunkKey, Held> entry : emptied) {
        drop(entry.getKey(), entry.getValue().world(), false);
      }
    }
  }

  private static void clear() {
    synchronized (HELD) {
      for (Map.Entry<ChunkKey, Held> entry : HELD.entrySet()) {
        drop(entry.getKey(), entry.getValue().world(), false);
      }
      HELD.clear();
    }
  }

  private static void drop(ChunkKey key, WorldRef world, boolean requestUnload) {
    try {
      world.removeChunkTicket(key.x(), key.z());
      if (requestUnload) {
        world.requestChunkUnload(key.x(), key.z());
      }
    } catch (RuntimeException error) {
      AdaptApi.log().error("Could not remove the chunk ticket at " + world.name() + " " + key.x() + ", " + key.z(), error);
    }
  }

  public static final class Stop {
    @Handle
    public void on(AdaptStoppingEvent e) {
      clear();
    }
  }
}
