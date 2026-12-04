package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** TragOul leading Brewing, second ability: Thorns passes your Poison, Weakness or Slowness on to whoever hits you. */
public final class SharedSickness extends PairAbility<SharedSickness.Config> {
  private static final List<Id> SICKNESS = List.of(Id.minecraft("poison"), Id.minecraft("weakness"),
      Id.minecraft("slowness"));

  public SharedSickness(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
    requires(CrimsonTide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || !sick(player)) {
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
    double share = byLevel(getConfig().shareByLevel, use.level());
    int passed = 0;
    Rgb tint = null;
    for (Id type : SICKNESS) {
      EffectInstance effect = player.effect(type);
      if (effect == null || effect.durationTicks() == EffectInstance.INFINITE) {
        continue;
      }
      int ticks = (int) Math.round(effect.durationTicks() * share);
      if (ticks > 0) {
        attacker.addEffect(EffectInstance.of(type, ticks, effect.amplifier()));
        tint = tint == null ? EffectTints.of(type) : tint;
        passed++;
      }
    }
    if (passed <= 0) {
      return Outcome.MISSED;
    }
    Loc hit = attacker.location().add(0, attacker.height() * 0.6D, 0);
    TragoulCues.play(this, hit, TragOulDeclarations.CUE_SICKNESS_THORNS,
        TragoulCues.toward(hit, player.location().add(0, 1D, 0))
            .color("tint", tint == null ? EffectTints.PLAGUE : tint).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.burst(Particles.WITCH, 8, 0.3D));
    return Outcome.INSTANT;
  }

  private static boolean sick(PlayerRef player) {
    for (Id type : SICKNESS) {
      if (player.hasEffect(type)) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Thorns passes your Poison, Weakness or Slowness on to whoever hits you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your remaining effect time the attacker catches, at levels 1, 2 and 3.", impact = "Higher values keep attackers sick longer.")
    double[] shareByLevel = {0.3D, 0.5D, 0.7D};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
