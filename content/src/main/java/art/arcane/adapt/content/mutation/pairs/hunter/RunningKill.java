package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter leading Agility, second ability: a kill made at Slipstream's top running speed, the upgrade that stands in for
 * Wind Up, counts as a clean trophy kill, and can add a feather or a rabbit's foot.
 */
public final class RunningKill extends PairAbility<RunningKill.Config> {
  public RunningKill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(Slipstream.ID, StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().extraChanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    Slipstream slipstream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    if (killer != null && !(victim instanceof PlayerRef) && getActiveLevel(killer) > 0 && slipstream != null
        && slipstream.isEnabled() && slipstream.atFullSpeed(killer) && HunterKit.stalkers(killer) != null) {
      fire(killer, victim, null, Mutations.farmed(killer, victim), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null || !reward(e, use.player(), use.level())) {
      return Outcome.MISSED;
    }
    cue(e.entity().location().add(0D, e.entity().height() * 0.5D, 0D), new FxCue(HunterPairCues.RUNNING_KILL, FxArgs.builder().vector("direction", use.player().location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  /** Rolls the running kill's trophies into the death's drops; whether anything dropped. */
  boolean reward(EntityDeathEvent e, PlayerRef killer, int level) {
    boolean dropped = !HunterKit.cleanKill(e, killer) && HunterKit.trophyRoll(e, killer, 1D, 1D);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (random.nextDouble() < byLevel(getConfig().extraChanceByLevel, level)) {
      e.drops().add(AdaptApi.platform().host().items().create(Id.minecraft(random.nextBoolean() ? "feather" : "rabbit_foot")));
      dropped = true;
    }
    return dropped;
  }

  @ConfigDescription("A kill at Slipstream's top speed is a clean trophy kill and can add a feather or rabbit's foot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the extra feather or rabbit's foot at levels 1, 2 and 3.", impact = "Higher values add the running trophy more often.")
    double[] extraChanceByLevel = {0.1D, 0.15D, 0.2D};
  }
}
