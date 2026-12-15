package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Unarmed leading Brewing, second ability: harmful effects on you run out faster while you Meditate. */
public final class StillWater extends MeditationAbility<StillWater.Config> {
  private static final Set<Id> HARMFUL = Set.of(Id.minecraft("poison"), Id.minecraft("wither"),
      Id.minecraft("slowness"), Id.minecraft("weakness"), Id.minecraft("mining_fatigue"), Id.minecraft("nausea"),
      Id.minecraft("blindness"), Id.minecraft("hunger"), Id.minecraft("darkness"), Id.minecraft("levitation"),
      Id.minecraft("bad_omen"), Id.minecraft("unluck"));

  public StillWater(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("milk_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().decayByLevel, level), 1), 1);
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    int extra = (int) Math.round(20D * (byLevel(getConfig().decayByLevel, level) - 1D));
    List<EffectInstance> shortened = new ArrayList<>();
    for (EffectInstance effect : player.effects()) {
      if (harmful(effect.type()) && effect.durationTicks() > 0) {
        shortened.add(effect);
      }
    }
    for (EffectInstance effect : shortened) {
      int left = effect.durationTicks() - extra;
      if (left <= 0) {
        player.removeEffect(effect.type());
      } else {
        player.setEffectDuration(effect.type(), left);
      }
    }
    if (shortened.isEmpty()) {
      return false;
    }
    cue(player.location(), new FxCue(UnarmedDeclarations.cue("still_water"),
        FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
        });
    return true;
  }

  static boolean harmful(Id type) {
    return HARMFUL.contains(type) || AdaptApi.platform().host().registries().effectCategory(type) == EffectCategory.HARMFUL;
  }

  @ConfigDescription("Harmful effects on you run out faster while you Meditate.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "How many times as fast harmful effects run out at levels 1, 2 and 3.", impact = "Higher values clear poison sooner.")
    double[] decayByLevel = {1.5D, 2D, 2.5D};
  }
}
