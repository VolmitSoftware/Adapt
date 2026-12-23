package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Stasis Field's bubble: while it lasts, projectiles inside hang frozen and creatures inside are slowed and kept from
 * jumping; when it ends the projectiles fall or vanish. Enemies inside and the projectiles it held take the field
 * damage bonus of {@link ChronosFieldDamage}.
 */
public final class ChronosStasis {
  /** How many times its own time a bubble can be stretched to by {@link #extend}. */
  public static final int EXTEND_ROOM = 3;
  /** Where each live bubble's held look runs, keyed by bubble. */
  private static final Id LOOKS = Id.adapt("chronos/stasis_look");
  private static final int HARD_MAX_ACTIVE_BUBBLES = 256;
  private static final int HARD_MAX_BUBBLES_PER_OWNER = 2;
  private static final int HARD_MAX_FROZEN_PROJECTILES = 1_024;
  private static final int HARD_MAX_BUBBLE_QUEUE_CHECKS_PER_TICK = 256;
  private static final int HARD_MAX_BUBBLE_REGION_DISPATCHES_PER_TICK = 64;
  private static final int HARD_MAX_RESTORES_PER_TICK = 128;
  private static final int HARD_MAX_FROZEN_AUDITS_PER_TICK = 64;
  private static final int HARD_MAX_INSPECTIONS_PER_WINDOW = 1_024;
  private static final int HARD_MAX_ENTITY_HANDOFFS_PER_WINDOW = 512;
  private static final int HARD_MAX_OUTLINE_POINTS_PER_WINDOW = 512;
  private static final int HARD_MAX_FREEZE_FX_PER_WINDOW = 32;
  private static final int HARD_MAX_CAST_FX_PER_WINDOW = 16;
  private static final int HARD_MAX_EXPIRY_FX_PER_WINDOW = 32;
  private static final int HARD_MAX_INSPECTIONS_PER_BUBBLE = 64;
  private static final int HARD_MAX_INITIAL_HANDOFFS_PER_BUBBLE = 32;
  private static final long WORK_WINDOW_NANOS = 50_000_000L;
  private static final long MAX_BUBBLE_SCHEDULING_DELAY_MILLIS = 200L;
  private static final int HARD_MAX_PATH_BUBBLES = 16;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  private final Map<UUID, StasisBubble> bubbles = new ConcurrentHashMap<>();
  private final Map<UUID, FrozenProjectileState> frozenProjectiles = new ConcurrentHashMap<>();
  private final Map<UUID, Set<UUID>> frozenByBubble = new ConcurrentHashMap<>();
  private final ConcurrentLinkedQueue<UUID> restorationQueue = new ConcurrentLinkedQueue<>();
  private final ConcurrentLinkedQueue<UUID> frozenAuditQueue = new ConcurrentLinkedQueue<>();
  private final AtomicInteger queuedRestorations = new AtomicInteger();
  private final AtomicLong lifecycle = new AtomicLong(1L);
  private final AtomicBoolean acceptingCasts = new AtomicBoolean(true);
  private final StasisBubbleCoordinator coordinator = new StasisBubbleCoordinator(
      HARD_MAX_ACTIVE_BUBBLES,
      HARD_MAX_BUBBLES_PER_OWNER
  );
  private final StasisCapacityGate frozenCapacity = new StasisCapacityGate(HARD_MAX_FROZEN_PROJECTILES);
  private final StasisWindowBudget workBudget = new StasisWindowBudget(
      HARD_MAX_INSPECTIONS_PER_WINDOW,
      HARD_MAX_ENTITY_HANDOFFS_PER_WINDOW,
      HARD_MAX_OUTLINE_POINTS_PER_WINDOW,
      HARD_MAX_FREEZE_FX_PER_WINDOW,
      HARD_MAX_CAST_FX_PER_WINDOW,
      HARD_MAX_EXPIRY_FX_PER_WINDOW,
      WORK_WINDOW_NANOS
  );

  private final Adaptation<?> owner;
  private final StoppedTime style;
  private final Supplier<Tuning> tuning;

  /**
   * The field's behaviour, read on every pulse. Values are clamped to safe ranges. Players are never frozen; enemy
   * players inside get Slowness at {@code playerSlowAmplifier}, or nothing when it is negative.
   */
  public record Tuning(boolean removeProjectilesOnExpire, int slownessAmplifier, int jumpLockAmplifier,
                       int effectRefreshTicks, long pulseIntervalMillis, int outlineParticleCount,
                       long outlineRefreshMillis, double damageTakenBonus, double projectileDamageBonus,
                       int lingerTicks, int playerSlowAmplifier) {
  }

