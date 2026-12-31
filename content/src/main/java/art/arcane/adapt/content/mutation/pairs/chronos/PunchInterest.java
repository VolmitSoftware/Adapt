package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Chronos leading Unarmed, third ability: each bare hand punch you land pays off some of your Borrowed Time debt. */
public final class PunchInterest extends PairAbility<PunchInterest.Config> {
  private static final Id CUE = Id.adapt("chronos/punch_interest");

  public PunchInterest(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gold_nugget"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().paidByLevel, level), 1), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || ItemKinds.isItem(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || GuardKit.owed(player) <= 0D) {
      return;
    }
    fire(player, target, target.location(), Mutations.farmed(player, target));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (GuardKit.forgive(player, byLevel(getConfig().paidByLevel, use.level())) <= 0D) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.SOUL, 3, 0.2D, 0.3D, 0.2D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Bare hand punches pay off some of your Borrowed Time debt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Debt cleared per punch at levels 1, 2 and 3, in health points.", impact = "Higher values clear the debt faster.")
    double[] paidByLevel = {0.5D, 1D, 1.5D};
  }
}
