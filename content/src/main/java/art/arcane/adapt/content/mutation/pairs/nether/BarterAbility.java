package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.nether.NetherPiglinBroker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A Nether ability that pays out on a piglin barter credited to the nearest player who learned it, the way Piglin
 * Broker credits barters.
 */
abstract class BarterAbility<C extends PairAbility.Config> extends PairAbility<C> {
  protected BarterAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  /** Chance a credited barter pays out at {@code level}. */
  protected abstract double chance(PlayerRef broker, int level);

  /** Changes the barter's outcome; returns whether anything changed. */
  protected abstract boolean pay(PlayerRef broker, List<ItemRef> outcome, int level);

  /** The barter cue's toss: 0 a soul-lit book, 1 a gold flash, 2 a second toss, 3 a late toss, 4 a brew swirl. */
  protected abstract int toss();

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PiglinBarterEvent e) {
    if (e.isCancelled() || e.outcome().isEmpty()) {
      return;
    }
    PlayerRef broker = NetherPiglinBroker.findBroker(this, e.piglin(), NetherKit.BROKER_RANGE);
    if (broker == null || getActiveLevel(broker) <= 0) {
      return;
    }
    fire(broker, e.piglin(), e.piglin().location(), Mutations.farmed(broker, e.piglin()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PiglinBarterEvent e = context(PiglinBarterEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= chance(use.player(), use.level())
        || !pay(use.player(), e.outcome(), use.level())) {
      return Outcome.MISSED;
    }
    cue(e.piglin().location().add(0D, 1.2D, 0D), new FxCue(NetherDeclarations.Cues.BARTER_TOSS, FxArgs.builder()
            .integer("kind", toss()).entity("target", use.player().uuid()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC,
        use.player(), (FxEmitter fallback) -> fallback
            .burst(Particles.WAX_ON, 6, 0.4D)
            .sound(Sounds.ENTITY_PIGLIN_ADMIRING_ITEM, 0.7F, 1.4F));
    return Outcome.INSTANT;
  }
}