  public ChronosStasis(Adaptation<?> owner, Supplier<Tuning> tuning) {
    this(owner, StoppedTime.STASIS, tuning);
  }

  public ChronosStasis(Adaptation<?> owner, StoppedTime style, Supplier<Tuning> tuning) {
    this.style = style;
    this.owner = owner;
    this.tuning = tuning;
  }

  public boolean isAccepting() {
    return acceptingCasts.get();
  }

  /** Opens a bubble for {@code player}, or returns null at the bubble cap or once casting has stopped. */
  public StasisBubble open(PlayerRef player, Loc center, double radius, long now, long expiresAt) {
    UUID ownerId = player.uuid();
    UUID bubbleId = UUID.randomUUID();
    long generation = coordinator.reserve(ownerId, bubbleId);
    if (generation < 0L) {
      return null;
    }

    Tuning tuned = tuning.get();
    ChronosFieldDamage.Zone zone = ChronosFieldDamage.open(ownerId, center, radius, expiresAt,
        ChronosFieldDamage.Bonus.of(tuned.damageTakenBonus(), tuned.projectileDamageBonus(), tuned.lingerTicks()),
        this::isShieldedTarget);
    StasisBubble bubble = new StasisBubble(bubbleId, generation, ownerId, player, center, radius, expiresAt, now, 0L,
        lifecycle.get(), zone);
    bubbles.put(bubbleId, bubble);
    if (!coordinator.activate(bubbleId, generation)) {
      zone.end(now);
      bubbles.remove(bubbleId, bubble);
      coordinator.remove(bubbleId, generation);
      return null;
    }
    if (!acceptingCasts.get()) {
      retireBubble(bubble, false);
      return null;
    }
    openReal(bubble, now);
    return bubble;
  }

  /**
   * Opens a chain of bubbles along {@code path}, about one radius apart, that counts as one of the owner's bubbles
   * against the per-owner cap. Empty at the caps, for an empty path or once casting has stopped.
   */
  public List<StasisBubble> openPath(PlayerRef player, List<Loc> path, double radius, long now, long expiresAt) {
    List<Loc> centers = pathCenters(path, radius);
    if (centers.isEmpty()) {
      return List.of();
    }
    UUID ownerId = player.uuid();
    List<UUID> ids = new ArrayList<>(centers.size());
    for (int index = 0; index < centers.size(); index++) {
      ids.add(UUID.randomUUID());
    }
    long[] generations = coordinator.reserveGroup(ownerId, ids);
    if (generations == null) {
      return List.of();
    }
    Tuning tuned = tuning.get();
    List<StasisBubble> opened = new ArrayList<>(centers.size());
    boolean failed = false;
    for (int index = 0; index < centers.size(); index++) {
      Loc center = centers.get(index);
      ChronosFieldDamage.Zone zone = ChronosFieldDamage.open(ownerId, center, radius, expiresAt,
          ChronosFieldDamage.Bonus.of(tuned.damageTakenBonus(), tuned.projectileDamageBonus(), tuned.lingerTicks()),
          this::isShieldedTarget);
      StasisBubble bubble = new StasisBubble(ids.get(index), generations[index], ownerId, player, center, radius,
          expiresAt, now, 0L, lifecycle.get(), zone);
      bubbles.put(bubble.id, bubble);
      if (!coordinator.activate(bubble.id, bubble.generation)) {
        zone.end(now);
        bubbles.remove(bubble.id, bubble);
        coordinator.remove(bubble.id, bubble.generation);
        failed = true;
        continue;
      }
      opened.add(bubble);
    }
    if (failed || !acceptingCasts.get()) {
      for (StasisBubble bubble : opened) {
        retireBubble(bubble, false);
      }
      return List.of();
    }
    for (StasisBubble bubble : opened) {
      openReal(bubble, now);
    }
    return opened;
  }

  /** Points along {@code path} at most one radius apart, ends included, within the path bubble cap. */
  static List<Loc> pathCenters(List<Loc> path, double radius) {
    List<Loc> centers = new ArrayList<>();
    if (path == null || path.isEmpty() || !(radius > 0D)) {
      return centers;
    }
    centers.add(path.get(0));
    for (int index = 1; index < path.size() && centers.size() < HARD_MAX_PATH_BUBBLES; index++) {
      Loc from = path.get(index - 1);
      Loc to = path.get(index);
      if (!to.sameWorld(from)) {
        break;
      }
      double distance = Math.sqrt(from.distanceSquared(to));
      int steps = Math.max(1, (int) Math.ceil(distance / radius));
      Vec3 delta = to.position().subtract(from.position());
      for (int step = 1; step <= steps && centers.size() < HARD_MAX_PATH_BUBBLES; step++) {
        centers.add(from.withPosition(from.position().add(delta.multiply(step / (double) steps))));
      }
    }
    return centers;
  }

