package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;

/**
 * The blocks explosions and fire took, for Unexploded to put back. An explosion's drops are spawned here rather than by
 * the game, at the game's own yield, and each block's drops are tagged until its window ends: a block may come back only
 * while every one of its drops still lies in the world in full, so a collector beside the blast gets the drops or the
 * block, never both. Burned blocks drop nothing and need no check. Only these two losses are recorded.
 */
final class BlastJournal {
  /** When a dropped stack stops being held for its block, in epoch milliseconds; a tagged stack never merges before. */
  private static final DataKey<Long> HELD_UNTIL = DataKey.adapt("unexploded_held_until", DataCodecs.LONG);
  private final Map<UUID, Map<Long, LinkedHashMap<BlockPos, Loss>>> worlds = new ConcurrentHashMap<>();

  /**
   * Records each of {@code blocks} the explosion is about to break and drops what the game would at {@code yield},
   * holding the drops of the blocks {@code restorable} accepts for {@code keepMillis}.
   */
  void exploded(List<BlockRef> blocks, float yield, Predicate<BlockRef> restorable, Predicate<BlockRef> dropsNothing,
                long keepMillis, int perChunk, DoubleSupplier random) {
    long now = AdaptApi.clock().millis();
    ItemRef bare = AdaptApi.platform().host().items().empty();
    for (BlockRef block : blocks) {
      if (block.isAir()) {
        continue;
      }
      BlockStateRef state = block.state();
      List<Drop> drops = new ArrayList<>();
      if (!dropsNothing.test(block) && random.getAsDouble() < yield) {
        for (ItemRef item : block.drops(bare, null)) {
          if (item == null || item.isEmpty()) {
            continue;
          }
          ItemEntityRef entity = block.world().dropItemNaturally(block.center().position(), item.copy());
          if (entity != null) {
            entity.data().set(HELD_UNTIL, now + keepMillis);
            drops.add(new Drop(entity, item.type(), item.amount()));
          }
        }
      }
      if (restorable.test(block)) {
        record(block.world(), new Loss(block.pos(), state, now, List.copyOf(drops)), perChunk, now - keepMillis);
      }
    }
  }

  /** Records a block fire is about to burn away. */
  void burned(BlockRef block, long keepMillis, int perChunk) {
    long now = AdaptApi.clock().millis();
    record(block.world(), new Loss(block.pos(), block.state(), now, List.of()), perChunk, now - keepMillis);
  }

  /** Whether {@code entity} is a dropped stack still held for the block it came from. */
  static boolean held(EntityRef entity) {
    Long until = entity.data().get(HELD_UNTIL);
    return until != null && until > AdaptApi.clock().millis();
  }

  /**
   * Takes out of the journal every loss in {@code world} within {@code radius} of {@code center} that happened within
   * {@code windowMillis}, lowest first, then nearest.
   */
  List<Loss> claim(WorldRef world, Loc center, double radius, long windowMillis) {
    Map<Long, LinkedHashMap<BlockPos, Loss>> chunks = worlds.get(world.uid());
    if (chunks == null) {
      return List.of();
    }
    long since = AdaptApi.clock().millis() - windowMillis;
    double reach = radius * radius;
    List<Loss> found = new ArrayList<>();
    int lowChunkX = (int) Math.floor((center.x() - radius) / 16D);
    int highChunkX = (int) Math.floor((center.x() + radius) / 16D);
    int lowChunkZ = (int) Math.floor((center.z() - radius) / 16D);
    int highChunkZ = (int) Math.floor((center.z() + radius) / 16D);
    for (int chunkX = lowChunkX; chunkX <= highChunkX; chunkX++) {
      for (int chunkZ = lowChunkZ; chunkZ <= highChunkZ; chunkZ++) {
        LinkedHashMap<BlockPos, Loss> losses = chunks.get(chunkKey(chunkX, chunkZ));
        if (losses == null) {
          continue;
        }
        synchronized (losses) {
          Iterator<Loss> each = losses.values().iterator();
          while (each.hasNext()) {
            Loss loss = each.next();
            if (loss.at() >= since && Loc.of(world, loss.pos()).add(0.5D, 0.5D, 0.5D).distanceSquared(center) <= reach) {
              found.add(loss);
              each.remove();
            }
          }
        }
      }
    }
    found.sort(Comparator.comparingInt((Loss loss) -> loss.pos().y())
        .thenComparingDouble((Loss loss) -> Loc.of(world, loss.pos()).distanceSquared(center)));
    return found;
  }

  /** Puts back losses {@link #claim} took that were not rewound, so a later rewind can still reach them. */
  void unclaim(WorldRef world, List<Loss> losses, int perChunk) {
    long expired = Long.MIN_VALUE;
    for (Loss loss : losses) {
      record(world, loss, perChunk, expired);
    }
  }

  void clear() {
    worlds.clear();
  }

  private void record(WorldRef world, Loss loss, int perChunk, long expired) {
    BlockPos pos = loss.pos();
    LinkedHashMap<BlockPos, Loss> losses = worlds.computeIfAbsent(world.uid(),
        (UUID id) -> new ConcurrentHashMap<>()).computeIfAbsent(chunkKey(pos.x() >> 4, pos.z() >> 4),
        (Long key) -> new LinkedHashMap<>());
    synchronized (losses) {
      losses.values().removeIf((Loss old) -> old.at() < expired);
      if (losses.containsKey(pos) || losses.size() < perChunk) {
        losses.putIfAbsent(pos, loss);
      }
    }
  }

  private static long chunkKey(int chunkX, int chunkZ) {
    return ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
  }

  /** One lost block: where, what it was, when, and the drops it left. */
  record Loss(BlockPos pos, BlockStateRef state, long at, List<Drop> drops) {
    /** Whether every drop still lies in the world in full. */
    boolean dropsIntact() {
      for (Drop drop : drops) {
        if (!drop.intact()) {
          return false;
        }
      }
      return true;
    }

    /** Removes the drops, which go back into the block. */
    void takeDrops() {
      for (Drop drop : drops) {
        drop.entity().remove();
      }
    }
  }

  /** One stack a lost block dropped, and how much of it there was. */
  record Drop(ItemEntityRef entity, Id type, int amount) {
    boolean intact() {
      if (!entity.isValid()) {
        return false;
      }
      ItemRef now = entity.item();
      return now != null && type.equals(now.type()) && now.amount() >= amount;
    }
  }

  /** The block types whose loss is never recorded: anything holding items, plus the listed types. */
  static boolean excluded(BlockRef block, Set<String> types) {
    return block.blockInventory() != null || types.contains(block.type().toString())
        || block.type().path().endsWith("_bed");
  }
}
