package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.GlowLayers;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.TrackersCompass;
import art.arcane.adapt.content.adaptation.ranged.HeartseekerGuidance;
import art.arcane.adapt.content.adaptation.ranged.RangedHeartseeker;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Ranged, first ability: the nearest wild creature of the kind your Tracker's
 * Compass follows glows for you alone far past the compass's reach, and a bow drawn at it locks on from up to 64
 * blocks, so the arrow seeks it the way Trueflight's does.
 */
public final class CalledShot extends Signature<CalledShot.Config> {
  private static final GlowLayer LAYER = GlowLayers.HUNTER;
  private static final double VERTICAL_REACH = 48D;
  private static final double FOLIA_FLOOR = 16D;
  private final Map<UUID, Marked> marked = playerState();
  private final Map<UUID, Lock> locks = playerState();
  private final Map<UUID, ProjectileRef> shots = playerState();
  private final Map<UUID, Release> releases = playerState();

  public CalledShot(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("spyglass"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, (int) glowRange(level), 1);
    statLore(v, (int) lockRange(level), 2);
  }

  @Override
  public long cooldownMillis(int level) {
    return Math.max(0L, getConfig().cooldownMillis);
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
        AdaptApi.scheduler().runEntity(player, () -> mark(player));
      }
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    if (!e.startsItemUse() || !ShotFilter.launcher(getConfig().launchers, item)) {
      return;
    }
    Marked mark = marked.get(player.uuid());
    int level = getActiveLevel(player);
    if (level <= 0 || mark == null || mark.target() == null || !aimedAt(player, mark.target(), lockRange(level))) {
      locks.remove(player.uuid());
      return;
    }
    locks.put(player.uuid(), new Lock(mark.target(), System.currentTimeMillis() + getConfig().lockMillis));
    HunterFidelity.reticle(player, mark.target(), 1, 1, getConfig().lockMillis);
    cue(mark.target(), new FxCue(HunterFidelity.CUE_CALLED_SHOT, FxArgs.builder().number("mid", mark.target().height() * 0.5D).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player,
        (FxEmitter emitter) -> SignatureRigs.reticle(this, mark.target(), (int) Math.min(200L, getConfig().lockMillis / 50L),
            player));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || !ShotFilter.launcher(getConfig().launchers, e.bow())
        || !(e.projectile() instanceof ProjectileRef arrow) || !ShotFilter.projectile(getConfig().projectiles, arrow)
        || RangedHeartseeker.isSeekingProjectile(arrow)) {
      return;
    }
    long tick = AdaptApi.clock().tick();
    Release release = releases.get(player.uuid());
    if (release != null && release.tick() == tick && release.launcher().equals(e.bow().type())) {
      if (release.target().isValid() && !release.target().isDead()) {
        seek(player, arrow, release.target());
      }
      return;
    }
    Lock lock = locks.remove(player.uuid());
    if (lock == null || lock.until() < System.currentTimeMillis() || !lock.target().isValid() || lock.target().isDead()) {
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
    forget(e.player());
  }