  /**
   * Where entities tick for real, the bubble is a field that gives everything inside it zero ticks: mobs stop
   * mid-step and projectiles hang with their momentum kept, resuming exactly as they were when they leave or it ends.
   */
  private void openReal(StasisBubble bubble, long now) {
    if (!FieldPort.current().available() || !TimePort.current().entitiesAvailable()) {
      return;
    }
    int ticks = (int) Math.max(1L, (bubble.expiresAt - now) / 50L);
    FieldSpec spec = FieldSpec.builder(AdaptIds.EntityStyles.STASIS, bubble.radius)
        .shape(FieldSpec.Shape.SPHERE, bubble.radius)
        .lifetimeTicks(ticks * EXTEND_ROOM)
        .owner(bubble.owner)
        .tickScale(0D)
        .onEnter((Field field, EntityRef entity) -> freezeReal(bubble, entity, false))
        .onLeave((Field field, EntityRef entity) -> leaveReal(bubble, entity))
        .args(FxArgs.builder().number("alpha", 0D).build())
        .build();
    bubble.real = FieldPort.current().open(bubble.center, spec).orElse(null);
    if (bubble.real != null) {
      bubble.look = AnchorPort.current().place(bubble.center, new AnchorSpec(LOOKS, bubble.id.toString(),
          new FxCue(style == StoppedTime.FROZEN ? ChronosCues.FROZEN_FIELD : ChronosCues.STASIS_BUBBLE,
              FxArgs.builder().number("radius", bubble.radius).build()),
          ticks * EXTEND_ROOM, false)).orElse(null);
    }
  }

  /**
   * Keeps {@code ownerId}'s live bubble centred on {@code center} up for {@code ticks} more: the real field and what it
   * holds run on without closing, so the dome never pops. The field already holds up to {@link #EXTEND_ROOM} times its
   * own time; past that the extension is cut. False when no such bubble is live.
   */
  public boolean extend(UUID ownerId, Loc center, int ticks) {
    for (StasisBubble bubble : bubbles.values()) {
      if (!bubble.ownerId.equals(ownerId) || !isBubbleCurrent(bubble) || !bubble.center.sameWorld(center)
          || bubble.center.distanceSquared(center) > 1.0E-4D) {
        continue;
      }
      long now = System.currentTimeMillis();
      if (now >= bubble.expiresAt) {
        return false;
      }
      long room = bubble.openedAt + (bubble.firstMillis * EXTEND_ROOM) - 50L;
      bubble.expiresAt = Math.min(room, bubble.expiresAt + Math.max(0, ticks) * 50L);
      bubble.zone.extendTo(bubble.expiresAt);
      Field field = bubble.real;
      if (field != null) {
        for (EntityRef entity : field.inside()) {
          AdaptApi.scheduler().runEntity(entity, () -> freezeReal(bubble, entity, true));
        }
      }
      return true;
    }
    return false;
  }

  private void freezeReal(StasisBubble bubble, EntityRef entity, boolean extended) {
    if (!isBubbleCurrent(bubble)) {
      return;
    }
    if (entity instanceof PlayerRef player) {
      if (!player.uuid().equals(bubble.ownerId) && !isShieldedTarget(bubble.ownerId, player)
          && owner.canPVP(bubble.owner, player.location())) {
        ChronosFieldDamage.enter(bubble.zone, player, System.currentTimeMillis());
        slowPlayer(player, (int) Math.max(1L, (bubble.expiresAt - System.currentTimeMillis()) / 50L));
      }
      return;
    }
    if (entity instanceof LivingRef living && (isShieldedTarget(bubble.ownerId, living)
        || !owner.canPVE(bubble.owner, living.location()))) {
      return;
    }
    if (entity instanceof LivingRef || entity instanceof ProjectileRef) {
      ChronosFieldDamage.enter(bubble.zone, entity, System.currentTimeMillis());
    }
    int remaining = (int) Math.max(1L, (bubble.expiresAt - System.currentTimeMillis()) / 50L);
    if (TimePort.current().scale(entity, 0D, remaining) && entity instanceof ProjectileRef) {
      if (!extended && workBudget.tryFreezeFx()) {
        ChronosStasisField.freezeFx(owner, entity.location(), bubble.owner, style);
      }
      AdaptApi.players().find(bubble.ownerId).ifPresent((PlayerProfile profile) -> AdaptApi.scheduler()
          .runEntity(profile.player(), () -> profile.addStat("chronos.stasis-field.projectiles-frozen", 1D)));
    }
  }

