package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Excavation leading Golemancy, third ability: digging sand and gravel can turn up a blank rune for Runic Augments.
 * Golem essence lives on the golems themselves with no item to drop, so the find is the rune alone.
 */
public final class RuneDirt extends PairAbility<RuneDirt.Config> {
  public RuneDirt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    int level = getActiveLevel(e.player());
    if (level > 0 && Finds.rolls(e, byLevel(getConfig().chanceByLevel, level), "sand", "red_sand", "gravel")) {
      fire(e.player(), null, e.block().center(), Mutations.farmed(e.block()), e.block().center());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    ItemRef rune = at == null ? null : GolemItems.blankRune();
    if (rune == null || rune.isEmpty()) {
      return Outcome.MISSED;
    }
    ExcavationFinds.surface(use.player(), at, rune, null);
    cue(at, new FxCue(Id.adapt("excavation/rune_surface"), FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.particle(Particles.END_ROD, 6, 0, 0.2D, 0, 0.2D, 0.03D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sand and gravel digs can turn up blank runes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a sand or gravel dig turns up a blank rune at levels 1, 2 and 3.", impact = "Higher values find more runes.")
    double[] chanceByLevel = {0.02D, 0.04D, 0.06D};
  }
}
