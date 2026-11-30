package art.arcane.adapt.content.skill;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * One player's item-type walks: the container they have open and a periodic sweep of their own inventory. Touched
 * only on the player's thread.
 */
final class ItemScans {
  static final int REMEMBERED_CONTAINERS = 32;
  private static final double REACH_SQUARED = 16D * 16D;
  private static final long UNFINISHED = -1L;

  private final Map<Object, ContainerMark> marks = new LinkedHashMap<>(16, 0.75F, true) {
    @Override
    protected boolean removeEldestEntry(Map.Entry<Object, ContainerMark> eldest) {
      return size() > REMEMBERED_CONTAINERS;
    }
  };
  private ItemTypeScan container;
  private Object containerKey;
  private BlockRef holderBlock;
  private EntityRef holderEntity;
  private ItemTypeScan sweep;
  private long nextSweepAt;

  /**
   * Starts walking an opened container, resuming an unfinished walk of the same container. False when that container
   * was walked to the end less than {@code rescanMillis} ago.
   */
  boolean open(InventoryRef inventory, BlockRef block, EntityRef entity, long now, long rescanMillis) {
    close();
    Object key = key(block, entity);
    ContainerMark mark = key == null ? null : marks.get(key);
    int start = 0;
    if (mark != null) {
      if (mark.finishedAt() != UNFINISHED && now - mark.finishedAt() < rescanMillis) {
        return false;
      }
      if (mark.finishedAt() == UNFINISHED) {
        start = mark.cursor();
      }
    }
    container = new ItemTypeScan(inventory, start);
    containerKey = key;
    holderBlock = block;
    holderEntity = entity;
    return true;
  }

  /** Stops the container walk, keeping its position for the next open. */
  void close() {
    if (container != null && containerKey != null) {
      marks.put(containerKey, new ContainerMark(container.cursor(), UNFINISHED));
    }
    forgetContainer();
  }

  /**
   * Spends up to {@code budget} slot reads on the open container, then on the player's inventory when a sweep is due.
   * Returns the slots read.
   */
  int step(PlayerRef player, int budget, long now, long sweepMillis, Consumer<Id> fresh) {
    int read = 0;
    if (container != null) {
      if (!holderInReach(player)) {
        close();
      } else {
        read += container.advance(budget, fresh);
        if (container.done()) {
          if (containerKey != null) {
            marks.put(containerKey, new ContainerMark(container.cursor(), now));
          }
          forgetContainer();
        }
      }
    }
    if (read < budget && sweep == null && now >= nextSweepAt) {
      sweep = new ItemTypeScan(player.inventory(), 0);
    }
    if (read < budget && sweep != null) {
      read += sweep.advance(budget - read, fresh);
      if (sweep.done()) {
        sweep = null;
        nextSweepAt = now + Math.max(0L, sweepMillis);
      }
    }
    return read;
  }

  private void forgetContainer() {
    container = null;
    containerKey = null;
    holderBlock = null;
    holderEntity = null;
  }

  private boolean holderInReach(PlayerRef player) {
    Loc at;
    if (holderBlock != null) {
      at = holderBlock.location();
    } else if (holderEntity != null) {
      if (!holderEntity.isValid()) {
        return false;
      }
      at = holderEntity.location();
    } else {
      return true;
    }
    Loc self = player.location();
    return at != null && self != null && at.sameWorld(self) && at.distanceSquared(self) <= REACH_SQUARED;
  }

  private static Object key(BlockRef block, EntityRef entity) {
    if (block != null) {
      return new BlockKey(block.world().uid(), block.x(), block.y(), block.z());
    }
    return entity == null ? null : entity.uuid();
  }

  private record BlockKey(UUID world, int x, int y, int z) {
  }

  private record ContainerMark(int cursor, long finishedAt) {
  }
}
