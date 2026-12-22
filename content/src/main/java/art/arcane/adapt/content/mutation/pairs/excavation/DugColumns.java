package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.UUID;

/**
 * The columns a player dug downward, kept in the chunk they lie in for a while: who dug it, its top and bottom, and
 * when the claim ends. A shaft is finished only where this says the player dug it.
 */
final class DugColumns {
  private static final int WIDTH = 4;
  private static final int BIAS = 2048;
  private static final int MAX_BYTES = 4096;
  private static final long[] NONE = new long[0];

  private final MutationStore.ChunkSlot<long[]> slot;

  /** One kept column: its cell, the owner, and the cells it spans. */
  record Entry(UUID owner, int x, int z, int top, int bottom, long until) {
  }

  DugColumns(MutationStore.ChunkSlot<long[]> slot) {
    this.slot = slot;
  }

  /** Keeps the column at ({@code x}, {@code z}) from {@code bottom} to {@code top} as {@code player}'s for {@code millis}. */
  void record(PlayerRef player, WorldRef world, int x, int z, int top, int bottom, long millis) {
    long now = AdaptApi.clock().millis();
    long[] kept = slot.get(world, x >> 4, z >> 4);
    long[] all = kept == null ? NONE : kept;
    long[] next = new long[all.length + WIDTH];
    int length = 0;
    for (int at = 0; at + WIDTH <= all.length; at += WIDTH) {
      Entry entry = read(all, at, x >> 4, z >> 4);
      boolean same = entry.owner().equals(player.uuid()) && entry.x() == x && entry.z() == z
          && entry.top() >= bottom - 1 && entry.bottom() <= top + 1;
      if (entry.until() < now || same) {
        continue;
      }
      System.arraycopy(all, at, next, length, WIDTH);
      length += WIDTH;
    }
    int merged = top;
    int low = bottom;
    for (int at = 0; at + WIDTH <= all.length; at += WIDTH) {
      Entry entry = read(all, at, x >> 4, z >> 4);
      if (entry.owner().equals(player.uuid()) && entry.x() == x && entry.z() == z && entry.until() >= now
          && entry.top() >= bottom - 1 && entry.bottom() <= top + 1) {
        merged = Math.max(merged, entry.top());
        low = Math.min(low, entry.bottom());
      }
    }
    long[] stored = Arrays.copyOf(next, length + WIDTH);
    write(stored, length, player.uuid(), x, z, merged, low, now + millis);
    while (stored.length * Long.BYTES > MAX_BYTES) {
      stored = Arrays.copyOfRange(stored, WIDTH, stored.length);
    }
    slot.set(world, x >> 4, z >> 4, stored);
  }

  /** The player's own live column through {@code block}, or null when they did not dig it. */
  @Nullable Entry at(PlayerRef player, BlockRef block) {
    return at(player, block.world(), block.x(), block.y(), block.z());
  }

  @Nullable Entry at(PlayerRef player, WorldRef world, int x, int y, int z) {
    long[] kept = slot.get(world, x >> 4, z >> 4);
    if (kept == null) {
      return null;
    }
    long now = AdaptApi.clock().millis();
    for (int at = 0; at + WIDTH <= kept.length; at += WIDTH) {
      Entry entry = read(kept, at, x >> 4, z >> 4);
      if (entry.owner().equals(player.uuid()) && entry.x() == x && entry.z() == z && entry.until() >= now
          && y >= entry.bottom() && y <= entry.top()) {
        return entry;
      }
    }
    return null;
  }

  private static void write(long[] into, int at, UUID owner, int x, int z, int top, int bottom, long until) {
    into[at] = owner.getMostSignificantBits();
    into[at + 1] = owner.getLeastSignificantBits();
    into[at + 2] = ((long) (bottom + BIAS) & 0xFFFFL) | (((long) (top + BIAS) & 0xFFFFL) << 16)
        | ((long) ((x & 15) | ((z & 15) << 4)) << 32);
    into[at + 3] = until;
  }

  private static Entry read(long[] from, int at, int chunkX, int chunkZ) {
    long packed = from[at + 2];
    int bottom = (int) (packed & 0xFFFFL) - BIAS;
    int top = (int) ((packed >> 16) & 0xFFFFL) - BIAS;
    int cell = (int) ((packed >> 32) & 0xFFL);
    return new Entry(new UUID(from[at], from[at + 1]), (chunkX << 4) | (cell & 15), (chunkZ << 4) | ((cell >> 4) & 15),
        top, bottom, from[at + 3]);
  }
}
