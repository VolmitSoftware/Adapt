package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PathLog;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Discovery, second ability: sneak and right-click the air with a clock and you rewind along the path
 * you walked, several times faster than sprinting, until you sneak again, get hurt or the remembered path runs out.
 */
public final class Retrace extends PairAbility<Retrace.Config> {
  static final Id CUE = Id.adapt("chronos/retrace");
  static final Id END_CUE = Id.adapt("chronos/retrace_end");
  private static final Id CLOCK = Id.minecraft("clock");
  private static final double SPACING = 1D;
  private static final int AHEAD_POINTS = 4;
  private static final long CUE_UPDATE_TICKS = 5L;

  private final Map<UUID, Trail> trails = new ConcurrentHashMap<>();
  private final Map<UUID, Run> runs = new ConcurrentHashMap<>();

  public Retrace(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_boots"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().pathMinutesByLevel, level) * 60_000L, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().speedByLevel, level), 0) + "x", 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || runs.containsKey(player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    Trail trail = trails.computeIfAbsent(player.uuid(), (UUID unused) -> new Trail(getConfig().maxPoints));
    if (player.isGliding() || player.isFlying() || player.vehicle() != null) {
      trail.gap();
      return;
    }
    Loc at = e.to() == null ? player.location() : e.to();
    if (player.isOnGround() || player.isSwimming() || player.isClimbing() || player.isInWater() || nearGround(at)) {
      trail.add(at, AdaptApi.clock().millis());
    }
  }

