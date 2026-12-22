package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.taming.TameInterceptor;
import art.arcane.adapt.content.adaptation.taming.TameInterceptor.Interception;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/** Mutations that act on the actual pet and projectile chosen by Guardian Instinct. */
abstract class InterceptAbility<C extends PairAbility.Config> extends PairAbility<C> {
  private Subscription hook = Subscription.NONE;

  InterceptAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Override
  protected final void onRuntimeActivated() {
    hook = TameInterceptor.onIntercept(this::intercept);
  }

  private void intercept(PlayerRef player, Interception hit) {
    if (getActiveLevel(player) > 0 && PetEvents.bondLevel(player) > 0) {
      fire(player, null, hit.pet().location(), false, hit);
    }
  }

  @Override
  public void unregister() {
    hook.cancel();
    super.unregister();
  }

  @Override
  public final Outcome run(BlockUse use) {
    Interception hit = context(Interception.class);
    return hit == null ? Outcome.MISSED : defend(use, hit);
  }

  protected abstract Outcome defend(BlockUse use, Interception hit);
}
