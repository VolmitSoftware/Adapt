package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** TragOul leading Blocking, first ability: hits stopped on a shield still meet Thorns, harder and sooner. */
public final class SpikedRim extends PairAbility<SpikedRim.Config> {
  private static final Id WEAKNESS = Id.minecraft("weakness");

  public SpikedRim(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cactus"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().thornsMultiplierByLevel, level), 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().frailtyTicksByLevel, level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.blockedDamage() <= 0D || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker != null && ThornsHits.thorns(player) > 0D) {
      fire(player, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef attacker = use.target();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    double damage = ThornsHits.thorns(player) * byLevel(getConfig().thornsMultiplierByLevel, use.level());
    ThornsHits.strike(this, player, attacker, damage);
    int frailty = byLevel(getConfig().frailtyTicksByLevel, use.level());
    if (frailty > 0) {
      attacker.addEffect(EffectInstance.of(WEAKNESS, frailty, 0).withAmbient(true));
    }
    fx(attacker.location().add(0, attacker.height() * 0.6D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.CRIT, 8, 0.3D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Hits you block on a shield are sent back by Thorns, harder and with a shorter wait.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Thorns damage dealt for a blocked hit, as a multiple of Crimson Tide's Thorns, at levels 1, 2 and 3.", impact = "Higher values punish blocked attackers harder.")
    double[] thornsMultiplierByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Curse of Frailty weakness put on the attacker, in ticks, at levels 1, 2 and 3; 0 puts none.", impact = "Higher values keep blocked attackers weak longer.")
    int[] frailtyTicksByLevel = {0, 60, 80};

    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_000L, 500L};
    }
  }
}