  /** Within the jump height of a solid block below the feet. */
  private boolean nearGround(Loc at) {
    WorldRef world = at.world();
    for (double down = 0.5D; down <= getConfig().maxRise + 1.0E-6D; down += 0.5D) {
      if (world.blockAt(at.blockX(), (int) Math.floor(at.y() - down), at.blockZ()).isSolid()) {
        return true;
      }
    }
    return false;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || e.action() != InteractAction.RIGHT_CLICK_AIR || !player.isSneaking()
        || !CLOCK.equals(player.inventory().mainHand().type()) || runs.containsKey(player.uuid())
        || getActiveLevel(player) <= 0 || !UseDebounce.mayUse(e)) {
      return;
    }
    quote(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Trail trail = trails.get(player.uuid());
    if (trail == null || runs.containsKey(player.uuid())) {
      return Outcome.MISSED;
    }
    long oldest = AdaptApi.clock().millis() - byLevel(getConfig().pathMinutesByLevel, use.level()) * 60_000L;
    Route route = trail.route(oldest);
    if (route.points().size() < 2 || !joins(player.location(), route.points().get(0))
        || !ChronoTimeBottle.spendCarried(player, getConfig().secondsPerTenSecondsOfPath)) {
      return Outcome.MISSED;
    }
    Run run = new Run(route, use.level(), getConfig().pathMillisPerPayment);
    run.attach = Fx.attach(this, player, new FxCue(CUE, args(route, 0)), FxKind.AESTHETIC, player);
    if (!run.attach.active()) {
      fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.6F, 0.9F);
    }
    runs.put(player.uuid(), run);
    run.task = AdaptApi.scheduler().repeatEntity(player, () -> step(player, run), 1L, 1L, () -> stop(player, run));
    if (run.task == null) {
      runs.remove(player.uuid(), run);
      run.attach.end();
      return Outcome.MISSED;
    }
    return Outcome.QUIET;
  }

  /** One tick of the rewind: walks the carried distance along the route, then moves the player to the last point reached. */
  void step(PlayerRef player, Run run) {
    if (runs.get(player.uuid()) != run || !player.isOnline() || player.isDead()) {
      stop(player, run);
      return;
    }
    Config config = getConfig();
    run.carry += byLevel(config.speedByLevel, run.level) * config.sprintBlocksPerSecond / 20D;
    List<Loc> points = run.route.points();
    int reached = run.index;
    boolean ended = false;
    while (reached + 1 < points.size()) {
      Loc from = points.get(reached);
      Loc next = points.get(reached + 1);
      double length = from.distance(next);
      if (run.carry < length) {
        break;
      }
      if (!passable(player, from, next) || !paid(player, run, reached + 1)) {
        ended = true;
        break;
      }
      run.carry -= length;
      reached++;
    }
    if (reached != run.index) {
      run.index = reached;
      player.teleportKeepingRotation(points.get(reached), TeleportCause.PLUGIN);
      player.setFallDistance(0F);
    }
    if (ended || reached + 1 >= points.size()) {
      stop(player, run);
      return;
    }
    if (++run.ticks % CUE_UPDATE_TICKS == 0L) {
      if (run.attach.active()) {
        run.attach.update(args(run.route, reached));
      } else {
        Loc ahead = points.get(Math.min(points.size() - 1, reached + AHEAD_POINTS));
        fx(player.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player)
            .particle(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.5F), 2, 0D, 0.3D, 0D, 0.2D, 0D);
        fx(ahead, FxPriority.TRAIL, FxKind.AESTHETIC, player)
            .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), 2, 0D, 0.05D, 0D, 0.15D, 0D);
      }
    }
  }

  /** Whether the player still stands where the path ends, so a fall or flight since then is never climbed back up. */
  private boolean joins(Loc at, Loc newest) {
    return at.sameWorld(newest) && at.distance(newest) <= getConfig().maxGapBlocks
        && newest.y() - at.y() <= getConfig().maxRise;
  }

  /** Whether the step from {@code from} to {@code next} is part of one ground walk the player may still take. */
  private boolean passable(PlayerRef player, Loc from, Loc next) {
    Config config = getConfig();
    if (!from.sameWorld(next) || from.distance(next) > config.maxGapBlocks || next.y() - from.y() > config.maxRise
        || !next.world().isChunkLoaded(next.blockX() >> 4, next.blockZ() >> 4)
        || !RiftBlinkPath.isSafeDestination(next, player.height())) {
      return false;
    }
    Loc admitted = RiftBlink.admitPredicted(this, player, from, next);
    return admitted != null && admitted.distanceSquared(next) < 1.0E-6D;
  }

  /** Charges one stored second for each further stretch of recorded walking time the rewind covers. */
  private boolean paid(PlayerRef player, Run run, int index) {
    long covered = run.route.times().get(0) - run.route.times().get(index);
    while (covered > run.paidMillis) {
      if (!ChronoTimeBottle.spendCarried(player, getConfig().secondsPerTenSecondsOfPath)) {
        return false;
      }
      run.paidMillis += getConfig().pathMillisPerPayment;
    }
    return true;
  }

  private void stop(PlayerRef player, Run run) {
    if (!runs.remove(player.uuid(), run)) {
      return;
    }
    if (run.task != null) {
      run.task.cancel();
    }
    run.attach.end();
    Trail trail = trails.get(player.uuid());
    if (trail != null) {
      trail.keepFrom(run.route, run.index);
    }
    player.setFallDistance(0F);
    spendQuote(player);
    HudStatus.cooldown(player, this, cooldownMillis(run.level));
    Loc at = player.location();
    cue(at, FxCue.of(END_CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.6F), 4, 0D, 0.9D, 0D, 0.3D, 0D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1F));
  }

  private FxArgs args(Route route, int index) {
    List<Loc> points = route.points();
    Loc ahead = points.get(Math.min(points.size() - 1, index + AHEAD_POINTS));
    return FxArgs.builder().vector("ahead", ahead.position()).build();
  }

  private void stopIfRunning(PlayerRef player) {
    Run run = runs.get(player.uuid());
    if (run != null) {
      stop(player, run);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking()) {
      stopIfRunning(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && e.damage() > 0D && e.entity() instanceof PlayerRef player) {
      stopIfRunning(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    Trail trail = trails.get(e.player().uuid());
    if (!e.isCancelled() && trail != null && !runs.containsKey(e.player().uuid())) {
      trail.gap();
    }
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    stopIfRunning(e.player());
    Trail trail = trails.get(e.player().uuid());
    if (trail != null) {
      trail.gap();
    }
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    stopIfRunning(e.player());
    trails.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stopIfRunning(e.player());
    trails.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (Map.Entry<UUID, Run> entry : List.copyOf(runs.entrySet())) {
      Run run = entry.getValue();
      runs.remove(entry.getKey(), run);
      if (run.task != null) {
        run.task.cancel();
      }
      run.attach.end();
    }
    trails.clear();
    super.unregister();
  }

  /** A rewind in progress: the route newest point first, how far along it is and what it has paid. */
  static final class Run {
    final Route route;
    final int level;
    int index;
    double carry;
    long paidMillis;
    long ticks;
    FxAttach attach = FxAttach.NONE;
    TaskHandle task;

    Run(Route route, int level, long paidMillis) {
      this.route = route;
      this.level = level;
      this.paidMillis = paidMillis;
    }
  }

  /** The newest stretch of a recorded path, newest point first, with when each point was recorded. */
  record Route(List<Loc> points, List<Long> times) {
  }

  /** A player's recorded ground path: a {@link PathLog} and the time of each of its points. */
  static final class Trail {
    private final PathLog log;
    private final ArrayDeque<Long> times = new ArrayDeque<>();
    private final int capacity;
    private Loc last;
    private boolean gapPending;

    Trail(int capacity) {
      this.capacity = capacity;
      this.log = new PathLog(capacity, SPACING);
    }

    synchronized void add(Loc at, long now) {
      if (last != null && !gapPending && last.sameWorld(at) && last.distanceSquared(at) < SPACING * SPACING) {
        return;
      }
      log.add(at);
      times.addLast(now);
      if (times.size() > capacity) {
        times.removeFirst();
      }
      last = at;
      gapPending = false;
    }

    synchronized void gap() {
      log.gap();
      gapPending = true;
    }

    /** The newest stretch recorded at or after {@code oldest}, newest point first. */
    synchronized Route route(long oldest) {
      List<Loc> points = log.reversed(capacity);
      List<Loc> kept = new ArrayList<>(points.size());
      List<Long> stamps = new ArrayList<>(points.size());
      Iterator<Long> newest = times.descendingIterator();
      for (Loc point : points) {
        long at = newest.hasNext() ? newest.next() : Long.MIN_VALUE;
        if (at < oldest) {
          break;
        }
        kept.add(point);
        stamps.add(at);
      }
      return new Route(List.copyOf(kept), List.copyOf(stamps));
    }

    /** Forgets the part of {@code route} newer than its point {@code index}, which becomes the newest point. */
    synchronized void keepFrom(Route route, int index) {
      log.clear();
      times.clear();
      last = null;
      gapPending = false;
      for (int i = route.points().size() - 1; i >= index; i--) {
        add(route.points().get(i), route.times().get(i));
      }
    }
  }

  @ConfigDescription("Rewind along the path you walked, several times faster than sprinting.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Minutes of walking remembered at levels 1, 2 and 3.", impact = "Higher values rewind farther back.")
    long[] pathMinutesByLevel = {5L, 10L, 20L};
    @ConfigDoc(value = "Rewind speed as a multiple of sprinting at levels 1, 2 and 3.", impact = "Higher values rewind faster.")
    double[] speedByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Sprinting speed in blocks a second.", impact = "Match the server's sprint speed.")
    double sprintBlocksPerSecond = 5.612D;
    @ConfigDoc(value = "Stored seconds paid for each stretch of rewound walking.", impact = "Higher values cost more stored time.")
    double secondsPerTenSecondsOfPath = 1D;
    @ConfigDoc(value = "Milliseconds of recorded walking each payment covers.", impact = "Higher values make long rewinds cheaper.")
    long pathMillisPerPayment = 10_000L;
    @ConfigDoc(value = "Longest step between two recorded points before the rewind stops there, in blocks.", impact = "Higher values cross bigger breaks in the path.")
    double maxGapBlocks = 4D;
    @ConfigDoc(value = "Highest rise between two recorded points before the rewind stops there, in blocks.", impact = "Higher values climb back up bigger drops.")
    double maxRise = 1.5D;
    @ConfigDoc(value = "Most points remembered per player, one per block walked.", impact = "Higher values remember longer paths at a memory cost.")
    int maxPoints = 8000;

    public Config() {
      cooldownMillisByLevel = new long[]{90_000L, 60_000L, 45_000L};
    }
  }
}
