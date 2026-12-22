package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/** A Nether ability that turns the drops of a block you break into something else. */
abstract class DropSwapAbility<C extends PairAbility.Config> extends PairAbility<C> {
  protected DropSwapAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  /** Whether breaking {@code block}, which was {@code broken}, can swap its drops for {@code player} right now. */
  protected abstract boolean applies(PlayerRef player, BlockRef block, Id broken, int level);

  /** What {@code drop} of {@code broken} becomes at {@code level}, or null to keep it. */
  protected abstract @Nullable Id swap(Id broken, Id drop, int level);

  /** Chance each matching drop is swapped at {@code level}. */
  protected abstract double chance(int level);

  /** The cue played at the block once the swapped drop is out. */
  protected abstract Id cue();

  /** Adds this ability's own args to the cue; none by default. */
  protected void args(BlockDropItemEvent e, FxArgs.Builder args) {
  }

  /** The plain look at the block centre: {@code broken} was mined, {@code result} is what the drop became. */
  protected abstract void fallback(FxEmitter fx, Id broken, Id result);

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.items().isEmpty() || player == null) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !applies(player, e.block(), e.brokenState().type(), level)) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Id broken = e.brokenState().type();
    ThreadLocalRandom random = ThreadLocalRandom.current();
    ItemEntityRef first = null;
    Id result = null;
    for (ItemEntityRef entity : e.items()) {
      ItemRef item = entity.item();
      Id into = item == null || item.isEmpty() ? null : swap(broken, item.type(), use.level());
      if (into == null || random.nextDouble() >= chance(use.level())) {
        continue;
      }
      entity.setItem(item.copyAs(into));
      if (first == null) {
        first = entity;
        result = into;
      }
    }
    if (first == null) {
      return Outcome.MISSED;
    }
    FxArgs.Builder args = FxArgs.builder().entity("drop", first.uuid());
    args(e, args);
    FxCue sent = new FxCue(cue(), args.build());
    Loc center = e.block().center();
    PlayerRef player = use.player();
    Id made = result;
    AdaptApi.scheduler().runAt(center, () -> cue(center, sent, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback(fallback, broken, made)), 1L);
    return Outcome.INSTANT;
  }
}
