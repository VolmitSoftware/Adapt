package art.arcane.adapt.content.mutation.pairs.unarmed;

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
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.List;

/** Unarmed leading Tragoul, third ability: a Shockwave Clap spreads Poison and Wither across its cone. */
public final class PlagueClap extends ClapAbility<PlagueClap.Config> {
  private static final Rgb PLAGUE_TINT = new Rgb(120, 168, 60);
  private static final List<Id> PLAGUES = List.of(Id.minecraft("poison"), Id.minecraft("wither"));

  public PlagueClap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<LivingRef> cone = inCone(player);
    double share = byLevel(getConfig().shareByLevel, use.level());
    boolean spread = false;
    for (Id plague : PLAGUES) {
      EffectInstance strongest = null;
      for (LivingRef living : cone) {
        EffectInstance effect = living.effect(plague);
        if (effect != null && (strongest == null || effect.durationTicks() > strongest.durationTicks())) {
          strongest = effect;
        }
      }
      if (strongest == null) {
        continue;
      }
      int ticks = (int) Math.round(strongest.durationTicks() * share);
      LivingRef source = null;
      for (LivingRef living : cone) {
        EffectInstance carried = living.effect(plague);
        if (carried != null && carried.durationTicks() == strongest.durationTicks()) {
          source = living;
        }
      }
      for (LivingRef living : cone) {
        EffectInstance own = living.effect(plague);
        if (ticks > 0 && (own == null || own.durationTicks() < ticks)) {
          living.addEffect(EffectInstance.of(plague, ticks, strongest.amplifier()));
          if (source != null && source != living) {
            UnarmedFx.line("unarmed/plague_clap", living.uuid().toString(), player, source.location().add(0D, 1D, 0D),
                living.location().add(0D, 1D, 0D), PLAGUE_TINT, 15);
          }
          cue(living.location().add(0D, 1D, 0D), FxCue.of(UnarmedDeclarations.cue("plague_tendril")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
              (FxEmitter fx) -> fx
              .particle(Particles.SNEEZE, 4, 0.2D, 0.3D, 0.2D, 0.02D, 0D));
          spread = true;
        }
      }
    }
    if (!spread) {
      return Outcome.MISSED;
    }
    release(player, 0D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Shockwave Clap spreads the Poison and Wither on the creatures it throws to the rest of its cone.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Share of the remaining Poison or Wither time spread at levels 1, 2 and 3.", impact = "Higher values spread longer plagues.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
  }
}
