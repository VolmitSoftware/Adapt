package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.adaptation.ranged.HeartseekerGuidance;
import art.arcane.adapt.content.adaptation.ranged.RangedHeartseeker;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.SeekTrail;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;

/**
 * Discovery leading Ranged, first ability: a creature you study with Insight stays locked for a while, and your next
 * arrow seeks it as a Heartseeker arrow does with no draw lock, at the top level even behind cover.
 */
public final class StudiedTarget extends PairAbility<StudiedTarget.Config> {
  private static final Rgb LOCK = new Rgb(200, 50, 40);
  private static final List<BiPredicate<PlayerRef, LivingRef>> SEE_THROUGH = new CopyOnWriteArrayList<>();

  private final GazeTimer gaze = new GazeTimer();
  private final Map<UUID, Lock> locks = playerState();
  private final Map<UUID, ProjectileRef> shots = playerState();
  private final Map<UUID, Release> releases = playerState();

  public StudiedTarget(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(gazeMillis(level), 2), 1);
    statLore(v, Format.f(reach(level), 0), 2);
    statLore(v, Format.duration(lockMillis(level), 0), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> study(player));
      }
    }
  }

  private void study(PlayerRef player) {
    int level = getActiveLevel(player);
    GazeTimer.Gaze look = level <= 0 ? null : gaze.lookThrough(player, reach(level),
        (LivingRef creature) -> glowing(player, creature));
    long now = System.currentTimeMillis();
    if (look == null || look.target() instanceof PlayerRef || look.heldMillis(now) < gazeMillis(level)) {
      return;
    }
    Lock previous = locks.put(player.uuid(), new Lock(look.target(), now + lockMillis(level)));
    if ((previous == null || !previous.target().uuid().equals(look.target().uuid()))
        && !MarkViews.entity(getId().toString(), "lock", player, look.target(), LOCK, (int) (lockMillis(level) / 50L))) {
      TradeLooks.ping(this, look.target().location(), 1.0D, 0.6D, 16, LOCK, FxKind.FUNCTIONAL, player);
    }
  }

  /**
   * Lets the study accept a creature the predicate marks as glowing for the player without line of sight; players
   * are never accepted this way.
   */
  public static Subscription seeThrough(BiPredicate<PlayerRef, LivingRef> glowing) {
    SEE_THROUGH.add(glowing);
    return () -> SEE_THROUGH.remove(glowing);
  }

  private static boolean glowing(PlayerRef player, LivingRef creature) {
    if (creature instanceof PlayerRef) {
      return false;
    }
    for (BiPredicate<PlayerRef, LivingRef> glow : SEE_THROUGH) {
      if (glow.test(player, creature)) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef arrow)
        || !ShotFilter.launcher(getConfig().launchers, e.bow()) || !ShotFilter.projectile(getConfig().projectiles, arrow)
        || RangedHeartseeker.isSeekingProjectile(arrow)) {
      return;
    }
    long tick = AdaptApi.clock().tick();
    Release release = releases.get(player.uuid());
    if (release != null && release.tick() == tick && release.launcher().equals(e.bow().type())) {
      if (getActiveLevel(player) > 0 && release.target().isValid() && !release.target().isDead()) {
        home(player, arrow, release.target());
      }
      return;
    }
    Lock lock = locks.remove(player.uuid());
    int level = getActiveLevel(player);
    if (lock == null || level <= 0 || lock.until() < System.currentTimeMillis() || !lock.target().isValid()
        || lock.target().isDead() || (level < getConfig().throughCoverLevel && !player.hasLineOfSight(lock.target()))) {
      return;
    }
    shots.put(player.uuid(), arrow);
    try {
      if (fire(player, lock.target(), null, false)) {
        releases.put(player.uuid(), new Release(tick, e.bow().type(), lock.target()));
      }
    } finally {
      shots.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
    locks.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    ProjectileRef arrow = shots.get(use.player().uuid());
    if (target == null || arrow == null) {
      return Outcome.MISSED;
    }
    home(use.player(), arrow, target);
    return Outcome.lasting(target, 20);
  }

  /** Sends {@code arrow} after {@code target}, as a homing bolt where bolts exist; a trident is never replaced. */
  private void home(PlayerRef player, ProjectileRef arrow, LivingRef target) {
    Optional<Bolt> bolt = RangedProjectiles.TRIDENT.equals(arrow.type()) ? Optional.empty()
        : BoltPort.current().adopt(arrow, BoltSpec.builder(AdaptIds.EntityStyles.BOLT).trail(AdaptParticles.INK.type()).build());
    if (bolt.isPresent()) {
      bolt.get().home(target, getConfig().homingDegreesPerTick);
      return;
    }
    Vec3 launch = arrow.velocity();
    Flight flight = new Flight(arrow, target, HeartseekerGuidance.seekSpeed(arrow), arrow.location().position(),
        launch.lengthSquared() <= 1.0E-6 ? player.eyeLocation().direction() : launch.normalize(),
        System.currentTimeMillis());
    AdaptApi.scheduler().runEntity(arrow, () -> steer(flight), 1);
  }

  private void steer(Flight flight) {
    ProjectileRef arrow = flight.arrow;
    LivingRef target = flight.target;
    if (!arrow.isValid() || arrow.isDead() || arrow.isInBlock() || arrow.isOnGround()
        || System.currentTimeMillis() - flight.launchedAt > getConfig().maxFlightMillis
        || !target.isValid() || target.isDead() || !target.world().uid().equals(arrow.world().uid())
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(target))) {
      return;
    }
    Vec3 position = arrow.location().position();
    Vec3 velocity = arrow.velocity();
    Vec3 aim = target.location().add(0D, target.height() * 0.6D, 0D).position();
    HeartseekerGuidance.Turn turn = HeartseekerGuidance.steer(new HeartseekerGuidance.Arc(12D, 8D, 2.5D, 10D, 18D),
        velocity.lengthSquared() <= 1.0E-6 ? flight.arcDirection : velocity.normalize(), position, aim, flight.arcOrigin,
        flight.arcDirection, position.distance(flight.arcOrigin), flight.arcActive);
    flight.arcActive = turn.arcActive();
    HeartseekerGuidance.fly(arrow, turn.direction(), flight.speed);
    SeekTrail.hold(this, arrow);
    AdaptApi.scheduler().runEntity(arrow, () -> steer(flight), 1);
  }

  @Override
  public void unregister() {
    gaze.clear();
    super.unregister();
  }

  long gazeMillis(int level) {
    return Math.max(0L, byLevel(getConfig().gazeMillisByLevel, level));
  }

  double reach(int level) {
    return Math.max(1D, byLevel(getConfig().reachByLevel, level));
  }

  long lockMillis(int level) {
    return Math.max(0L, byLevel(getConfig().lockMillisByLevel, level));
  }

  private record Lock(LivingRef target, long until) {
  }

  /** The target one release seeks, so every arrow of a crossbow multishot follows it. */
  private record Release(long tick, Id launcher, LivingRef target) {
  }

  private static final class Flight {
    private final ProjectileRef arrow;
    private final LivingRef target;
    private final double speed;
    private final Vec3 arcOrigin;
    private final Vec3 arcDirection;
    private final long launchedAt;
    private volatile boolean arcActive = true;

    private Flight(ProjectileRef arrow, LivingRef target, double speed, Vec3 arcOrigin, Vec3 arcDirection, long launchedAt) {
      this.arrow = arrow;
      this.target = target;
      this.speed = speed;
      this.arcOrigin = arcOrigin;
      this.arcDirection = arcDirection;
      this.launchedAt = launchedAt;
    }
  }

  @ConfigDescription("A creature you study stays locked, and your next arrow seeks it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How fast the seeking arrow turns toward the target where it flies as a bolt, in degrees per tick.", impact = "Higher values curve harder.")
    double homingDegreesPerTick = 12D;
    @ConfigDoc(value = "How long you study a creature at levels 1, 2 and 3, in milliseconds.", impact = "Lower values lock faster.")
    long[] gazeMillisByLevel = {1000L, 750L, 500L};
    @ConfigDoc(value = "Farthest a creature can be locked from at levels 1, 2 and 3, in blocks.", impact = "Higher values lock from farther away.")
    double[] reachByLevel = {24D, 36D, 48D};
    @ConfigDoc(value = "How long a lock waits for the shot at levels 1, 2 and 3, in milliseconds.", impact = "Higher values allow slower shots.")
    long[] lockMillisByLevel = {8000L, 12_000L, 16_000L};
    @ConfigDoc(value = "The level from which the arrow seeks a locked creature behind cover.", impact = "Lower values let arrows curve around cover sooner.")
    int throughCoverLevel = 3;
    @ConfigDoc(value = "Longest a seeking arrow steers, in milliseconds.", impact = "Higher values let arrows chase longer.")
    long maxFlightMillis = 6000L;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
  }
}
