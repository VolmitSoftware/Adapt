package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.mutation.pairs.Earthworks;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Digs a long list of cells for a player a slice at a time through {@link Earthworks}. Before each slice the pack is
 * asked whether it takes everything the slice drops; when it does not the dig waits, so no spoil lands on the ground.
 * The dig ends early when the player leaves, strays too far from the origin, or the tool gives out.
 */
final class SliceDig {
  /** The numbers a dig runs on, all from the ability's config. */
  record Tuning(int slice, int durability, int pauseCheckTicks, int maxPauseTicks, int maxAwayBlocks) {
  }

  private final Adaptation<?> owner;
  private final PlayerRef player;
  private final Loc origin;
  private final List<BlockRef> cells;
  private final Tuning tuning;
  private final Runnable full;
  private final Consumer<Boolean> done;
  private boolean warned;

  /** {@code full} runs once each time the dig starts waiting; {@code done} hears true once every cell was handled. */
  SliceDig(Adaptation<?> owner, PlayerRef player, Loc origin, List<BlockRef> cells, Tuning tuning, Runnable full,
           Consumer<Boolean> done) {
    this.owner = owner;
    this.player = player;
    this.origin = origin;
    this.cells = cells;
    this.tuning = tuning;
    this.full = full;
    this.done = done;
  }

  void start() {
    next(0, 0);
  }

  private boolean away() {
    Loc at = player.location();
    return !player.isOnline() || !at.world().uid().equals(origin.world().uid())
        || at.position().distanceSquared(origin.position()) > Math.pow(tuning.maxAwayBlocks(), 2);
  }

  private void next(int from, int waited) {
    if (away()) {
      done.accept(false);
      return;
    }
    if (from >= cells.size()) {
      done.accept(true);
      return;
    }
    int to = Math.min(cells.size(), from + Math.max(1, tuning.slice()));
    List<BlockRef> slice = new ArrayList<>(cells.subList(from, to));
    if (!room(slice)) {
      if (!warned) {
        warned = true;
        full.run();
      }
      if (waited < tuning.maxPauseTicks()) {
        AdaptApi.scheduler().runEntity(player, () -> next(from, waited + tuning.pauseCheckTicks()),
            Math.max(1, tuning.pauseCheckTicks()));
      } else {
        done.accept(false);
      }
      return;
    }
    warned = false;
    boolean started = Earthworks.dig(owner, player, slice, new Earthworks.Rules(true, false, tuning.durability(),
        Math.max(1, slice.size())), (BuildResult result) -> {
      if (result.stop() == BuildResult.Stop.TOOL_WORN || result.stop() == BuildResult.Stop.CANCELLED) {
        done.accept(false);
        return;
      }
      AdaptApi.scheduler().runEntity(player, () -> next(to, 0), 1);
    });
    if (!started) {
      if (BuildBatches.isRunning(player)) {
        AdaptApi.scheduler().runEntity(player, () -> next(from, waited), 1);
      } else {
        next(to, 0);
      }
    }
  }

  /** Whether the pack takes what {@code slice} drops, counted together. */
  private boolean room(List<BlockRef> slice) {
    Map<Id, ItemRef> totals = new HashMap<>();
    ItemRef tool = player.inventory().mainHand();
    for (BlockRef cell : slice) {
      if (cell.isAir() || cell.isLiquid()) {
        continue;
      }
      for (ItemRef drop : cell.drops(tool, player)) {
        ItemRef total = totals.get(drop.type());
        if (total == null) {
          totals.put(drop.type(), drop.copy());
        } else {
          total.setAmount(total.amount() + drop.amount());
        }
      }
    }
    for (ItemRef total : totals.values()) {
      if (player.inventory().remainingAfterAdd(total) > 0) {
        return false;
      }
    }
    return true;
  }
}
