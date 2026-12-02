package art.arcane.adapt.content.mutation.pairs.hunter;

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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

/**
 * Hunter leading Agility, first ability: a hit that lands on you mid sprint throws you clear of the attacker, and
 * Blood Frenzy's regeneration and speed from that hit last longer.
 */
public final class StartleLeap extends PairAbility<StartleLeap.Config> {
  public StartleLeap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_ball"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().throwBlocksByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef player && player.isSprinting()
        && e.damager() instanceof LivingRef attacker && getActiveLevel(player) > 0) {
      fire(player, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef player = use.player();
    if (attacker == null) {
      return Outcome.MISSED;
    }
    Vec3 away = player.location().position().subtract(attacker.location().position()).withY(0D);
    if (away.lengthSquared() < 1.0E-6D) {
      away = player.location().direction().withY(0D).multiply(-1D);
    }
    if (away.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    double push = byLevel(getConfig().throwBlocksByLevel, use.level()) * getConfig().pushPerBlock;
    if (!HunterFidelity.arm(player, HunterFidelity.KERNEL_STARTLE_LEAP, use.level(),
        Map.of("speed", push, "lift", getConfig().lift))) {
      player.setVelocity(away.normalize().multiply(push).withY(getConfig().lift));
    }
    if (HunterKit.reacts(player, BloodFrenzy.ID)) {
      double longer = byLevel(getConfig().longerByLevel, use.level());
      HunterKit.boost(player, HunterKit.REGENERATION, 0, 1D + longer, 0);
      player.addEffect(EffectInstance.of(HunterKit.SPEED, (int) Math.round(getConfig().frenzySpeedTicks * longer), 0));
    }
    cue(player, new FxCue(HunterFidelity.CUE_STARTLE_LEAP, FxArgs.builder().vector("direction", away).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.CLOUD, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A hit mid sprint throws you clear of the attacker and makes Blood Frenzy's buffs last longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far you are thrown at levels 1, 2 and 3, in blocks.", impact = "Higher values throw you farther.")
    double[] throwBlocksByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How much longer Blood Frenzy's regeneration and speed last at levels 1, 2 and 3.", impact = "Higher values keep the buffs going longer.")
    double[] longerByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Push per block thrown.", impact = "Higher values throw harder per block.")
    double pushPerBlock = 0.3D;
    @ConfigDoc(value = "Upward lift of the throw.", impact = "Higher values toss you higher.")
    double lift = 0.4D;
    @ConfigDoc(value = "Length of Blood Frenzy's speed burst the extra speed is a share of, in ticks.", impact = "Higher values give more extra speed.")
    int frenzySpeedTicks = 60;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
