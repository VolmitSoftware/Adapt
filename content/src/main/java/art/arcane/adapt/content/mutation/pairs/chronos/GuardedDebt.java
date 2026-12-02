package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Chronos leading Blocking, first ability: each hit you block with a shield erases some of your Borrowed Time debt. */
public final class GuardedDebt extends PairAbility<GuardedDebt.Config> {
  private static final Id CUE = Id.adapt("chronos/guarded_debt");

  public GuardedDebt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().erasedByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef blocker = BlockingShields.blocker(this, e);
    if (blocker == null || getActiveLevel(blocker) <= 0 || GuardKit.owed(blocker) <= 0D) {
      return;
    }
    LivingRef attacker = GuardKit.attacker(e);
    fire(blocker, attacker, blocker.location(), Mutations.farmed(blocker, attacker));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (GuardKit.forgive(player, byLevel(getConfig().erasedByLevel, use.level())) <= 0D) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.SOUL, 4, 0.2D, 0.3D, 0.2D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Hits blocked with a shield erase some of your Borrowed Time debt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Debt erased per blocked hit at levels 1, 2 and 3, in health points.", impact = "Higher values clear the debt faster.")
    double[] erasedByLevel = {0.5D, 1D, 2D};
  }
}
