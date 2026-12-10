package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.kinetics.KineticsStride;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkKernel;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Rift leading Agility, first ability: a blink keeps your run speed and lands you with your Skyrunner mid-air charges,
 * which serve Wall Jump latches and Air Dash alike, refilled.
 */
public final class RunningBlink extends PairAbility<RunningBlink.Config> {
  private static final int PIPS_TICKS = 40;

  private final KineticsStride stride = new KineticsStride(playerState());

  public RunningBlink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    RiftBlink.contribute(getId(), RiftBlinkKernel.KEEP, (PlayerRef player) -> {
      int level = getActiveLevel(player);
      return level <= 0 ? 0D : byLevel(getConfig().keptSpeedByLevel, level);
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().keptSpeedByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    stride.track(e, getActiveLevel(e.player()) > 0);
  }

  @Handle(priority = EventPriority.MONITOR)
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
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double speed = stride.speed(player) * byLevel(getConfig().keptSpeedByLevel, use.level());
    stride.forget(player.uuid());
    boolean sprinting = player.isSprinting();
    if (speed >= getConfig().minSpeed && !RiftMoves.predicted(e)) {
      RiftBlinkShifts.carry(player, RiftBlinkShifts.heading(e).multiply(speed));
    }
    AdaptApi.scheduler().runEntity(player, () -> refill(player, sprinting), 1L);
    return Outcome.INSTANT;
  }

  /** Keeps the sprint and fills the Skyrunner charges once the blink has landed. */
  private static void refill(PlayerRef player, boolean sprinting) {
    if (!player.isOnline()) {
      return;
    }
    if (sprinting) {
      player.setSprinting(true);
    }
    Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if (skyrunner != null && skyrunner.isEnabled()) {
      skyrunner.refreshCharge(player);
      showCharges(player, skyrunner);
    }
  }

  /** The refilled mid-air charges as a row of pips above the hotbar, where the client draws HUD widgets. */
  private static void showCharges(PlayerRef player, Skyrunner skyrunner) {
    int max = skyrunner.getMidAirCharges(skyrunner.getActiveLevel(player));
    if (max <= 0) {
      return;
    }
    int count = skyrunner.charges.getOrDefault(player.uuid(), max);
    ScreenPort.current().hud(player, HudWidgets.PIPS, FxArgs.builder().integer(HudWidgets.COUNT, count)
        .integer(HudWidgets.MAX, max).integer(HudWidgets.TICKS, PIPS_TICKS)
        .text(HudWidgets.KEY, "running_blink").build());
  }

  @ConfigDescription("A blink keeps your run speed and refills your Skyrunner mid-air charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your level run speed kept through the blink at levels 1, 2 and 3.", impact = "Higher values land you running faster.")
    double[] keptSpeedByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Least kept speed, in blocks per tick, worth carrying; slower runs keep the blink's own push.", impact = "Higher values only carry real sprints.")
    double minSpeed = 0.1D;
  }
}
