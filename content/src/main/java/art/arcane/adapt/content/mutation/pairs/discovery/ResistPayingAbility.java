package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * An ability that pays the levels Experimental Resistance charges for a save some other way. The payment runs as the
 * ability's effect, so its level, cooldown and cue apply.
 *
 * @param <C> the ability's config
 */
public abstract class ResistPayingAbility<C extends PairAbility.Config> extends PairAbility<C> {
  private final ResistCost cost;

  protected ResistPayingAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    cost = new ResistCost(getId().toString(), new ResistCost.Payer() {
      @Override
      public boolean covers(PlayerRef player, int levels) {
        int level = getActiveLevel(player);
        return level > 0 && readyToFire(player) && ResistPayingAbility.this.covers(player, level, levels);
      }

      @Override
      public boolean pay(PlayerRef player, int levels) {
        return fire(player, null, player.location(), false, new ResistCost.Price(levels));
      }

      @Override
      public boolean cancelsHit(PlayerRef player, int levels) {
        int level = getActiveLevel(player);
        return level > 0 && ResistPayingAbility.this.cancelsHit(player, level);
      }
    });
  }

  /** Whether the player can pay a save priced at {@code levels} levels this way at {@code level}; no side effects. */
  protected abstract boolean covers(PlayerRef player, int level, int levels);

  /** Pays a save priced at {@code levels} levels at {@code level}; false when nothing was taken. */
  protected abstract boolean pay(PlayerRef player, int level, int levels);

  /** Whether a save this ability just paid cancels the whole hit instead of reducing it, at {@code level}. */
  protected boolean cancelsHit(PlayerRef player, int level) {
    return false;
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    cost.register();
  }

  @Override
  public void unregister() {
    cost.unregister();
    super.unregister();
  }

  @Override
  public final Outcome run(BlockUse use) {
    ResistCost.Price price = context(ResistCost.Price.class);
    PlayerRef player = use.player();
    if (price == null || !covers(player, use.level(), price.levels()) || !pay(player, use.level(), price.levels())) {
      return Outcome.MISSED;
    }
    return Outcome.INSTANT;
  }
}