  private void leaveReal(StasisBubble bubble, EntityRef entity) {
    ChronosFieldDamage.leave(bubble.zone, entity, System.currentTimeMillis());
    if (entity instanceof PlayerRef player) {
      unslowPlayer(player);
      return;
    }
    TimePort.current().clear(entity);
  }

  private void closeReal(StasisBubble bubble) {
    Anchor look = bubble.look;
    if (look != null) {
      bubble.look = null;
      look.remove();
    }
    Field field = bubble.real;
    if (field == null) {
      return;
    }
    bubble.real = null;
    boolean remove = tuning.get().removeProjectilesOnExpire();
    for (EntityRef entity : field.inside()) {
      AdaptApi.scheduler().runEntity(entity, () -> {
        leaveReal(bubble, entity);
        if (remove && entity instanceof ProjectileRef && entity.isValid()) {
          entity.remove();
        }
      });
    }
    field.close();
  }

  public void retire(StasisBubble bubble) {
    retireBubble(bubble, false);
  }

  /** As {@link #extend} for the live bubble {@code ownerId} cast that holds {@code location}. */
  public boolean extendHolding(UUID ownerId, Loc location, int ticks) {
    for (StasisBubble bubble : bubbles.values()) {
      if (bubble.ownerId.equals(ownerId) && isBubbleCurrent(bubble) && System.currentTimeMillis() < bubble.expiresAt
          && insideBubble(bubble, location)) {
        return extend(ownerId, bubble.center, ticks);
      }
    }
    return false;
  }

  /** When the live bubble {@code ownerId} cast that holds {@code location} ends; 0 when none holds it. */
  public long holdingUntil(UUID ownerId, Loc location) {
    long now = System.currentTimeMillis();
    for (StasisBubble bubble : bubbles.values()) {
      if (bubble.ownerId.equals(ownerId) && isBubbleCurrent(bubble) && now < bubble.expiresAt
          && insideBubble(bubble, location)) {
        return bubble.expiresAt;
      }
    }
    return 0L;
  }

  /** Whether {@code location} sits inside a live bubble that {@code ownerId} cast. */
  public boolean insideOwnBubble(UUID ownerId, Loc location) {
    for (StasisBubble bubble : bubbles.values()) {
      if (bubble.ownerId.equals(ownerId) && isBubbleCurrent(bubble) && System.currentTimeMillis() < bubble.expiresAt
          && insideBubble(bubble, location)) {
        return true;
      }
    }
    return false;
  }

  /**
   * The cast cue of a fresh bubble and, where no client draws the bubble, its display rig, within the cast effect
   * budget.
   */
  public void castFx(StasisBubble bubble) {
    if (workBudget.tryCastFx()) {
      double radius = bubble.radius;
      Loc center = bubble.center;
      ChronosStasisField.castFx(owner, center, radius, style);
      if (bubble.real == null && !Declarations.registered() && bubble.dome == null) {
        int lifetime = (int) ((bubble.firstMillis * EXTEND_ROOM) / 50L) + 40;
        bubble.dome = StoppedTimeRig.open(owner, center, radius, lifetime, style);
      }
    }
  }

  public Loc center(StasisBubble bubble) {
    return bubble.center;
  }

  public void quit(PlayerRef player) {
    for (StasisBubbleCoordinator.Lease lease : coordinator.removeOwner(player.uuid())) {
      StasisBubble bubble = bubbles.remove(lease.bubbleId());
      if (bubble != null && bubble.generation == lease.generation()) {
        bubble.zone.end(System.currentTimeMillis());
        closeDome(bubble, false);
        closeReal(bubble);
        releaseBubbleProjectiles(bubble);
      }
    }
  }

  public void forgetProjectile(UUID projectileId) {
    forgetFrozenProjectile(projectileId);
  }

  public void tick() {
    processRestorationQueue();
    auditFrozenProjectiles();
    processBubbles(System.currentTimeMillis());
  }

  public void shutdown() {
    acceptingCasts.set(false);
    lifecycle.incrementAndGet();
    coordinator.clear();
    long now = System.currentTimeMillis();
    for (StasisBubble bubble : bubbles.values()) {
      bubble.zone.end(now);
      closeDome(bubble, false);
      closeReal(bubble);
    }
    bubbles.clear();
    restorationQueue.clear();
    frozenAuditQueue.clear();
    queuedRestorations.set(0);

    List<FrozenProjectileState> frozen = new ArrayList<>(frozenProjectiles.values());
    frozenProjectiles.clear();
    frozenByBubble.clear();
    frozenCapacity.reset();
    boolean remove = tuning.get().removeProjectilesOnExpire();
    for (FrozenProjectileState state : frozen) {
      // Disable cancels scheduled work before the final save, so owned projectiles are restored here and now.
      if (AdaptApi.scheduler().owns(state.projectile)) {
        restoreProjectileValuesOwned(state, remove);
      } else {
        AdaptApi.scheduler().runEntity(state.projectile, () -> restoreProjectileValuesOwned(state, remove));
      }
    }
  }

