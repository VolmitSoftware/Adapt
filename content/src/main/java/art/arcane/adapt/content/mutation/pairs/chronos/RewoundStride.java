package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.content.adaptation.agility.AgilityRunRamp;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Agility, second ability: a recall puts back part of the Slipstream run-up you had at the mark, held
 * until you next sprint, and refills Skyrunner's wall latches and mid-air charges. The run-up is sampled while you move.
 */
public final class RewoundStride extends RecallKit<RewoundStride.Config> {
  private static final Id CUE = Id.adapt("chronos/rewound_stride");

  private static final long KEEP_MILLIS = 8_000L;
  private static final long PENDING_MILLIS = 5_000L;
  private final Map<UUID, Deque<Run>> runs = new ConcurrentHashMap<>();
  private final Map<UUID, Run> pending = new ConcurrentHashMap<>();

  public RewoundStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("powered_rail"));
  }

  private record Run(long at, double ticks) {
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().restoredByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    long now = System.currentTimeMillis();
    Deque<Run> history = runs.get(player.uuid());
    if (history != null && !history.isEmpty() && now - history.peekLast().at() < getConfig().sampleIntervalMillis) {
      return;
    }
    Slipstream windUp = owned(Slipstream.ID, Slipstream.class);
    if (windUp == null || getActiveLevel(player) <= 0) {
      return;
    }
    AgilityRunRamp.State state = windUp.runRamp.states.get(player.uuid());
    Deque<Run> log = runs.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>());
    synchronized (log) {
      log.addLast(new Run(now, state == null ? 0D : state.runningTicks));
      while (now - log.peekFirst().at() > KEEP_MILLIS) {
        log.removeFirst();
      }
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerToggleSprintEvent e) {
    if (e.isSprinting()) {
      resume(e.player());
    }
  }

  @Override
  protected void arrived(PlayerRef player, Recall recall) {
    fire(player, null, player.location(), false, recall);
  }

  @Override
  protected void forget(UUID player) {
    runs.remove(player);
    pending.remove(player);
  }

  @Override
  public Outcome run(BlockUse use) {
    Recall recall = context(Recall.class);
    if (recall == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double restored = markedTicks(player.uuid(), recall.markAt()) * byLevel(getConfig().restoredByLevel, use.level());
    Skyrunner skyrunner = owned(Skyrunner.ID, Skyrunner.class);
    int skyLevel = skyrunner == null ? 0 : skyrunner.getActiveLevel(player);
    boolean latches = skyLevel > 0;
    if (latches) {
      skyrunner.wallRefreshes.remove(player.uuid());
      if (!player.isOnGround()) {
        int full = skyrunner.getMidAirCharges(skyLevel);
        skyrunner.setCharges(player, full, full);
        ChronosFidelity.hud(player, HudWidgets.PIPS, "dash", 40, FxArgs.builder()
            .integer(HudWidgets.COUNT, full)
            .integer(HudWidgets.MAX, full)
            .color(HudWidgets.COLOR, ChronosFidelity.CHRONO));
      }
    }
    if (restored <= 0D && !latches) {
      return Outcome.MISSED;
    }
    if (restored > 0D) {
      pending.put(player.uuid(), new Run(System.currentTimeMillis() + PENDING_MILLIS, restored));
      if (player.isSprinting()) {
        resume(player);
      }
    }
    cue(player.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.CLOUD, 8, 0, 0.1D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  private void resume(PlayerRef player) {
    Run run = pending.remove(player.uuid());
    Slipstream windUp = owned(Slipstream.ID, Slipstream.class);
    if (run == null || windUp == null || run.at() < System.currentTimeMillis()) {
      return;
    }
    AgilityRunRamp.State state = windUp.runRamp.states.computeIfAbsent(player.uuid(), (UUID id) -> new AgilityRunRamp.State());
    state.runningTicks = Math.max(state.runningTicks, run.ticks());
    state.snapNext = true;
  }

  /** The Slipstream run length sampled last at or before {@code at}, or the oldest sample when all are newer. */
  private double markedTicks(UUID player, long at) {
    Deque<Run> history = runs.get(player);
    if (history == null) {
      return 0D;
    }
    synchronized (history) {
      Run found = history.peekFirst();
      for (Run run : history) {
        if (run.at() > at) {
          break;
        }
        found = run;
      }
      return found == null ? 0D : found.ticks();
    }
  }

  @ConfigDescription("A Second Chance rewind puts back the Slipstream run-up you had at your mark and refills your Skyrunner charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the Slipstream run-up you had at the mark that comes back, at levels 1, 2 and 3.", impact = "Higher values drop you in faster; 1 restores all of it.")
    double[] restoredByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How often your Slipstream run-up is sampled while you move, in milliseconds.", impact = "Lower values restore a more exact run-up at a small cost.")
    long sampleIntervalMillis = 250L;
  }
}
