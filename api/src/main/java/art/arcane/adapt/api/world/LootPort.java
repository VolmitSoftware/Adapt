package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Vanilla loot tables: the unrolled table of a generated container or suspicious block, and single rolls of a table
 * or a mob's death loot that touch no container. Reads never roll. A player-placed container never has a table.
 * Callers pay only for natural kills and unopened generated containers. Where {@link #available()} is false every
 * read is null and every roll is empty.
 */
@ApiStatus.Experimental
public interface LootPort {
  LootPort NONE = new LootPort() {
  };

  static LootPort current() {
    return Engine.port(LootPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** The table a generated container will fill from when first opened; null once rolled, or for a placed one. */
  default @Nullable Id lootTable(BlockRef container) {
    return null;
  }

  /** Rolls {@code lootTable} once as chest loot at {@code at} for {@code looter}, with {@code luck} added. */
  default List<ItemRef> roll(Id lootTable, Loc at, PlayerRef looter, int luck) {
    return List.of();
  }

  /**
   * Rolls the suspicious block's own table once and clears it, so brushing the block afterwards finds nothing more.
   * Empty when the block has no table left.
   */
  default List<ItemRef> rollBrush(BlockRef suspicious, PlayerRef player) {
    return List.of();
  }

  /** Rolls the victim's death loot once as if {@code killer} killed it holding Looting {@code looting}. */
  default List<ItemRef> rollMob(LivingRef victim, PlayerRef killer, int looting) {
    return List.of();
  }
}