  private void processBubbles(long now) {
    List<StasisBubbleCoordinator.Lease> leases = coordinator.take(
        HARD_MAX_BUBBLE_QUEUE_CHECKS_PER_TICK
    );
    int dispatched = 0;
    for (StasisBubbleCoordinator.Lease lease : leases) {
      StasisBubble bubble = bubbles.get(lease.bubbleId());
      if (bubble == null || bubble.generation != lease.generation()) {
        coordinator.remove(lease.bubbleId(), lease.generation());
        continue;
      }
      if (now >= bubble.expiresAt) {
        retireBubble(bubble, true);
        continue;
      }
      if (dispatched >= HARD_MAX_BUBBLE_REGION_DISPATCHES_PER_TICK
          || !bubble.pulsePending.compareAndSet(false, true)) {
        continue;
      }

      boolean scheduled = AdaptApi.scheduler().runAt(bubble.center, () -> pulseBubbleRegionOwned(bubble));
      if (scheduled) {
        dispatched++;
      } else {
        bubble.pulsePending.set(false);
      }
    }
  }

  private void pulseBubbleRegionOwned(StasisBubble bubble) {
    try {
      long now = System.currentTimeMillis();
      if (!isBubbleCurrent(bubble)) {
        return;
      }
      if (now >= bubble.expiresAt) {
        retireBubble(bubble, true);
        return;
      }

      // A shot crosses the field within a few ticks, so shots are looked for on every one; the rest waits for the pulse.
      boolean pulse = now >= bubble.nextPulseAt;
      if (pulse) {
        bubble.nextPulseAt = now + getPulseIntervalMillis();
      }
      if (bubble.real != null) {
        return;
      }
      collectBubbleCandidatesRegionOwned(bubble, pulse);
      if (pulse && now >= bubble.nextVisualAt) {
        spawnOutlineRegionOwned(bubble, now);
        bubble.nextVisualAt = now + getOutlineRefreshMillis();
      }
    } finally {
      bubble.pulsePending.set(false);
    }
  }

  private void collectBubbleCandidatesRegionOwned(StasisBubble bubble, boolean living) {
    Loc center = bubble.center;
    double radius = bubble.radius;
    if (!isAreaLoaded(center, radius)) {
      return;
    }

    WorldRef world = center.world();
    int inspected = 0;
    int handoffs = 0;
    for (EntityRef entity : world.entitiesIn(
        Box.around(center.position(), radius, radius, radius),
        candidate -> candidate instanceof ProjectileRef
            || (living && candidate instanceof LivingRef && !candidate.uuid().equals(bubble.ownerId)))) {
      if (inspected >= HARD_MAX_INSPECTIONS_PER_BUBBLE
          || handoffs >= HARD_MAX_INITIAL_HANDOFFS_PER_BUBBLE
          || !workBudget.tryInspection()) {
        break;
      }
      inspected++;
      if (!workBudget.tryEntityHandoff()) {
        break;
      }
      if (AdaptApi.scheduler().runEntity(entity, () -> inspectCandidateOwned(bubble, entity))) {
        handoffs++;
      }
    }
  }

  private void inspectCandidateOwned(StasisBubble bubble, EntityRef entity) {
    if (!isBubbleCurrent(bubble) || !entity.isValid() || entity.isDead()) {
      return;
    }
    Loc location = entity.location();
    if (!insideBubble(bubble, location)) {
      return;
    }

    if (entity instanceof ProjectileRef projectile) {
      freezeProjectileOwned(bubble, projectile);
      return;
    }
    if (!(entity instanceof LivingRef living) || living.uuid().equals(bubble.ownerId)
        || isShieldedTarget(bubble.ownerId, living)) {
      return;
    }

    LivingTargetSnapshot snapshot = new LivingTargetSnapshot(living, location);
    if (!workBudget.tryEntityHandoff()) {
      return;
    }
    AdaptApi.scheduler().runEntity(bubble.owner, () -> validateLivingTargetOwnerOwned(bubble, snapshot));
  }

  private void validateLivingTargetOwnerOwned(StasisBubble bubble, LivingTargetSnapshot target) {
    if (!isBubbleCurrent(bubble) || !bubble.owner.isOnline()
        || !(target.entity instanceof PlayerRef ? owner.canPVP(bubble.owner, target.location)
        : owner.canPVE(bubble.owner, target.location))) {
      return;
    }
    if (!workBudget.tryEntityHandoff()) {
      return;
    }
    AdaptApi.scheduler().runEntity(target.entity, () -> applyLivingStasisOwned(bubble, target.entity));
  }

