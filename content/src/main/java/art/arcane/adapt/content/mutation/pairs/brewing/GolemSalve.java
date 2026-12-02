package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/**
 * Brewing leading Golemancy, second ability: Healing and Regeneration splash brews of yours heal your golems several
 * times as much, as Golem Mending does with its remedies.
 */
public final class GolemSalve extends PairAbility<GolemSalve.Config> {
  private static final Id SEAM = LayerLook.declare(Id.adapt("brewing/salve_seam"), LayerLook.aura(0x6FD38A));
  private static final int SEAM_TICKS = 60;
  private static final List<Id> SALVES = List.of(Brews.INSTANT_HEALTH, Brews.REGENERATION);

  public GolemSalve(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("copper_ingot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().strengthByLevel, level), 0) + "x", 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0 || !Brews.carries(e.effects(), SALVES)) {
      return;
    }
    fire(thrower, null, e.potion().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    List<GolemHandle> golems = e == null ? List.of() : SplashedGolems.among(use.player(), e.affected().keySet());
    if (golems.isEmpty()) {
      return Outcome.MISSED;
    }
    double strength = byLevel(getConfig().strengthByLevel, use.level());
    for (GolemHandle golem : golems) {
      MobRef body = golem.entity();
      double intensity = e.intensity(body);
      double extraHeal = 0D;
      for (EffectInstance effect : e.effects()) {
        if (Brews.INSTANT_HEALTH.equals(effect.type())) {
          extraHeal += 4D * (1 << Math.min(4, effect.amplifier())) * intensity * (strength - 1D);
        }
      }
      double heal = extraHeal;
      AdaptApi.scheduler().runEntity(body, () -> {
        if (heal > 0D) {
          body.heal(heal);
        }
        for (EffectInstance effect : e.effects()) {
          if (Brews.REGENERATION.equals(effect.type())) {
            Brews.give(body, Brews.stretched(effect, strength));
          }
        }
      }, 1L);
      if (LayerPort.current().available()) {
        LayerPort.current().show(body, LayerSpec.of(SEAM).tint(Rgb.of(0x6FD38A)).forTicks(SEAM_TICKS));
      }
      cue(body.location().add(0D, 1.5D, 0D), FxCue.of(BrewingDeclarations.Cues.SALVE_SEAM), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
          (FxEmitter fallback) -> fallback
          .particle(Particles.HEART, 4, 0.5D, 0.5D, 0.5D, 0D, 0D));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your Healing and Regeneration splash brews heal your golems several times as much.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as strong the healing is on your golems, at levels 1, 2 and 3.", impact = "Higher values mend golems faster.")
    double[] strengthByLevel = {2D, 3D, 4D};
  }
}
