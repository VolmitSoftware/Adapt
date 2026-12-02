package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeMotion;
import art.arcane.adapt.content.adaptation.ranged.RangedLungeShot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

/** Axes leading Ranged, second ability: an axe thrown in midair pushes you backward as Lunge Shot does. */
public final class RecoilThrow extends PairAbility<RecoilThrow.Config> {
  public RecoilThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crossbow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().pushShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !AxeMotion.available()) {
      return;
    }
    AxeMotion.grant(player, AxesDeclarations.KERNEL_RECOIL_THROW, new MotionTuning(level,
        Map.of("speed", -push(player, level), "lift", 0.15D)));
    AxeMotion.charge(player, AxesDeclarations.KERNEL_RECOIL_THROW,
        !player.isOnGround() && ItemKinds.isAxe(player.inventory().mainHand()) ? 1 : 0);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (player.isOnGround() || getActiveLevel(player) <= 0 || AxeMotion.available()) {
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
        (FxEmitter fallback) -> fallback
            .trail(Particles.CLOUD, -look.x(), -look.y(), -look.z(), 1.2D, 6));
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