  private void applyLivingStasisOwned(StasisBubble bubble, LivingRef living) {
    if (!isBubbleCurrent(bubble) || !living.isValid() || living.isDead()
        || !insideBubble(bubble, living.location())
        || isShieldedTarget(bubble.ownerId, living)) {
      return;
    }

    ChronosFieldDamage.seen(bubble.zone, living, System.currentTimeMillis());
    if (living instanceof PlayerRef player) {
      slowPlayer(player, getEffectRefreshTicks());
      return;
    }
    int refreshTicks = getEffectRefreshTicks();
    if (refreshTicks <= 0) {
      return;
    }
    ChronosStasisField.applyStasis(owner, living, getSlownessAmplifier(), getJumpLockAmplifier(), refreshTicks);
  }

  private void freezeProjectileOwned(StasisBubble bubble, ProjectileRef projectile) {
    UUID projectileId = projectile.uuid();
    FrozenProjectileState current = frozenProjectiles.get(projectileId);
    if (current != null) {
      if (current.bubbleId.equals(bubble.id) && !current.restorationQueued.get()) {
        TemporalFreezeRegistry.hold(projectile);
      }
      return;
    }
    if (!frozenCapacity.tryAcquire()) {
      return;
    }

    TemporalFreezeRegistry.Lease lease = TemporalFreezeRegistry.acquire(projectile);
    FrozenProjectileState state = new FrozenProjectileState(
        projectileId,
        projectile,
        bubble.id,
        bubble.generation,
        lease
    );
    FrozenProjectileState existing = frozenProjectiles.putIfAbsent(projectileId, state);
    if (existing != null) {
      TemporalFreezeRegistry.release(projectile, lease, null);
      frozenCapacity.release();
      return;
    }

    frozenByBubble.computeIfAbsent(bubble.id, ignored -> ConcurrentHashMap.newKeySet()).add(projectileId);
    ChronosFieldDamage.seen(bubble.zone, projectile, System.currentTimeMillis());
    frozenAuditQueue.add(projectileId);
    projectile.setGravity(false);
    TemporalFreezeRegistry.stamp(projectile, lease);
    projectile.setVelocity(Vec3.ZERO);
    TemporalFreezeRegistry.settle(projectile);
    AdaptApi.players().find(bubble.ownerId).ifPresent((PlayerProfile profile) -> AdaptApi.scheduler()
        .runEntity(profile.player(), () -> profile.addStat("chronos.stasis-field.projectiles-frozen", 1D)));
    if (workBudget.tryFreezeFx()) {
      ChronosStasisField.freezeFx(owner, projectile.location(), bubble.owner, style);
    }
    if (!isBubbleCurrent(bubble)) {
      restoreOrphanedProjectileOwned(state);
    }
  }

  private boolean isShieldedTarget(UUID ownerId, EntityRef target) {
    return owner.isProtectedFriendlyOwned(ownerId, target)
        || Minions.isMinion(target);
  }

  private void retireBubble(StasisBubble bubble, boolean showFx) {
    if (!coordinator.remove(bubble.id, bubble.generation)) {
      return;
    }
    bubble.zone.end(System.currentTimeMillis());
    bubbles.remove(bubble.id, bubble);
    closeDome(bubble, showFx);
    closeReal(bubble);
    releaseBubbleProjectiles(bubble);
    if (showFx) {
      emitExpiry(bubble);
    }
  }

  /** Releases the suspended pieces, or removes it at once. */
  private void closeDome(StasisBubble bubble, boolean shrink) {
    StoppedTimeRig dome = bubble.dome;
    if (dome == null) {
      return;
    }
    bubble.dome = null;
    if (!shrink || !AdaptApi.scheduler().runAt(bubble.center, dome::release)) {
      dome.close();
    }
  }

  private void releaseBubbleProjectiles(StasisBubble bubble) {
    Set<UUID> projectileIds = frozenByBubble.remove(bubble.id);
    if (projectileIds == null) {
      return;
    }
    for (UUID projectileId : projectileIds) {
      FrozenProjectileState state = frozenProjectiles.get(projectileId);
      if (state != null && state.bubbleId.equals(bubble.id)
          && state.bubbleGeneration == bubble.generation) {
        queueRestoration(state);
      }
    }
  }

