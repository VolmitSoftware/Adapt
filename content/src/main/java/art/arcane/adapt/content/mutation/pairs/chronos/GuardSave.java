package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * An ability that answers Hourglass Guard saving its player. It fires with the saving hit as context and the attacker
 * behind it, when there is one, as the target.
 */
abstract class GuardSave<C extends PairAbility.Config> extends PairAbility<C> {
  private final GuardKit.SaveWatch watch = new GuardKit.SaveWatch();

  protected GuardSave(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void beforeSave(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      watch.before(e);
    }
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void afterSave(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && watch.saved(e)) {
      fire(player, GuardKit.attacker(e), player.location(), false, e);
    }
  }
}
