package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/** Both kinds of hold announce the actual release through UnarmedHolds, including remapped inputs. */
public abstract class HurlAbility<C extends PairAbility.Config> extends PairAbility<C> {
  private final UnarmedHolds.Throwing watcher = (PlayerRef player, LivingRef target, UnarmedHolds.Release cause) -> {
    if (getActiveLevel(player) > 0) {
      thrown(player, target);
    }
  };

  protected HurlAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    requires(SeismicThrow.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    UnarmedHolds.watch(watcher);
  }

  @Override
  public void unregister() {
    UnarmedHolds.unwatch(watcher);
    super.unregister();
  }

  /** Seismic Throw is hurling {@code target} for the player now. */
  protected abstract void thrown(PlayerRef player, LivingRef target);
}