  private void queueRestoration(FrozenProjectileState state) {
    if (!state.restorationQueued.compareAndSet(false, true)) {
      return;
    }
    if (queuedRestorations.incrementAndGet() > HARD_MAX_FROZEN_PROJECTILES) {
      queuedRestorations.decrementAndGet();
      state.restorationQueued.set(false);
      return;
    }
    restorationQueue.add(state.projectileId);
  }

  private void processRestorationQueue() {
    for (int index = 0; index < HARD_MAX_RESTORES_PER_TICK; index++) {
      UUID projectileId = restorationQueue.poll();
      if (projectileId == null) {
        return;
      }
      queuedRestorations.decrementAndGet();
      FrozenProjectileState state = frozenProjectiles.get(projectileId);
      if (state == null) {
        continue;
      }
      boolean scheduled = AdaptApi.scheduler().runEntity(state.projectile, () -> restoreProjectileOwned(state));
      if (!scheduled) {
        state.restorationQueued.set(false);
        queueRestoration(state);
      }
    }
  }

  private void restoreProjectileOwned(FrozenProjectileState state) {
    if (!frozenProjectiles.remove(state.projectileId, state)) {
      return;
    }
    removeFrozenIndex(state);
    frozenCapacity.release();
    restoreProjectileValuesOwned(state, tuning.get().removeProjectilesOnExpire());
  }

  private void restoreOrphanedProjectileOwned(FrozenProjectileState state) {
    if (frozenProjectiles.remove(state.projectileId, state)) {
      removeFrozenIndex(state);
      frozenCapacity.release();
    }
    restoreProjectileValuesOwned(state, tuning.get().removeProjectilesOnExpire());
  }

  private void restoreProjectileValuesOwned(FrozenProjectileState state, boolean remove) {
    ProjectileRef projectile = state.projectile;
    if (!projectile.isValid() || projectile.isDead()) {
      TemporalFreezeRegistry.forget(projectile.uuid());
      return;
    }
    if (remove) {
      TemporalFreezeRegistry.forget(projectile.uuid());
      projectile.remove();
      return;
    }
    TemporalFreezeRegistry.release(projectile, state.lease, null);
  }

  private void forgetFrozenProjectile(UUID projectileId) {
    TemporalFreezeRegistry.forget(projectileId);
    FrozenProjectileState state = frozenProjectiles.remove(projectileId);
    if (state == null) {
      return;
    }
    removeFrozenIndex(state);
    frozenCapacity.release();
  }

  private void removeFrozenIndex(FrozenProjectileState state) {
    Set<UUID> projectileIds = frozenByBubble.get(state.bubbleId);
    if (projectileIds == null) {
      return;
    }
    projectileIds.remove(state.projectileId);
    if (projectileIds.isEmpty()) {
      frozenByBubble.remove(state.bubbleId, projectileIds);
    }
  }

  private void auditFrozenProjectiles() {
    for (int index = 0; index < HARD_MAX_FROZEN_AUDITS_PER_TICK; index++) {
      UUID projectileId = frozenAuditQueue.poll();
      if (projectileId == null) {
        return;
      }
      FrozenProjectileState state = frozenProjectiles.get(projectileId);
      if (state == null) {
        continue;
      }
      if (coordinator.isCurrent(state.bubbleId, state.bubbleGeneration)
          && !state.restorationQueued.get()) {
        frozenAuditQueue.add(projectileId);
      } else {
        queueRestoration(state);
      }
    }
  }

  private boolean isBubbleCurrent(StasisBubble bubble) {
    return lifecycle.get() == bubble.lifecycleToken
        && bubbles.get(bubble.id) == bubble
        && coordinator.isCurrent(bubble.id, bubble.generation);
  }

  private boolean insideBubble(StasisBubble bubble, Loc location) {
    return location.sameWorld(bubble.center)
        && location.distanceSquared(bubble.center) <= bubble.radiusSquared;
  }

