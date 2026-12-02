package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.content.adaptation.kinetics.KineticsStride;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkKernel;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Rift leading Kinetics, second ability: a Rift Blink reaches further the faster you run, and you keep that speed. */
public final class SlingshotBlink extends PairAbility<SlingshotBlink.Config> {
  private static final Id CUE = Id.adapt("rift/slingshot_blink");

  private final KineticsStride stride = new KineticsStride(playerState());

  public SlingshotBlink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    RiftBlink.contribute(getId(), RiftBlinkKernel.SPEED_REACH, (PlayerRef player) -> {
      int level = getActiveLevel(player);
      return level <= 0 ? 0D : byLevel(getConfig().maxExtraBlocksByLevel, level);
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxExtraBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    stride.track(e, getActiveLevel(player) > 0);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (!RiftBlinkShifts.blinked(e) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.to(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stride.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    PlayerRef player = use.player();
    double speed = stride.speed(player);
    if (e == null || speed < getConfig().minSpeed) {
      return Outcome.MISSED;
    }
    if (RiftMoves.predicted(e)) {
      stride.forget(player.uuid());
      Loc landing = e.to();
      Loc start = RiftMoves.from(e);
      cue(start.add(0D, 1D, 0D), new FxCue(CUE, RiftCues.path(start, landing)), FxPriority.TRANSITION,
          FxKind.AESTHETIC, player,
          (FxEmitter cueFx) -> {
            cueFx.particle(Particles.GUST, 1, 0D, 0D, 0D, 0D, 0D);
            RiftCues.threadRig(this, start.add(0D, 1D, 0D), landing.add(0D, 1D, 0D), player);
          });
      return Outcome.INSTANT;
    }
    double extra = Math.min(byLevel(getConfig().maxExtraBlocksByLevel, use.level()),
        speed * Math.max(0D, getConfig().blocksPerSpeed));
    Loc landing = e.to();
    Loc further = RiftBlinkShifts.stretched(this, e, extra);
    if (further != null && RiftBlinkShifts.redirect(this, e, further)) {
      cue(landing.add(0D, 1D, 0D), new FxCue(CUE, RiftCues.path(landing, further)), FxPriority.TRANSITION,
          FxKind.AESTHETIC, player,
          (FxEmitter cueFx) -> {
            cueFx.particle(Particles.GUST, 1, 0D, 0D, 0D, 0D, 0D);
            RiftCues.threadRig(this, landing.add(0D, 1D, 0D), further.add(0D, 1D, 0D), player);
          });
    }
    double kept = Math.min(speed, Math.max(0D, getConfig().maxCarriedSpeed));
    RiftBlinkShifts.carry(player, RiftBlinkShifts.heading(e).multiply(kept));
    stride.forget(player.uuid());
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Rift Blink reaches further the faster you run, and you keep that speed when you land.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks your running speed can add to a blink at levels 1, 2 and 3.", impact = "Higher values let fast runs blink further.")
    double[] maxExtraBlocksByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Blocks added for each block per tick of level speed you had before the blink.", impact = "Higher values reach the most extra length at lower speeds.")
    double blocksPerSpeed = 12D;
    @ConfigDoc(value = "Least level speed, in blocks per tick, that counts as running.", impact = "Higher values ask for a faster run before the blink stretches.")
    double minSpeed = 0.15D;
    @ConfigDoc(value = "Most level speed, in blocks per tick, kept after the blink.", impact = "Higher values let very fast runs keep more speed; lower values stop runaway launches.")
    double maxCarriedSpeed = 1.2D;
  }
}
