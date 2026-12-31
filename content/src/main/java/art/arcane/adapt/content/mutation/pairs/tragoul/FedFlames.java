package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** TragOul leading Nether, third ability: Will of Pain drains a burning attacker harder and feeds its flames. */
public final class FedFlames extends PairAbility<FedFlames.Config> {
  public FedFlames(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
    requires(CrimsonTide.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainMultiplierByLevel, level), 2), 1);
    statLore(v, Format.duration(byLevel(getConfig().burnTicksByLevel, level) * 50D, 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker != null && attacker.fireTicks() > 0 && ThornsHits.drain(player) > 0D) {
      fire(player, attacker, null, Mutations.farmed(player, attacker));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef attacker = use.target();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || attacker.fireTicks() <= 0
        || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    double extra = ThornsHits.drain(player) * (byLevel(getConfig().drainMultiplierByLevel, use.level()) - 1D);
    ThornsHits.drain(this, player, attacker, extra);
    attacker.setFireTicks(Math.max(attacker.fireTicks(),
        Math.min(getConfig().maxBurnTicks, attacker.fireTicks() + byLevel(getConfig().burnTicksByLevel, use.level()))));
    Loc hit = attacker.location().add(0, attacker.height() * 0.5D, 0);
    TragoulCues.play(this, hit, TragOulDeclarations.CUE_FED_FLAMES,
        TragoulCues.toward(hit, player.location().add(0, 1D, 0)).number("height", attacker.height())
            .build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.burst(Particles.FLAME, 8, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Will of Pain drains a burning attacker harder, and the flames on it grow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Will of Pain drain on a burning attacker, as a multiple of Crimson Tide's drain, at levels 1, 2 and 3.", impact = "Higher values drain burning attackers harder.")
    double[] drainMultiplierByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Burn time added to the attacker, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep attackers burning longer.")
    int[] burnTicksByLevel = {60, 100, 140};
    @ConfigDoc(value = "Longest burn the added flames can build to, in ticks.", impact = "Higher values let a long fight keep the attacker burning longer.")
    int maxBurnTicks = 160;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
