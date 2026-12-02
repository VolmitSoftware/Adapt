package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Rift leading Agility, second ability: a Rift Gate started at full Wind Up channels shorter. */
public final class GateSprint extends PairAbility<GateSprint.Config> {
  private static final Id CUE = Id.adapt("rift/gate_sprint");

  private static final Id STREAK_LAYER = LayerLook.declare(Id.adapt("rift/tear_streaks"), LayerLook.aura(0x9A5FE0));
  private static final int STREAK_TICKS = 60;

  private final RiftGateTimings.Watch watch = new RiftGateTimings.Watch();
  private final Map<UUID, Long> sprintingSince = new ConcurrentHashMap<>();

  public GateSprint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crying_obsidian"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(1D - byLevel(getConfig().channelShareByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().windUpMillis, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    if (e.isSprinting()) {
      sprintingSince.putIfAbsent(e.player().uuid(), AdaptApi.platform().host().currentTick());
    } else {
      sprintingSince.remove(e.player().uuid());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    sprintingSince.remove(e.player().uuid());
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
    if (getActiveLevel(player) <= 0 || !watch.started(player) || !woundUp(player)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!RiftGateTimings.cut(player, byLevel(getConfig().channelShareByLevel, use.level()), false)) {
      return Outcome.MISSED;
    }
    sprintingSince.remove(player.uuid());
    RiftFidelity.layer(player, STREAK_LAYER, 0, RiftFidelity.TEAR, STREAK_TICKS);
    cue(player.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.CLOUD, 8, 0D, 0.2D, 0D, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  private boolean woundUp(PlayerRef player) {
    Long since = sprintingSince.get(player.uuid());
    return player.isSprinting() && since != null && (AdaptApi.platform().host().currentTick() - since) * 50L >= getConfig().windUpMillis;
  }

  @ConfigDescription("A Rift Gate started at full sprint channels shorter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the Rift Gate channel kept at levels 1, 2 and 3.", impact = "Lower values make the channel shorter.")
    double[] channelShareByLevel = {0.75D, 0.6D, 0.45D};
    @ConfigDoc(value = "Unbroken sprint that counts as full Wind Up, in milliseconds.", impact = "Higher values ask for a longer run before the gate.")
    long windUpMillis = 3000L;
  }
}
