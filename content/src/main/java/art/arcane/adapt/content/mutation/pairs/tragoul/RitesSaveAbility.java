package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLastRites;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * An ability that answers a Last Rites or Deathless save. By default {@link #run} reads the save through
 * {@code context(RitesSaves.Save.class)}; it runs after the damage event settled.
 */
abstract class RitesSaveAbility<C extends PairAbility.Config> extends PairAbility<C> {
  private final RitesSaves saves = new RitesSaves();

  protected RitesSaveAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    requires(TragoulLastRites.ID);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void beforeSave(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      saves.before(e, player);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void afterSave(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    RitesSaves.Save save = saves.saved(e, player);
    if (save != null) {
      saved(player, save);
    }
  }

  /** Answers a save; by default fires the ability with the save as its context. */
  protected void saved(PlayerRef player, RitesSaves.Save save) {
    fire(player, null, save.at(), false, save);
  }
}
