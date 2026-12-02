package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.function.Consumer;

/**
 * An ability that adds its effect to the Smoke Pellet cloud {@link SmokeThrow} throws: a sneak press, or the Smoke Pellet
 * binding on a key of its own, with gunpowder in a hand throws the cloud and fires the ability with it, read back in {@code run} as {@code context(Cloud.class)}.
 */
abstract class SmokeAbility<C extends PairAbility.Config> extends PairAbility<C> {
  protected final SmokeThrow throwing = new SmokeThrow(this, (PlayerRef cause, Loc center,
      double radius, int left) -> SmokeThrow.paint(fx(center, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, cause), radius));
  private Subscription pelletKey = Subscription.NONE;

  protected SmokeAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && BindingRoute.vanilla(player, StealthDeclarations.SMOKE_PELLET)) {
      pressed(player, e.dispatchId());
    }
  }

  @Override
  protected void onRuntimeActivated() {
    pelletKey = SmokeThrow.onKey(this, this::pressed);
  }

  private void pressed(PlayerRef player, long press) {
    if (getActiveLevel(player) > 0) {
      claim(player, press, (SmokeThrow.Cloud cloud) -> fire(player, null, cloud.center(), false, cloud));
    }
  }

  /** Throws the cloud of this press and hands it to {@code thrown}; abilities that take other ammo override it. */
  protected void claim(PlayerRef player, long press, Consumer<SmokeThrow.Cloud> thrown) {
    throwing.claim(this, player, press, thrown);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    throwing.onTarget(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    throwing.forget(e.player());
  }

  @Override
  public void unregister() {
    pelletKey.cancel();
    throwing.close();
    super.unregister();
  }
}
