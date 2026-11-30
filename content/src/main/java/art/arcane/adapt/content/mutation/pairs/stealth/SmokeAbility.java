package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * An ability that adds its effect to the Smoke Pellet cloud {@link SmokeThrow} throws: a sneak press with gunpowder in
 * a hand throws the cloud and fires the ability with it, read back in {@code run} as {@code context(Cloud.class)}.
 */
abstract class SmokeAbility<C extends PairAbility.Config> extends PairAbility<C> {
  protected final SmokeThrow throwing = new SmokeThrow((PlayerRef cause, Loc center,
      double radius, int left) -> SmokeThrow.paint(fx(center, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, cause), radius));

  protected SmokeAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking() || getActiveLevel(player) <= 0) {
      return;
    }
    SmokeThrow.Cloud cloud = claim(e);
    if (cloud != null) {
      fire(player, null, cloud.center(), false, cloud);
    }
  }

  /** The cloud this press throws; abilities that take other ammo override it. */
  protected @Nullable SmokeThrow.Cloud claim(PlayerToggleSneakEvent e) {
    return throwing.claim(e);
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
    throwing.close();
    super.unregister();
  }
}
