package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;

/** A Nether ability that reacts to breaking the Nether stone Netherrack Mason works on, in the Nether. */
abstract class MasonAbility<C extends PairAbility.Config> extends PairAbility<C> {
  protected MasonAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !NetherKit.NETHER_STONE.contains(e.block().type()) || getActiveLevel(player) <= 0
        || !NetherKit.inNether(player)) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }
}
