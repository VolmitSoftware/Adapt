package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.nether.BarterMarks;
import art.arcane.adapt.content.adaptation.nether.NetherPiglinBroker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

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

  /** Shows the payout; {@code added} holds the stacks {@link #pay} appended, empty when the outcome did not grow. */
  protected abstract void effect(PlayerRef broker, PiglinBarterEvent e, List<ItemRef> added);

  /** Marks the first added stacks where they land once the piglin throws them. */
  protected final void markLanding(PlayerRef broker, PiglinBarterEvent e, List<ItemRef> added, Id cue,
                                   Function<ItemRef, BarterMarks.Mark> mark) {
    List<BarterMarks.Mark> marks = new ArrayList<>(BarterMarks.MAX_MARKS);
    for (int i = 0; i < added.size() && marks.size() < BarterMarks.MAX_MARKS; i++) {
      marks.add(mark.apply(added.get(i)));
    }
    BarterMarks.expect(this, e.piglin(), broker, cue, marks);
  }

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

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemSpawnEvent e) {
    BarterMarks.spawned(this, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PiglinBarterEvent e = context(PiglinBarterEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= chance(use.player(), use.level())) {
      return Outcome.MISSED;
    }
    List<ItemRef> outcome = e.outcome();
    int before = outcome.size();
    if (!pay(use.player(), outcome, use.level())) {
      return Outcome.MISSED;
    }
    List<ItemRef> added = outcome.size() > before ? List.copyOf(outcome.subList(before, outcome.size())) : List.of();
    effect(use.player(), e, added);
    return Outcome.INSTANT;
  }
}
