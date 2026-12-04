package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPreferences;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * An ability that works on a Grapple hurl. A mutated player hurls through Seismic Throw, so the hurl is read from its
 * grab: the next bare-hand hit, or letting go of sneak, throws the held creature. Both handlers run before Seismic
 * Throw's, so {@link #thrown} sees the creature just before it flies. Where holds exist the grab tells it instead,
 * on whichever input released the hold.
 *
 * @param <C> the ability's config
 */
public abstract class HurlAbility<C extends PairAbility.Config> extends PairAbility<C> {
  private final UnarmedHolds.Throwing watcher = (PlayerRef player, LivingRef target) -> {
    if (getActiveLevel(player) > 0) {
      thrown(player, target);
    }
  };

  protected HurlAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    requires(SeismicThrow.ID);
    UnarmedHolds.watch(watcher);
  }

  @Override
  public void unregister() {
    UnarmedHolds.unwatch(watcher);
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (HoldPort.current().available() || e.isCancelled() || !(e.damager() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !UnarmedKit.bareHanded(player)) {
      return;
    }
    LivingRef target = UnarmedKit.held(player);
    if (target != null) {
      thrown(player, target);
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (HoldPort.current().available() || e.isSneaking() || getActiveLevel(player) <= 0) {
      return;
    }
    SeismicThrow grapple = UnarmedKit.grapple(player);
    if (grapple == null || grapple.preference(player, UnarmedPreferences.RELEASE) == UnarmedPreferences.Release.NEXT_HIT) {
      return;
    }
    LivingRef target = UnarmedKit.held(player);
    if (target != null) {
      thrown(player, target);
    }
  }

  /** Seismic Throw is hurling {@code target} for the player now. */
  protected abstract void thrown(PlayerRef player, LivingRef target);
}
