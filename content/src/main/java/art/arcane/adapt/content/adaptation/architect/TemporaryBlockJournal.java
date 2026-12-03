package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Arrays;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Positions of blocks an adaptation changed for a while, kept in their chunk's data so a restart or a crash cannot
 * leave the change behind: every journaled position is handed to the recovery when its chunk next loads, then
 * forgotten. Each entry carries a small tag (0 to {@link #MAX_TAG}) the owner can use to remember what stood there.
 */
public final class TemporaryBlockJournal {
  public static final int MAX_TAG = 2047;
  private static final int MAX_JOURNALED_BLOCKS_PER_CHUNK = 4096;
  private static final int MAX_RECOVERY_CHUNKS_PER_TICK = 32;
  private static final int POSITION_BITS = 0xFFFFF;
  private final SimpleAdaptation<?> owner;
  private final DataKey<int[]> journalKey;
  private final Recovery recovery;
  private final Queue<ChunkRecovery> recoveryQueue = new ConcurrentLinkedQueue<>();
  private final Set<ChunkRecovery> queuedRecoveries = ConcurrentHashMap.newKeySet();
  private final AtomicBoolean recoveryScheduled = new AtomicBoolean();

  /** Puts a journaled block right after a restart; runs on the block's region thread. */
  @FunctionalInterface
  public interface Recovery {
    void recover(BlockRef block, int tag);
  }

  /** Keep {@code journal} stable: it names the chunk data the positions are kept under. */
  public TemporaryBlockJournal(SimpleAdaptation<?> owner, String journal, Recovery recovery) {
    this.owner = owner;
    this.journalKey = DataKey.adapt(journal, DataCodecs.INT_ARRAY);
    this.recovery = recovery;
  }

  /** Journals the block with tag 0; false when its chunk's journal is full. */
  public boolean journal(BlockRef block) {
    return journal(block, 0);
  }

  /** Journals the block with {@code tag}; a position already journaled keeps its first tag. False when the chunk is full. */
  public boolean journal(BlockRef block, int tag) {
    if (tag < 0 || tag > MAX_TAG) {
      throw new IllegalArgumentException("Journal tag out of range: " + tag);
    }
    DataHolder data = block.world().chunkData(block.x() >> 4, block.z() >> 4);
    int position = encodeBlock(block.x() & 15, block.y(), block.z() & 15, block.world().minHeight());
    int[] journal = data.get(journalKey);
    if (journal == null) {
      data.set(journalKey, new int[]{position | (tag << 20)});
      return true;
    }
    for (int existing : journal) {
      if ((existing & POSITION_BITS) == position) {
        return true;
      }
    }
    if (journal.length >= MAX_JOURNALED_BLOCKS_PER_CHUNK) {
      return false;
    }
    int[] expanded = Arrays.copyOf(journal, journal.length + 1);
    expanded[journal.length] = position | (tag << 20);
    data.set(journalKey, expanded);
    return true;
  }

  public void unjournal(BlockRef block) {
    DataHolder data = block.world().chunkData(block.x() >> 4, block.z() >> 4);
    int[] journal = data.get(journalKey);
    if (journal == null || journal.length == 0) {
      return;
    }

    int position = encodeBlock(block.x() & 15, block.y(), block.z() & 15, block.world().minHeight());
    int found = -1;
    for (int index = 0; index < journal.length; index++) {
      if ((journal[index] & POSITION_BITS) == position) {
        found = index;
        break;
      }
    }
    if (found < 0) {
      return;
    }
    if (journal.length == 1) {
      data.remove(journalKey);
      return;
    }

    int[] compacted = new int[journal.length - 1];
    System.arraycopy(journal, 0, compacted, 0, found);
    System.arraycopy(journal, found + 1, compacted, found, journal.length - found - 1);
    data.set(journalKey, compacted);
  }

  public void on(ChunkEvent event) {
    if (event.phase() == ChunkEvent.Phase.LOAD) {
      queueChunkRecovery(event.world(), event.chunk().x(), event.chunk().z());
    }
  }

  /** Recovers journaled blocks in every loaded chunk; call when the owner starts. */
  public void recoverLoadedChunks() {
    for (WorldRef world : AdaptApi.platform().host().worlds()) {
      for (ChunkPos chunk : world.loadedChunks()) {
        queueChunkRecovery(world, chunk.x(), chunk.z());
      }
    }
  }

  /** Drops queued recoveries; call when the owner stops. */
  public void stop() {
    recoveryQueue.clear();
    queuedRecoveries.clear();
    recoveryScheduled.set(false);
  }

  private void queueChunkRecovery(WorldRef world, int chunkX, int chunkZ) {
    if (!owner.isRuntimeRegistered()) {
      return;
    }
    ChunkRecovery chunk = new ChunkRecovery(world, chunkX, chunkZ);
    if (!queuedRecoveries.add(chunk)) {
      return;
    }
    recoveryQueue.add(chunk);
    if (recoveryScheduled.compareAndSet(false, true)) {
      AdaptApi.scheduler().runGlobal(this::drainRecoveryQueue, 1);
    }
  }

  private void drainRecoveryQueue() {
    if (!owner.isRuntimeRegistered()) {
      recoveryQueue.clear();
      recoveryScheduled.set(false);
      return;
    }

    int dispatched = 0;
    ChunkRecovery chunk;
    while (dispatched < MAX_RECOVERY_CHUNKS_PER_TICK && (chunk = recoveryQueue.poll()) != null) {
      ChunkRecovery current = chunk;
      queuedRecoveries.remove(current);
      Loc anchor = new Loc(current.world(), (current.chunkX() << 4) + 8, current.world().minHeight(),
          (current.chunkZ() << 4) + 8);
      AdaptApi.scheduler().runAt(anchor, () -> recoverChunk(current));
      dispatched++;
    }

    recoveryScheduled.set(false);
    if (!recoveryQueue.isEmpty() && recoveryScheduled.compareAndSet(false, true)) {
      AdaptApi.scheduler().runGlobal(this::drainRecoveryQueue, 1);
    }
  }

  private void recoverChunk(ChunkRecovery chunk) {
    WorldRef world = chunk.world();
    if (!world.isChunkLoaded(chunk.chunkX(), chunk.chunkZ())) {
      return;
    }

    DataHolder data = world.chunkData(chunk.chunkX(), chunk.chunkZ());
    int[] journal = data.get(journalKey);
    if (journal == null || journal.length == 0) {
      return;
    }

    int limit = Math.min(journal.length, MAX_JOURNALED_BLOCKS_PER_CHUNK);
    for (int index = 0; index < limit; index++) {
      int encoded = journal[index];
      int y = decodeY(encoded, world.minHeight());
      if (y < world.minHeight() || y >= world.maxHeight()) {
        continue;
      }
      recovery.recover(world.blockAt((chunk.chunkX() << 4) + decodeX(encoded), y, (chunk.chunkZ() << 4) + decodeZ(encoded)),
          decodeTag(encoded));
    }
    if (journal.length > limit) {
      data.set(journalKey, Arrays.copyOfRange(journal, limit, journal.length));
      queueChunkRecovery(world, chunk.chunkX(), chunk.chunkZ());
    } else {
      data.remove(journalKey);
    }
  }

  static int encodeBlock(int localX, int y, int localZ, int minHeight) {
    return (((y - minHeight) & 0xFFF) << 8) | ((localZ & 15) << 4) | (localX & 15);
  }

  static int decodeX(int encoded) {
    return encoded & 15;
  }

  static int decodeZ(int encoded) {
    return (encoded >>> 4) & 15;
  }

  static int decodeY(int encoded, int minHeight) {
    return minHeight + ((encoded >>> 8) & 0xFFF);
  }

  static int decodeTag(int encoded) {
    return (encoded >>> 20) & MAX_TAG;
  }

  private record ChunkRecovery(WorldRef world, int chunkX, int chunkZ) {
  }
}
