package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** Unarmed leading Tragoul, second ability: Meditation's pulses also fill Crimson Tide's blood reservoir. */
public final class StillBlood extends MeditationAbility<StillBlood.Config> {
  public StillBlood(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heartsByLevel, level), 1), 1);
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    CrimsonTide tide = RedHaymaker.tide(player);
    if (tide == null || tide.fill(player, byLevel(getConfig().heartsByLevel, level) * 2D) <= 0D) {
      return false;
    }
    cue(player.location().add(0D, 1D, 0D), new FxCue(UnarmedDeclarations.cue("chi_inhale"), FxArgs.builder().color("color", new Rgb(176, 24, 24)).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.DAMAGE_INDICATOR, 2, 0.2D, 0.2D, 0.2D, 0.02D, 0D));
    return true;
  }

  @ConfigDescription("Meditation's pulses also fill Crimson Tide's blood reservoir.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "Hearts of blood each pulse stores at levels 1, 2 and 3.", impact = "Higher values fill the reservoir faster.")
    double[] heartsByLevel = {0.5D, 1D, 1.5D};
  }
}