  private boolean isAreaLoaded(Loc center, double radius) {
    WorldRef world = center.world();
    int minChunkX = ((int) Math.floor(center.x() - radius)) >> 4;
    int maxChunkX = ((int) Math.floor(center.x() + radius)) >> 4;
    int minChunkZ = ((int) Math.floor(center.z() - radius)) >> 4;
    int maxChunkZ = ((int) Math.floor(center.z() + radius)) >> 4;
    for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
      for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
        if (!world.isChunkLoaded(chunkX, chunkZ)) {
          return false;
        }
      }
    }
    return true;
  }

  private void spawnOutlineRegionOwned(StasisBubble bubble, long now) {
    if (bubble.real != null) {
      return;
    }
    ChronosStasisField.outlineFx(owner, bubble.center, bubble.radius, getOutlineParticleCount(), now,
        workBudget::tryOutlinePoint, bubble.dome != null, style);
  }

  private void emitExpiry(StasisBubble bubble) {
    if (!workBudget.tryExpiryFx()) {
      return;
    }
    Loc center = bubble.center;
    AdaptApi.scheduler().runAt(center, () -> ChronosStasisField.expiryFx(owner, center, bubble.radius, style));
  }

  private void slowPlayer(PlayerRef player, int ticks) {
    int amplifier = getPlayerSlowAmplifier();
    if (amplifier >= 0) {
      player.addEffect(EffectInstance.of(SLOWNESS, Math.max(1, ticks), amplifier).withAmbient(true));
    }
  }

  private void unslowPlayer(PlayerRef player) {
    int amplifier = getPlayerSlowAmplifier();
    EffectInstance current = player.effect(SLOWNESS);
    if (amplifier >= 0 && current != null && current.amplifier() == amplifier && current.ambient()) {
      player.removeEffect(SLOWNESS);
    }
  }

  private int getPlayerSlowAmplifier() {
    return clamp(tuning.get().playerSlowAmplifier(), -1, 4);
  }

  private int getSlownessAmplifier() {
    return clamp(tuning.get().slownessAmplifier(), 0, 10);
  }

  private int getJumpLockAmplifier() {
    return clamp(tuning.get().jumpLockAmplifier(), -10, 10);
  }

  private int getEffectRefreshTicks() {
    long maximumGap = getPulseIntervalMillis() + MAX_BUBBLE_SCHEDULING_DELAY_MILLIS;
    int bufferedMinimum = (int) Math.ceil(maximumGap / 50D) + 4;
    return Math.max(bufferedMinimum, clamp(tuning.get().effectRefreshTicks(), 5, 100));
  }

  private long getPulseIntervalMillis() {
    return clamp(tuning.get().pulseIntervalMillis(), 200L, 500L);
  }

  private int getOutlineParticleCount() {
    return clamp(tuning.get().outlineParticleCount(), 4, 24);
  }

  private long getOutlineRefreshMillis() {
    return clamp(tuning.get().outlineRefreshMillis(), 100L, 2_000L);
  }

  private int clamp(int value, int minimum, int maximum) {
    return Math.max(minimum, Math.min(maximum, value));
  }

  private long clamp(long value, long minimum, long maximum) {
    return Math.max(minimum, Math.min(maximum, value));
  }

  private double clamp(double value, double minimum, double maximum) {
    return Math.max(minimum, Math.min(maximum, value));
  }

  /** One deployed bubble; hand it back to {@link #retire} or {@link #castFx}. */
  public static final class StasisBubble {
    private final UUID id;
    private final long generation;
    private final UUID ownerId;
    private final PlayerRef owner;
    private final Loc center;
    private final double radius;
    private final double radiusSquared;
    private volatile long expiresAt;
    private final long openedAt;
    private final long firstMillis;
    private final long lifecycleToken;
    private final AtomicBoolean pulsePending = new AtomicBoolean();
    private volatile long nextPulseAt;
    private volatile long nextVisualAt;
    private volatile Field real;
    private volatile Anchor look;
    private volatile StoppedTimeRig dome;
    private final ChronosFieldDamage.Zone zone;

    private StasisBubble(UUID id, long generation, UUID ownerId, PlayerRef owner,
                         Loc center, double radius, long expiresAt,
                         long nextPulseAt, long nextVisualAt, long lifecycleToken, ChronosFieldDamage.Zone zone) {
      this.id = id;
      this.generation = generation;
      this.ownerId = ownerId;
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.radiusSquared = radius * radius;
      this.expiresAt = expiresAt;
      this.openedAt = nextPulseAt;
      this.firstMillis = Math.max(50L, expiresAt - nextPulseAt);
      this.nextPulseAt = nextPulseAt;
      this.nextVisualAt = nextVisualAt;
      this.lifecycleToken = lifecycleToken;
      this.zone = zone;
    }
  }

  private static final class FrozenProjectileState {
    private final UUID projectileId;
    private final ProjectileRef projectile;
    private final UUID bubbleId;
    private final long bubbleGeneration;
    private final TemporalFreezeRegistry.Lease lease;
    private final AtomicBoolean restorationQueued = new AtomicBoolean();

    private FrozenProjectileState(UUID projectileId, ProjectileRef projectile, UUID bubbleId,
                                  long bubbleGeneration, TemporalFreezeRegistry.Lease lease) {
      this.projectileId = projectileId;
      this.projectile = projectile;
      this.bubbleId = bubbleId;
      this.bubbleGeneration = bubbleGeneration;
      this.lease = lease;
    }
  }

  private record LivingTargetSnapshot(LivingRef entity, Loc location) {
  }
}
