package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

/** An ability that answers a Second Chance rewind; it fires with the rewind's teleport as context. */
abstract class RewindAbility<C extends PairAbility.Config> extends PairAbility<C> {
  private final AuraKit.RewindWatch watch = new AuraKit.RewindWatch();

  protected RewindAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void gesture(PlayerSwapHandItemsEvent e) {
    if (e.player().isSneaking() && getActiveLevel(e.player()) > 0) {
      watch.armed(e.player());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void blow(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      watch.armed(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void rewound(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (e.cause() == TeleportCause.PLUGIN && getActiveLevel(player) > 0 && watch.rewound(player)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void leave(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
  }
}
