package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** Rift leading Chronos, second ability: Rift Gate channels run shorter, as if Accelerate ran on them. */
public final class QuickGate extends PairAbility<QuickGate.Config> {
  private static final Id CUE = Id.adapt("rift/quick_gate");
  private static final Rgb CLOCK_RIM = new Rgb(224, 176, 80);

  private final RiftGateTimings.Watch watch = new RiftGateTimings.Watch();

  public QuickGate(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("repeater"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(1D - byLevel(getConfig().channelShareByLevel, level), 0), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      watch.before(e.player());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !watch.started(player)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!RiftGateTimings.cut(player, byLevel(getConfig().channelShareByLevel, use.level()), false, CLOCK_RIM)) {
      return Outcome.MISSED;
    }
    cue(player.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
      RiftCues.riseRig(this, player.location(), player, 2.1D);
      RiftCues.ringRig(this, player.location(), player, 0.9D, 0.3D);
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Rift Gate channels run shorter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the Rift Gate channel kept at levels 1, 2 and 3.", impact = "Lower values make the channel shorter.")
    double[] channelShareByLevel = {0.75D, 0.6D, 0.5D};
  }
}
