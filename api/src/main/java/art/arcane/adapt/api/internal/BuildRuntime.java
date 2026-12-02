package art.arcane.adapt.api.internal;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Collection;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** What the engine does for build batches: paced placement, undo and redo, and block payment. */
@ApiStatus.Internal
public interface BuildRuntime {
  boolean start(BuildBatch batch);

  boolean undo(PlayerRef player, Collection<Id> owners, long maxAgeMillis, int pace, long redoMillis,
               Consumer<BuildResult> done);

  /** As the plain undo; {@code removed} hears each block as it is cleared, with the state it had. */
  default boolean undo(PlayerRef player, Collection<Id> owners, long maxAgeMillis, int pace, long redoMillis,
                       BiConsumer<BlockRef, BlockStateRef> removed, Consumer<BuildResult> done) {
    return undo(player, owners, maxAgeMillis, pace, redoMillis, done);
  }

  boolean redo(PlayerRef player, Adaptation<?> owner, BlockRef near, double radius, int pace,
               Consumer<BuildResult> done);

  boolean isRunning(PlayerRef player);

  void cancel(PlayerRef player);

  int undoable(PlayerRef player);

  BuildPayment playerPayment(PlayerRef player);

  BuildPayment containerPayment(InventoryRef container, PlayerRef owner);

  void give(PlayerRef player, List<ItemRef> items);
}
