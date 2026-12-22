package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.kinetics.KineticsStride;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkKernel;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Agility, first ability: a blink, pearl landing or anchor trip taken at a run lands you still running
 * with Slipstream at its top speed, held while you keep sprinting, and keeps your run speed along the blink.
 */
public final class RunningBlink extends PairAbility<RunningBlink.Config> {
  private static final Id CUE = Id.adapt("rift/running_blink");
  private static final long TICK_MILLIS = 50L;

  private final KineticsStride stride = new KineticsStride(playerState());
  private final Map<UUID, Long> sprintedAt = playerState();
  private Subscription keeps = Subscription.NONE;

  public RunningBlink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(Slipstream.ID);
    PhaseStep.contribute(getId(), RiftBlinkKernel.KEEP, (PlayerRef player) -> {
      int level = getActiveLevel(player);
      return level <= 0 || !running(player) ? 0D : byLevel(getConfig().carryShareByLevel, level);
    });
    keeps = Slipstream.keepOnRiftTeleport((PlayerTeleportEvent e) -> getActiveLevel(e.player()) > 0 && arrives(e));
  }

  @Override
  public void unregister() {
    keeps.cancel();
    keeps = Subscription.NONE;
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().fullHoldTicksByLevel, level) * TICK_MILLIS, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().carryShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    boolean active = getActiveLevel(player) > 0;
    stride.track(e, active);
    if (active && player.isSprinting()) {
      sprintedAt.put(player.uuid(), now());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      sprintedAt.put(e.player().uuid(), now());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !arrives(e) || !running(player)) {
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
    Slipstream stream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    PlayerRef player = use.player();
    if (e == null || stream == null || stream.getActiveLevel(player) <= 0) {
      return Outcome.MISSED;
    }
    int level = use.level();
    stream.fill(player.uuid(), byLevel(getConfig().fullHoldTicksByLevel, level) * TICK_MILLIS);
    double speed = stride.speed(player) * byLevel(getConfig().carryShareByLevel, level);
    stride.forget(player.uuid());
    Vec3 heading = RiftBlinkShifts.heading(e);
    if (speed >= getConfig().minSpeed && !RiftMoves.predicted(e)) {
      RiftBlinkShifts.carry(player, heading.multiply(speed));
    }
    AdaptApi.scheduler().runEntity(player, () -> keepSprint(player), 1L);
    cue(e.to(), new FxCue(CUE, FxArgs.builder().vector("direction", heading).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .trail(Particles.REVERSE_PORTAL, -heading.x(), 0D, -heading.z(), 2.5D, 8)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.35F, 1.7F));
    return Outcome.QUIET;
  }

  /** A blink, pearl landing or anchor trip: every rift move that sets the player down somewhere. */
  private static boolean arrives(PlayerTeleportEvent e) {
    return RiftBlinkShifts.blinked(e) || RiftMoves.isPearl(e) || RiftTeleports.kind(e) == RiftTeleports.Kind.TRAVEL;
  }

  private boolean running(PlayerRef player) {
    if (player.isSprinting()) {
      return true;
    }
    Long last = sprintedAt.get(player.uuid());
    return last != null && now() - last <= getConfig().sprintGraceMillis;
  }

  private static void keepSprint(PlayerRef player) {
    if (player.isOnline() && !player.isDead()) {
      player.setSprinting(true);
    }
  }

  private static long now() {
    return AdaptApi.clock().millis();
  }

  @ConfigDescription("A blink, pearl landing or anchor trip taken at a run lands you at Slipstream's full speed, kept while you sprint.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long Slipstream's full speed is held while you keep sprinting, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep the top speed longer after each blink.")
    int[] fullHoldTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Share of your run speed kept along the blink at levels 1, 2 and 3.", impact = "Higher values land you running faster.")
    double[] carryShareByLevel = {0.75D, 1D, 1D};
    @ConfigDoc(value = "How soon after the last sprint a blink still counts as taken at a run, in milliseconds.", impact = "Higher values forgive a sprint that just ended.")
    long sprintGraceMillis = 500L;
    @ConfigDoc(value = "Least kept speed, in blocks per tick, worth carrying; slower runs keep the blink's own push.", impact = "Higher values only carry real sprints.")
    double minSpeed = 0.1D;
  }
}
