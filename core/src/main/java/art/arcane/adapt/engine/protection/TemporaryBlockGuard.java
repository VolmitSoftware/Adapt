package art.arcane.adapt.engine.protection;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * A player mining a block an ability holds gets nothing from it. The break itself goes ahead unless the owner cancels
 * it, so a player sealed in by a temporary block can still dig out. Pistons, explosions and mobs cannot move or take a
 * held block, so it is still in place when its owner takes it back.
 */
public final class TemporaryBlockGuard {
  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent event) {
    if (TemporaryBlocks.isHeld(event.block())) {
      event.setDropItems(false);
      event.setExperience(0);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent event) {
    for (BlockRef block : event.blocks()) {
      if (TemporaryBlocks.isHeld(block)) {
        event.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent event) {
    spare(event.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent event) {
    spare(event.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityChangeBlockEvent event) {
    if (TemporaryBlocks.isHeld(event.block())) {
      event.setCancelled(true);
    }
  }

  private static void spare(List<BlockRef> exploded) {
    exploded.removeIf(TemporaryBlocks::isHeld);
  }
}
