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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/** A Nether ability that turns the drops of a block you break into something else. */
abstract class DropSwapAbility<C extends PairAbility.Config> extends PairAbility<C> {
  protected DropSwapAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  /** Whether breaking {@code broken} can swap its drops for {@code player} right now. */
  protected abstract boolean applies(PlayerRef player, Id broken, int level);

  /** What {@code drop} of {@code broken} becomes at {@code level}, or null to keep it. */
  protected abstract @Nullable Id swap(Id broken, Id drop, int level);

  /** Chance each matching drop is swapped at {@code level}. */
  protected abstract double chance(int level);

  /** How the swapped drop looks leaving the block: 0 fired glow, 1 cooling brick, 2 charred puff, 3 forge glow. */
  protected abstract int look();

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.items().isEmpty() || player == null) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !applies(player, e.brokenState().type(), level)) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Id broken = e.brokenState().type();
    ThreadLocalRandom random = ThreadLocalRandom.current();
    int swapped = 0;
    for (ItemEntityRef entity : e.items()) {
      ItemRef item = entity.item();
      Id into = item == null || item.isEmpty() ? null : swap(broken, item.type(), use.level());
      if (into == null || random.nextDouble() >= chance(use.level())) {
        continue;
      }
      entity.setItem(item.copyAs(into));
      swapped++;
    }
    if (swapped <= 0) {
      return Outcome.MISSED;
    }
    cue(e.block().center(),
        new FxCue(NetherDeclarations.Cues.DROP_FIRED, FxArgs.builder().integer("kind", look()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
            .particle(Particles.FLAME, 4, 0D, 0.1D, 0D, 0.15D, 0.02D)
            .sound(Sounds.BLOCK_FURNACE_FIRE_CRACKLE, 0.5F, 1.2F));
    return Outcome.INSTANT;
  }
}
