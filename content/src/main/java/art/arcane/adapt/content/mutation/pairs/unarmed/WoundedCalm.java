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
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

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
    if (player.health() >= player.maxHealth() * getConfig().woundedShare
        && TargetRules.hostiles(this, player, player.location(), getConfig().alertRadius, 1).isEmpty()) {
      return false;
    }
    double extra = getConfig().meditationGain * (byLevel(getConfig().speedByLevel, level) - 1D);
    if (UnarmedKit.absorb(player, extra, UnarmedKit.meditationCap(player)) <= 0D) {
      return false;
    }
    cue(player.location().add(0D, 1D, 0D), new FxCue(UnarmedDeclarations.cue("chi_inhale"), FxArgs.builder().vector("dir", player.location().direction()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.WAX_ON, 1, 0D, -0.25D, 0D, 0.08D, 0D));
    return true;
  }

  @ConfigDescription("Meditate in sight of a hostile mob to build absorption faster before a fight. Below half health the same bonus works anywhere.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "Radius in blocks for sensing a visible threat during meditation.", impact = "Higher values grant the faster barrier farther from enemies.")
    double alertRadius = 10D;
    @ConfigDoc(value = "How many times as fast Meditation builds absorption when hurt, at levels 1, 2 and 3.", impact = "Higher values refill a hurt brawler faster.")
    double[] speedByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Absorption Meditation builds per second on its own, which this multiplies.", impact = "Match it to Meditation's gain per pulse.")
    double meditationGain = 0.5D;
    @ConfigDoc(value = "Share of your maximum health below which you count as hurt.", impact = "Higher values speed Meditation up sooner.")
    double woundedShare = 0.5D;
  }
}
