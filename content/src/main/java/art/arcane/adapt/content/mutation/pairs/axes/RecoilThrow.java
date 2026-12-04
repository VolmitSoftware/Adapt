package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedLungeShot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;


/** Axes leading Ranged, second ability: an axe thrown in midair pushes you backward as Lunge Shot does. */
public final class RecoilThrow extends PairAbility<RecoilThrow.Config> {
  public RecoilThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crossbow"));
    requires(Worldsplitter.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().pushShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (player.isOnGround() || getActiveLevel(player) <= 0) {
      return;
    }
    if (AxesKit.justThrown(player) != null) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double push = push(player, use.level());
    Vec3 look = player.eyeLocation().direction().normalize();
    player.setVelocity(player.velocity().subtract(look.multiply(push)));
    cue(player.location().add(0D, 1D, 0D), new FxCue(AxesDeclarations.CUE_RECOIL_PUFF,
            FxArgs.builder().vector("direction", look.multiply(-1D)).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> GearRigs.halo(this, player.location().add(0D, 1D, 0D).add(look.multiply(-0.6D)), look, 0.2D, 0.7D, GearRigs.CLOUD,
            7, FxKind.AESTHETIC, player, GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  private double push(PlayerRef player, int level) {
    RangedLungeShot lunge = owned(RangedLungeShot.ID, RangedLungeShot.class);
    return (lunge == null || !lunge.isEnabled() ? getConfig().push
        : lunge.getSpeed(lunge.getLevelPercent(Math.max(1, AxesKit.level(player, lunge)))))
        * byLevel(getConfig().pushShareByLevel, level);
  }

  @ConfigDescription("An axe thrown in midair pushes you backward as Lunge Shot does.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Lunge Shot's push at levels 1, 2 and 3.", impact = "Higher values throw you back farther.")
    double[] pushShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Push in blocks per tick when Lunge Shot is not registered.", impact = "Higher values throw you back farther.")
    double push = 1D;
  }
}
