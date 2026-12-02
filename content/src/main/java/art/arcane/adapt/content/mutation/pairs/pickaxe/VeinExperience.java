package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;

/** Pickaxes leading Enchanting, third ability: ores a Veinminer chain breaks drop more experience. */
public final class VeinExperience extends PairAbility<VeinExperience.Config> {
  public VeinExperience(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (e.isCancelled() || e.experience() <= 0 || !PickaxeSignals.veinBreak(e) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent e = context(BlockBreakEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int experience = (int) Math.ceil(e.experience() * (1D + byLevel(getConfig().bonusByLevel, use.level())));
    if (PickaxeSignals.flyExperience(use.player(), e.block().center(), experience)) {
      e.setExperience(0);
      return Outcome.INSTANT;
    }
    e.setExperience(experience);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Ores a Veinminer chain breaks drop more experience.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra experience share per chained ore at levels 1, 2 and 3.", impact = "Higher values drop more experience.")
    double[] bonusByLevel = {0.25D, 0.50D, 0.75D};
  }
}
