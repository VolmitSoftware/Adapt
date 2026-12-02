package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.ArrayList;
import java.util.List;

/** Kinetics leading Brewing, third ability: a smash drives the harmful effects on a mob deeper, adding to their time. */
public final class DrivenIn extends PairAbility<DrivenIn.Config> {
  private static final Rgb POISON = new Rgb(135, 163, 99);
  private static final Id CUE_DRIVEN = Id.adapt("kinetics/driven_in");
  private static final Rgb WITHER = new Rgb(115, 72, 125);
  public DrivenIn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().mostAddedTicksByLevel, level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0 && !harmful(e.target()).isEmpty()) {
      fire(p, e.target(), e.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    List<EffectInstance> effects = target == null ? List.of() : harmful(target);
    if (effects.isEmpty() || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    int cap = byLevel(getConfig().mostAddedTicksByLevel, use.level());
    for (EffectInstance effect : effects) {
      int added = Math.min(cap, effect.durationTicks());
      target.addEffect(EffectInstance.of(effect.type(), effect.durationTicks() + added, effect.amplifier())
          .withAmbient(effect.ambient()).withParticles(effect.particles()));
    }
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE_DRIVEN, KineticsKit.args(this).color("tint", tint(effects)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .particle(Particles.WITCH, 8, 0, 0.3D, 0, 0.4D, 0D));
    return Outcome.INSTANT;
  }

  private static Rgb tint(List<EffectInstance> effects) {
    Id type = effects.get(0).type();
    return Id.minecraft("poison").equals(type) ? POISON : WITHER;
  }

  private static List<EffectInstance> harmful(LivingRef target) {
    List<EffectInstance> harmful = new ArrayList<>();
    for (EffectInstance effect : target.effects()) {
      if (!effect.isInfinite() && effect.durationTicks() > 0
          && AdaptApi.platform().host().registries().effectCategory(effect.type()) == EffectCategory.HARMFUL) {
        harmful.add(effect);
      }
    }
    return harmful;
  }

  @ConfigDescription("Smash a mob carrying a harmful effect and the effect is driven deeper: its remaining time doubles, up to a cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most time added to each effect at levels 1, 2 and 3, in ticks.", impact = "Higher values keep effects on much longer.")
    int[] mostAddedTicksByLevel = {200, 300, 400};

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 4_000L, 4_000L};
    }
  }
}
