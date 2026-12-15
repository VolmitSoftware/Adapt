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
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;

/**
 * Brewing leading Golemancy, first ability: a helpful splash brew of yours lasts far longer on your golem, and the
 * golem passes the effect to you and your other golems close to it.
 */
public final class TonicGolem extends PairAbility<TonicGolem.Config> {
  private static final Id AURA = LayerLook.declare(Id.adapt("brewing/tonic_aura"), LayerLook.aura(0x7FD37A));
  public TonicGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthMultiplierByLevel, level), 0) + "x", 1);
    statLore(v, Format.f(byLevel(getConfig().shareRadiusByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0 || !Brews.allHelpful(e.effects())) {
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
    List<EffectInstance> lasting = new ArrayList<>();
    for (EffectInstance effect : e.effects()) {
      if (!effect.isInfinite() && !Brews.instant(effect.type())) {
        lasting.add(effect);
      }
    }
    if (lasting.isEmpty()) {
      return Outcome.MISSED;
    }
    double multiplier = byLevel(getConfig().lengthMultiplierByLevel, use.level());
    double radius = byLevel(getConfig().shareRadiusByLevel, use.level());
    PlayerRef owner = use.player();
    for (GolemHandle golem : golems) {
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> {
        for (EffectInstance effect : lasting) {
          Brews.give(body, Brews.stretched(effect, multiplier));
        }
      }, 1L);
      List<LivingRef> shared = new ArrayList<>(SplashedGolems.near(owner, body.location(), radius, golems));
      if (owner.location().sameWorld(body.location()) && owner.location().distanceSquared(body.location()) <= radius * radius) {
        shared.add(owner);
      }
      for (LivingRef ally : shared) {
        for (EffectInstance effect : lasting) {
          Brews.give(ally, effect);
        }
      }
      if (LayerPort.current().available()) {
        LayerPort.current().show(body, LayerSpec.of(AURA).tint(Rgb.of(0x7FD37A))
            .forTicks((int) Math.min(Integer.MAX_VALUE, Math.round(longest(lasting) * multiplier))));
      }
      cue(body.location().add(0D, 1.5D, 0D), FxCue.of(BrewingDeclarations.Cues.WARD_RING), FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback
          .particle(Particles.HAPPY_VILLAGER, 2, 0.31D, 0.12D, 0D, 0.12D, 0D));
    }
    return Outcome.INSTANT;
  }

  private static long longest(List<EffectInstance> effects) {
    long ticks = 1L;
    for (EffectInstance effect : effects) {
      ticks = Math.max(ticks, effect.durationTicks());
    }
    return ticks;
  }

  @ConfigDescription("Your helpful splash brews last far longer on your golems, and they share the effect around them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as long the brew lasts on your golem, at levels 1, 2 and 3.", impact = "Higher values keep golems buffed longer.")
    double[] lengthMultiplierByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How close you or another golem must be to share the effect, in blocks, at levels 1, 2 and 3.", impact = "Higher values share farther.")
    double[] shareRadiusByLevel = {4D, 5D, 6D};
  }
}
