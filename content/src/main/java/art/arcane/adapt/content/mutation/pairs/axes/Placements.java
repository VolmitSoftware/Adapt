package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocks the Axes and Architect abilities count as a player's recent placements, as Mason's Eraser counts them: the
 * blocks they placed by hand and the bridges Felled Bridge laid. Entries go stale after a while and the record is
 * bounded. A spot counts only while it still holds a block its recorded item places and no block entity, so contents
 * and block data are never wrecked and a block that later fills the spot is not taken for the placement.
 */
final class Placements {
  private static final long FRESH_MILLIS = 300_000L;
  private static final int MAX_TRACKED = 8_192;
  private static final Map<Key, Placed> PLACED = new ConcurrentHashMap<>();

  private Placements() {
  }

  /** Records {@code block} as placed by {@code player} now from an item of {@code item}. */
  static void record(PlayerRef player, BlockRef block, Id item) {
    if (PLACED.size() >= MAX_TRACKED) {
      long stale = System.currentTimeMillis() - FRESH_MILLIS;
      PLACED.entrySet().removeIf((Map.Entry<Key, Placed> entry) -> entry.getValue().at() < stale);
      if (PLACED.size() >= MAX_TRACKED) {
        return;
      }
    }
    PLACED.put(Key.of(block), new Placed(player.uuid(), System.currentTimeMillis(), item, ArchitectDemolition.useCounters(block.state())));
  }

  /** The item {@code block} was placed from when it is a fresh placement of {@code player} still standing; else null. */
  static @Nullable Id placedItem(PlayerRef player, BlockRef block) {
    Placed placed = PLACED.get(Key.of(block));
    if (placed == null || !placed.owner().equals(player.uuid())
        || System.currentTimeMillis() - placed.at() > FRESH_MILLIS) {
      return null;
    }
    return placed.item().equals(block.state().placementItem()) && placed.uses().equals(ArchitectDemolition.useCounters(block.state()))
        && block.blockEntityData() == null && block.blockInventory() == null && !block.hasData() ? placed.item() : null;
  }

  /** Whether {@code block} is a fresh placement of {@code player} still standing. */
  static boolean placedBy(PlayerRef player, BlockRef block) {
    return placedItem(player, block) != null;
  }

  /** Forgets {@code block}. */
  static void forget(BlockRef block) {
    PLACED.remove(Key.of(block));
  }

  /** Forgets every placement of {@code owner}. */
  static void forgetOwner(UUID owner) {
    PLACED.values().removeIf((Placed placed) -> placed.owner().equals(owner));
  }

  static void clear() {
    PLACED.clear();
  }

  private record Key(UUID world, BlockPos pos) {
    static Key of(BlockRef block) {
      return new Key(block.world().uid(), block.pos());
    }
  }

  private record Placed(UUID owner, long at, Id item, Map<String, String> uses) {
  }
}
