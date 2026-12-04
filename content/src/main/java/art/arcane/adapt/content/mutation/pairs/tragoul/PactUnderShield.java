package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBloodPact;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * TragOul leading Blocking, third ability: a heavy hit stopped on a shield still counts toward Blood Pact's trigger.
 * The stopped part counts at a share of its size; a blow that counts as heavy enough grants Blood Pact's buffs, at most
 * once per cooldown.
 */
public final class PactUnderShield extends PairAbility<PactUnderShield.Config> {
  public PactUnderShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(TragoulBloodPact.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.blockedDamage() <= 0D || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    double landed = e.finalDamage();
    if (TragoulBloodPact.isTriggeringDamage(landed, getConfig().minDamage)) {
      return;
    }
    fire(player, null, null, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    TragoulBloodPact pact = PairAbility.owned(TragoulBloodPact.ID, TragoulBloodPact.class);
    if (e == null || pact == null || !pact.isEnabled()) {
      return Outcome.MISSED;
    }
    int pactLevel = pact.getActiveLevel(player);
    double counted = e.finalDamage() + (e.blockedDamage() * byLevel(getConfig().shareByLevel, use.level()));
    if (pactLevel <= 0 || !TragoulBloodPact.isTriggeringDamage(counted, getConfig().minDamage)) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(player, () -> pact.applyRandomBuffs(player, pactLevel, counted), 1);
    Vec3 facing = player.eyeLocation().direction();
    Loc shield = player.location().add(facing.x() * 0.6D, 1.1D, facing.z() * 0.6D);
    TragoulCues.play(this, shield, TragOulDeclarations.CUE_PACT_SHIELD, FxArgs.EMPTY, FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.particle(Particles.DAMAGE_INDICATOR, 6, -facing.x() * 0.6D, -0.1D, -facing.z() * 0.6D,
            0.4D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Hits you block count toward Blood Pact's damage trigger at a share of their size.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a blocked hit that counts toward Blood Pact's trigger, at levels 1, 2 and 3.", impact = "Higher values let smaller blocked hits roll the pact.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Damage a hit must count as to set off Blood Pact; matches Blood Pact's 2 hearts.", impact = "Lower values let lighter blocked hits roll the pact.")
    double minDamage = 4D;

    public Config() {
      cooldownMillisByLevel = new long[]{18_000L, 15_000L, 12_000L};
    }
  }
}
