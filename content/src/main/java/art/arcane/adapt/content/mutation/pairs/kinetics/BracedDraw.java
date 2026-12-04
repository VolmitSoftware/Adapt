package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedHeavyDraw;
import art.arcane.adapt.content.adaptation.ranged.RangedShots;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;

/** Kinetics leading Ranged, third ability: braced in Heavy Frame, Heavy Draw's speed penalty shrinks. */
public final class BracedDraw extends PairAbility<BracedDraw.Config> {
  private static final Id CUE_RECOIL = Id.adapt("kinetics/braced_recoil");
  public BracedDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dispenser"));
    requires(RangedHeavyDraw.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().penaltyCutByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef projectile = e.projectile();
    if (projectile.shooter() instanceof PlayerRef p && getActiveLevel(p) > 0 && KineticsKit.braced(p)
        && RangedShots.isHeavyCapable(projectile) && KineticsKit.learned(RangedHeavyDraw.ID, p) > 0) {
      fire(p, null, p.location(), false, projectile);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef projectile = context(ProjectileRef.class);
    RangedHeavyDraw draw = PairAbility.owned(RangedHeavyDraw.ID, RangedHeavyDraw.class);
    if (projectile == null || draw == null) {
      return Outcome.MISSED;
    }
    int tagged = RangedHeavyDraw.readHeavyLevel(projectile);
    double factor = draw.getVelocityFactor(tagged > 0 ? tagged : KineticsKit.learned(RangedHeavyDraw.ID, use.player()));
    if (!(factor > 0D) || factor >= 1D) {
      return Outcome.MISSED;
    }
    double cut = byLevel(getConfig().penaltyCutByLevel, use.level());
    double scale = tagged > 0 ? (factor + ((1D - factor) * cut)) / factor
        : 1D + ((1D - factor) * cut * getConfig().unslowedShare);
    projectile.setVelocity(projectile.velocity().multiply(scale));
    if (BoltPort.current().adopt(projectile, BoltSpec.builder(AdaptIds.EntityStyles.BOLT).trail(Id.adapt("mass_mote"))
        .build()).isPresent()) {
      cue(use.player().eyeLocation(), KineticsKit.cue(CUE_RECOIL, this), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter fx) -> { });
      ScreenPort.current().play(use.player(), ScreenFx.pulse(AdaptIds.ScreenEffects.SCREEN_RUSH, 0.25F, 4));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Bracing in Heavy Frame steadies your aim: Heavy Draw's speed penalty shrinks while you hold still.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Heavy Draw's speed penalty taken away at levels 1, 2 and 3.", impact = "Higher values make braced heavy shots fly at full speed.")
    double[] penaltyCutByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of the penalty given as extra speed when the shot was not slowed, as under Stormshot.", impact = "Higher values make braced Stormshot arrows faster.")
    double unslowedShare = 0.5D;
  }
}
