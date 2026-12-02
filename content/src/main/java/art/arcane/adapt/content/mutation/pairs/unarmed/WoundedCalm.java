package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** Unarmed leading Hunter, second ability: Meditation builds absorption faster while you are below half health. */
public final class WoundedCalm extends MeditationAbility<WoundedCalm.Config> {
  public WoundedCalm(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("beetroot"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedByLevel, level), 1), 1);
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    if (player.health() >= player.maxHealth() * getConfig().woundedShare) {
      return false;
    }
    double extra = getConfig().meditationGain * (byLevel(getConfig().speedByLevel, level) - 1D);
    if (UnarmedKit.absorb(player, extra, UnarmedKit.meditationCap(player)) <= 0D) {
      return false;
    }
    cue(player.location().add(0D, 1D, 0D), new FxCue(UnarmedDeclarations.cue("chi_inhale"), FxArgs.builder().color("color", new Rgb(194, 59, 34)).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.DAMAGE_INDICATOR, 2, 0D, 0D, 0D, 0.2D, 0.02D));
    return true;
  }

  @ConfigDescription("Meditation builds absorption faster while you are below half health.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "How many times as fast Meditation builds absorption when hurt, at levels 1, 2 and 3.", impact = "Higher values refill a hurt brawler faster.")
    double[] speedByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Absorption Meditation builds per second on its own, which this multiplies.", impact = "Match it to Meditation's gain per pulse.")
    double meditationGain = 0.5D;
    @ConfigDoc(value = "Share of your maximum health below which you count as hurt.", impact = "Higher values speed Meditation up sooner.")
    double woundedShare = 0.5D;
  }
}
