package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/** A passive ability that works through the player's time aura on a slow pulse. */
abstract class AuraPulse<C extends PairAbility.Config> extends PairAbility<C> {
  protected AuraPulse(MutationSlot slot, Class<C> config, Id icon, long pulseMillis) {
    super(slot, config, icon);
    setInterval(pulseMillis);
  }

  @Override
  public void onTick() {
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (!player.isOnline() || getActiveLevel(player) <= 0) {
          return;
        }
        double radius = AuraKit.auraRadius(player);
        if (radius > 0D) {
          pulse(player, radius);
        }
      });
    }
  }

  /** One pulse of the aura around {@code player}, who holds the ability and an aura of {@code radius}. */
  protected abstract void pulse(PlayerRef player, double radius);
}
