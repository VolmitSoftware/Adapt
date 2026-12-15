package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/** Only a confirmed Second Chance landing can undo work. */
public abstract class RewindAbility<C extends PairAbility.Config> extends RecallKit<C> {
  protected RewindAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Override
  protected void arrived(PlayerRef player, Recall recall) {
    fire(player, null, player.location(), false, recall);
  }
}
