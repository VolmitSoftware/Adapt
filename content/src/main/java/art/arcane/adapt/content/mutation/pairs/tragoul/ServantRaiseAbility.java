package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * An ability that answers a servant raised by hand. {@link #ready} decides at the click whether the ability cares,
 * such as when the right item is in the off hand; {@link #raised} then runs once for each servant the click raised,
 * and {@link #run} reads the servant through {@code context(MobRef.class)}.
 */
abstract class ServantRaiseAbility<C extends PairAbility.Config> extends PairAbility<C> {
  private final ServantRaises raises = new ServantRaises();

  protected ServantRaiseAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void beforeRaise(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (ServantRaises.raiseGesture(e) && getActiveLevel(player) > 0 && ready(player)) {
      raises.before(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void afterRaise(PlayerInteractEvent e) {
    if (!ServantRaises.raiseGesture(e) || getActiveLevel(e.player()) <= 0) {
      return;
    }
    for (MobRef servant : raises.raised(e)) {
      raised(e.player(), servant);
    }
  }

  /** Whether a raise now would concern this ability. */
  protected abstract boolean ready(PlayerRef player);

  /** Answers one servant the click raised; by default fires the ability with the servant as its context. */
  protected void raised(PlayerRef player, MobRef servant) {
    fire(player, null, servant.location(), false, servant);
  }
}
