package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.EnumSet;
import java.util.Set;

/** Unarmed leading Golemancy, second ability: Meditating next to your golems heals them. */
public final class SharedCalm extends MeditationAbility<SharedCalm.Config> {
  private static final Rgb CHI_TINT = new Rgb(150, 230, 210);
  private static final Set<GolemBody> BODIES = EnumSet.allOf(GolemBody.class);

  public SharedCalm(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glistering_melon_slice"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    boolean healed = false;
    for (GolemHandle golem : UnarmedGolems.near(player.uuid(), player.location(), getConfig().radius, BODIES)) {
      MobRef body = golem.entity();
      if (body.health() < body.maxHealth()) {
        body.heal(byLevel(getConfig().healByLevel, level));
        UnarmedFx.line("unarmed/shared_calm", body.uuid().toString(), player, player.location().add(0D, 1D, 0D),
            body.location().add(0D, body.height() / 2D, 0D), CHI_TINT, 20);
        cue(body.location().add(0D, body.height(), 0D), FxCue.of(UnarmedDeclarations.cue("chi_thread")), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> fx
            .particle(Particles.HEART, 1, 0.2D, 0.2D, 0.2D, 0D, 0D));
        healed = true;
      }
    }
    return healed;
  }

  @ConfigDescription("Meditating next to your golems heals them while you build absorption.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "Health each golem gets back per second at levels 1, 2 and 3.", impact = "Higher values mend golems faster.")
    double[] healByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Blocks around you golems must be to share the calm.", impact = "Higher values reach golems farther away.")
    double radius = 6D;
  }
}