  /** Unlearning stops the tick for this player, so the quarry's glow and any lock are dropped here. */
  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      forget(player);
      locks.remove(player.uuid());
      releases.remove(player.uuid());
    }
  }

  private void forget(PlayerRef player) {
    Marked mark = marked.remove(player.uuid());
    if (mark != null && mark.target() != null) {
      ViewerGlowPort.current().unset(LAYER, mark.target().uuid(), mark.target().entityId(), player);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    ProjectileRef arrow = shots.get(use.player().uuid());
    if (target == null || arrow == null) {
      return Outcome.MISSED;
    }
    seek(use.player(), arrow, target);
    return Outcome.lasting(target, 20);
  }

  private void seek(PlayerRef player, ProjectileRef arrow, LivingRef target) {
    Vec3 launch = arrow.velocity();
    Flight flight = new Flight(arrow, target, HeartseekerGuidance.seekSpeed(arrow), arrow.location().position(),
        launch.lengthSquared() <= 1.0E-6 ? player.eyeLocation().direction() : launch.normalize(),
        System.currentTimeMillis());
    AdaptApi.scheduler().runEntity(arrow, () -> steer(flight), 1);
  }

  private void steer(Flight flight) {
    ProjectileRef arrow = flight.arrow();
    LivingRef target = flight.target();
    if (!arrow.isValid() || arrow.isDead() || arrow.isInBlock() || arrow.isOnGround()
        || System.currentTimeMillis() - flight.launchedAt() > getConfig().maxFlightMillis
        || !target.isValid() || target.isDead() || !target.world().uid().equals(arrow.world().uid())
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(target))) {
      return;
    }
    Vec3 position = arrow.location().position();
    Vec3 velocity = arrow.velocity();
    Vec3 aim = target.location().add(0D, target.height() * 0.6D, 0D).position();
    HeartseekerGuidance.Turn turn = HeartseekerGuidance.steer(arc(), velocity.lengthSquared() <= 1.0E-6
            ? flight.arcDirection() : velocity.normalize(), position, aim, flight.arcOrigin(), flight.arcDirection(),
        position.distance(flight.arcOrigin()), flight.arcActive());
    flight.arcActive = turn.arcActive();
    HeartseekerGuidance.fly(arrow, turn.direction(), flight.speed());
    HeartseekerGuidance.trail(this, arrow, AdaptParticles.SCENT);
    AdaptApi.scheduler().runEntity(arrow, () -> steer(flight), 1);
  }

  /**
   * Keeps the compass's kind marked: the nearest wild one within the glow range. A found quarry, or finding none, is
   * kept for a few pulses before the area is searched again.
   */
  private void mark(PlayerRef player) {
    int level = getActiveLevel(player);
    Id kind = level > 0 && usable() ? TrackersCompass.trackedKind(player) : null;
    Marked previous = marked.get(player.uuid());
    LivingRef before = previous == null ? null : previous.target();
    boolean kept = previous != null && kind != null && kind.equals(previous.kind()) && previous.pulsesLeft() > 0
        && (before == null || wild(player, before, glowRange(level)));
    LivingRef next = kept ? before : kind == null ? null : nearest(player, kind, glowRange(level));
    ViewerGlowPort glow = ViewerGlowPort.current();
    if (before != null && (next == null || !next.uuid().equals(before.uuid()))) {
      glow.unset(LAYER, before.uuid(), before.entityId(), player);
    }
    if (kind == null) {
      marked.remove(player.uuid());
      return;
    }
    if (next != null && (before == null || !next.uuid().equals(before.uuid()))) {
      glow.set(LAYER, next, player, GlowColor.GOLD);
    }
    marked.put(player.uuid(), new Marked(kind, next, kept ? previous.pulsesLeft() - 1 : getConfig().rescanPulses));
  }

  private @Nullable LivingRef nearest(PlayerRef player, Id kind, double glowRange) {
    WorldRef world = player.world();
    Loc from = player.location();
    double range = searchRange(from, glowRange);
    if (range <= 0D) {
      return null;
    }
    LivingRef best = null;
    double bestSquared = Double.MAX_VALUE;
    for (EntityRef entity : world.entitiesIn(Box.around(from.position(), range, Math.min(range, VERTICAL_REACH), range),
        (EntityRef candidate) -> kind.equals(candidate.type()))) {
      if (entity instanceof LivingRef living && wild(player, living, range)) {
        double squared = from.distanceSquared(living.location());
        if (squared < bestSquared) {
          best = living;
          bestSquared = squared;
        }
      }
    }
    return best;
  }

  /** On Folia, the widest part of {@code range} whose chunks this region owns, down to a floor; 0 when none is. */
  private double searchRange(Loc from, double range) {
    if (!AdaptApi.scheduler().isRegionized()) {
      return range;
    }
    double owned = range;
    while (owned > FOLIA_FLOOR && !AdaptApi.scheduler().ownsArea(from, owned, owned)) {
      owned /= 2D;
    }
    return AdaptApi.scheduler().ownsArea(from, owned, owned) ? owned : 0D;
  }

  /**
   * Alive, in reach and wild: no players, pets, named mobs or bosses. How a mob spawned does not matter, since the
   * glow and the lock pay nothing.
   */
  private boolean wild(PlayerRef player, LivingRef target, double range) {
    if (target instanceof PlayerRef || !target.isValid() || target.isDead()
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(target)) || target.tameOwner() != null
        || target.has(EntityTrait.BOSS) || (target.customName() != null && !target.customName().isBlank())) {
      return false;
    }
    Loc at = target.location();
    Loc from = player.location();
    return at.sameWorld(from) && Math.abs(at.y() - from.y()) <= VERTICAL_REACH && at.distanceSquared(from) <= range * range;
  }

  /** Within the lock range and the aim cone, with nothing else under the crosshair. */
  private boolean aimedAt(PlayerRef player, LivingRef target, double range) {
    Loc eye = player.eyeLocation();
    Vec3 toTarget = target.location().add(0D, target.height() * 0.6D, 0D).position().subtract(eye.position());
    double distance = toTarget.length();
    if (!target.isValid() || target.isDead() || !eye.sameWorld(target.location()) || distance > range || distance < 1.0E-3) {
      return false;
    }
    double cosine = toTarget.multiply(1D / distance).dot(eye.direction().normalize());
    if (cosine < Math.cos(Math.toRadians(getConfig().aimConeDegrees))) {
      return false;
    }
    LivingRef crosshair = HeartseekerGuidance.lockCandidate(player, range);
    return crosshair == null || crosshair.uuid().equals(target.uuid());
  }

  private HeartseekerGuidance.Arc arc() {
    return new HeartseekerGuidance.Arc(getConfig().initialArcDistance, getConfig().initialArcControlDistance,
        getConfig().lungeRadius, getConfig().turnDegreesPerTick, getConfig().lungeTurnDegreesPerTick);
  }

  double glowRange(int level) {
    return PairAbility.scaled(level, getMaxLevel(), getConfig().glowRangeAtFirstLevel, getConfig().glowRangeAtTopLevel);
  }

  double lockRange(int level) {
    return PairAbility.scaled(level, getMaxLevel(), getConfig().lockRangeAtFirstLevel, getConfig().lockRangeAtTopLevel);
  }

  private record Marked(Id kind, @Nullable LivingRef target, int pulsesLeft) {
  }

  private record Lock(LivingRef target, long until) {
  }

  /** The quarry one release seeks, so every arrow of a crossbow multishot follows it. */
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

    ProjectileRef arrow() {
      return arrow;
    }

    LivingRef target() {
      return target;
    }

    double speed() {
      return speed;
    }

    Vec3 arcOrigin() {
      return arcOrigin;
    }

    Vec3 arcDirection() {
      return arcDirection;
    }

    long launchedAt() {
      return launchedAt;
    }

    boolean arcActive() {
      return arcActive;
    }
  }

  @ConfigDescription("Your Tracker's Compass quarry glows for you far past the compass's reach, and a bow drawn at it locks on from far away.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "How far the quarry glows for you at level 1, in blocks.", impact = "Higher values reveal the quarry farther away but search a wider area.")
    double glowRangeAtFirstLevel = 96;
    @ConfigDoc(value = "How far the quarry glows for you at the top level, in blocks.", impact = "Higher values reveal the quarry farther away but search a wider area.")
    double glowRangeAtTopLevel = 128;
    @ConfigDoc(value = "Farthest a drawn bow locks on at level 1, in blocks.", impact = "Higher values lock from farther away.")
    double lockRangeAtFirstLevel = 40;
    @ConfigDoc(value = "Farthest a drawn bow locks on at the top level, in blocks.", impact = "Higher values lock from farther away.")
    double lockRangeAtTopLevel = 64;
    @ConfigDoc(value = "Widest angle between your aim and the quarry that still locks, in degrees.", impact = "Higher values forgive looser aim.")
    double aimConeDegrees = 12;
    @ConfigDoc(value = "Glow pulses a found quarry, or finding none, is kept before the area is searched again.", impact = "Higher values search less often.")
    int rescanPulses = 6;
    @ConfigDoc(value = "How long a lock waits for the shot, in milliseconds.", impact = "Higher values allow slower draws.")
    long lockMillis = 4000;
    @ConfigDoc(value = "Longest a called arrow steers, in milliseconds.", impact = "Higher values let arrows chase longer.")
    long maxFlightMillis = 6000;
    @ConfigDoc(value = "Distance the opening curve lasts, in blocks.", impact = "Higher values make a wider opening curve.")
    double initialArcDistance = 12;
    @ConfigDoc(value = "How far ahead the opening curve bends from, in blocks.", impact = "Higher values make the curve leave straighter.")
    double initialArcControlDistance = 8;
    @ConfigDoc(value = "Distance from the quarry where the arrow turns hardest, in blocks.", impact = "Higher values start the final turn earlier.")
    double lungeRadius = 2.5;
    @ConfigDoc(value = "Steering per tick in flight, in degrees.", impact = "Higher values let arrows turn tighter.")
    double turnDegreesPerTick = 10;
    @ConfigDoc(value = "Steering per tick near the quarry, in degrees.", impact = "Higher values make final turns sharper.")
    double lungeTurnDegreesPerTick = 18;
    @ConfigDoc(value = "Cooldown after a called shot, in milliseconds.", impact = "Higher values space called shots further apart.")
    long cooldownMillis = 0;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
  }
}
