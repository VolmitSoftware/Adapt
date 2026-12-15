package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldEnd;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;

/**
 * The grab and hurl shared by Grapple and Seismic Throw. Where the player's client reports bindings, pressing the
 * grapple key grabs the creature in reach, it stays held while the key is down, and letting go of the key hurls it
 * where the player looks. Elsewhere a sneaking bare-hand hit grabs the target, and the next hit, or letting go of
 * sneak, hurls it.
 */
public final class UnarmedGrab {
  private static final Vec3 HAND_OFFSET = new Vec3(0.0D, 1.1D, 0.9D);
  private static final double HOLDER_SLOW = 0.3D;
  private static final double GRAB_REACH = 3.5D;
  private final Adaptation<?> owner;
  public final Map<UUID, Grab> grabs;
  private final Map<UUID, Long> pendingHurls;
  private final Cooldowns cooldown;
  public final LongSupplier grabTimeoutMillis;
  private final IntFunction<Throw> throwAtLevel;
  private final Hurled onHurled;
  private final Consumer<HoldImpact> onImpact;
  private final Map<UUID, UUID> separating = new ConcurrentHashMap<>();
  private final Map<UUID, Grab> carried = new ConcurrentHashMap<>();
  private final Map<UUID, Hold> holds = new ConcurrentHashMap<>();
  private Subscription grabKey = Subscription.NONE;

  public UnarmedGrab(Adaptation<?> owner, Map<UUID, Grab> grabs, Map<UUID, Long> pendingHurls, Cooldowns cooldown,
                     LongSupplier grabTimeoutMillis, IntFunction<Throw> throwAtLevel, Hurled onHurled) {
    this(owner, grabs, pendingHurls, cooldown, grabTimeoutMillis, throwAtLevel, onHurled,
        (HoldImpact impact) -> {
        });
  }

  /** As the plain constructor; {@code onImpact} hears where a really held and thrown creature struck. */
  public UnarmedGrab(Adaptation<?> owner, Map<UUID, Grab> grabs, Map<UUID, Long> pendingHurls, Cooldowns cooldown,
                     LongSupplier grabTimeoutMillis, IntFunction<Throw> throwAtLevel, Hurled onHurled,
                     Consumer<HoldImpact> onImpact) {
    this.onImpact = onImpact;
    this.owner = owner;
    this.grabs = grabs;
    this.pendingHurls = pendingHurls;
    this.cooldown = cooldown;
    this.grabTimeoutMillis = grabTimeoutMillis;
    this.throwAtLevel = throwAtLevel;
    this.onHurled = onHurled;
  }

  /** How hard and how far one level throws, what a throw costs, and the heaviest creature it can hold. */
  public record Throw(double force, double upwardBoost, double maxRange, long cooldownMillis, double exhaustion,
                      double maxMass) {
  }

  @FunctionalInterface
  public interface Hurled {
    /** Runs on the player's thread after the target was thrown. */
    void hurled(PlayerRef player, LivingRef target);
  }

  /** A carried mob cannot knock its carrier away. Other attackers and player escape mechanics are unaffected. */
  public void guardCarrier(EntityDamageByEntityEvent event) {
    if (event.cause() != DamageCause.ENTITY_ATTACK || !(event.entity() instanceof PlayerRef holder)
        || event.damager() instanceof PlayerRef) {
      return;
    }
    Grab state = grabs.get(holder.uuid());
    UUID attacker = event.damager().uuid();
    if ((state != null && state.target.uuid().equals(attacker)) || attacker.equals(separating.get(holder.uuid()))) {
      event.setCancelled(true);
    }
  }

  /** True when the grab or throw consumed this bare-hand hit. */
  public boolean strike(PlayerRef p, EntityRef target, int level) {
    if (!BindingRoute.vanilla(p, UnarmedDeclarations.GRAPPLE)) {
      return false;
    }
    if (HoldPort.current().available()) {
      Hold current = holds.get(p.uuid());
      if (current != null && current.active()) {
        throwHeld(p, current, level);
        return true;
      }
      return p.isSneaking() && grabHeld(p, target, level);
    }
    long now = System.currentTimeMillis();
    Grab state = releaseLoose(p.uuid());
    if (state != null && now - state.grabbedAtMillis <= grabTimeoutMillis.getAsLong()) {
      hurl(p, state.target, level);
      return true;
    }
    return p.isSneaking() && grabLoose(p, target, level, now);
  }

  private boolean grabLoose(PlayerRef p, EntityRef target, int level, long now) {
    Throw tuning = throwAtLevel.apply(level);
    if (!cooldown.isReady(p.uuid(), tuning.cooldownMillis()) || !(target instanceof LivingRef victim)
        || victim.has(EntityTrait.BOSS) || !owner.preference(p, UnarmedPreferences.TARGETS).accepts(victim)
        || !AdaptApi.scheduler().owns(victim) || victim.vehicle() != null || !victim.passengers().isEmpty()) {
      return false;
    }

    Grab state = new Grab(victim, now);
    if (carried.putIfAbsent(victim.uuid(), state) != null) {
      return false;
    }
    UUID id = p.uuid();
    grabs.put(id, state);
    long duration = grabTimeoutMillis.getAsLong();
    state.task = AdaptApi.scheduler().repeatEntity(p, () -> {
      if (grabs.get(id) != state || System.currentTimeMillis() - now > duration
          || !carry(p, victim, tuning.maxRange())) {
        dropLoose(id, state);
      }
    }, 1L, 1L, () -> dropLoose(id, state));
    if (state.task.isCancelled()) {
      dropLoose(id, state);
      return false;
    }
    state.pose = Fx.attachForClients(owner, p, FxCue.of(UnarmedDeclarations.cue("carry")), FxKind.FUNCTIONAL, p);
    HudStatus.duration(id, owner, now, duration);
    UnarmedGrapple.grabFx(owner, p, victim);
    Wrestler.grabbed(owner, p, victim, duration);
    return true;
  }

  /** Pull towards the hands using vanilla collision. Never teleport through a wall or change AI or gravity. */
  private boolean carry(PlayerRef holder, LivingRef target, double range) {
    if (!holder.isOnline() || holder.isDead() || !AdaptApi.scheduler().owns(target) || !target.isValid()
        || target.isDead() || target.vehicle() != null || !target.passengers().isEmpty()) {
      return false;
    }
    Loc feet = holder.location();
    Loc from = target.location();
    if (!feet.sameWorld(from) || feet.distanceSquared(from) > range * range || !owner.canDamageTarget(holder, target)) {
      return false;
    }
    double reach = (holder.width() + target.width()) * 0.5D + 0.18D;
    double lift = Math.max(0.22D, holder.height() * 0.68D - target.height() * 0.36D);
    Vec3 hand = feet.position().add(Vec3.fromRotation(feet.yaw(), 0).multiply(reach)).add(0, lift, 0);
    Vec3 pull = hand.subtract(from.position());
    target.setVelocity(pull.multiply(0.72D / Math.max(1D, pull.length())));
    return true;
  }

  private Grab releaseLoose(UUID id) {
    Grab state = grabs.get(id);
    if (state != null) {
      dropLoose(id, state);
    }
    return state;
  }

  private void dropLoose(UUID id, Grab state) {
    if (state.task != null) {
      state.task.cancel();
    }
    state.pose.end();
    carried.remove(state.target.uuid(), state);
    if (grabs.remove(id, state)) {
      HudStatus.clear(id, owner, HudGlyph.DURATION);
    }
  }

  /**
   * The player let go of sneak: hurls a held target unless the player releases on the next hit only, or holds the
   * grapple key instead.
   */
  public void unsneak(PlayerRef p) {
    if (!BindingRoute.vanilla(p, UnarmedDeclarations.GRAPPLE)) {
      return;
    }
    if (HoldPort.current().available()) {
      releaseHeld(p);
      return;
    }
    if (owner.preference(p, UnarmedPreferences.RELEASE) == UnarmedPreferences.Release.NEXT_HIT) {
      return;
    }

    Grab state = releaseLoose(p.uuid());
    if (state == null) {
      return;
    }
    long now = System.currentTimeMillis();
    if (now - state.grabbedAtMillis > grabTimeoutMillis.getAsLong()) {
      return;
    }

    int level = owner.getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    hurl(p, state.target, level);
  }

  public void forget(PlayerRef p) {
    Hold hold = holds.remove(p.uuid());
    if (hold != null && hold.active()) {
      hold.drop();
    }
    releaseLoose(p.uuid());
  }

  private void hurl(PlayerRef p, LivingRef target, int level) {
    UUID playerId = p.uuid();
    long now = System.currentTimeMillis();
    if (pendingHurls.getOrDefault(playerId, 0L) > now) {
      return;
    }
    pendingHurls.put(playerId, now + 1000L);

    Throw tuning = throwAtLevel.apply(level);
    Loc playerLocation = p.location();
    Vec3 velocity = playerLocation.direction().normalize().multiply(tuning.force()).withY(tuning.upwardBoost());
    HurlRequest request = new HurlRequest(p, target, playerLocation, velocity, tuning.maxRange() * tuning.maxRange(), playerId);
    boolean scheduled = AdaptApi.scheduler().runEntity(target, () -> prepareHurlTargetOwned(request));
    if (!scheduled) {
      pendingHurls.remove(playerId);
    }
  }

  private void prepareHurlTargetOwned(HurlRequest request) {
    if (!isHurlTargetValid(request)) {
      pendingHurls.remove(request.playerId());
      return;
    }

    if (!(request.target() instanceof PlayerRef)) {
      applyHurlTargetOwned(request);
      return;
    }

    Loc targetLocation = request.target().location();
    if (!AdaptApi.scheduler().runEntity(request.player(), () -> authorizePlayerHurlOwnerOwned(request, targetLocation))) {
      pendingHurls.remove(request.playerId());
    }
  }

  private void authorizePlayerHurlOwnerOwned(HurlRequest request, Loc targetLocation) {
    if (!request.player().isOnline() || !owner.canPVP(request.player(), targetLocation)) {
      pendingHurls.remove(request.playerId());
      return;
    }

    if (!AdaptApi.scheduler().runEntity(request.target(), () -> applyHurlTargetOwned(request))) {
      pendingHurls.remove(request.playerId());
    }
  }

  private void applyHurlTargetOwned(HurlRequest request) {
    if (!isHurlTargetValid(request)) {
      pendingHurls.remove(request.playerId());
      return;
    }

    // Network input can arrive before the scheduler tick. Cover the first two physics steps
    // so the mob cannot connect a queued melee hit while its box still overlaps the holder.
    UUID targetId = request.target().uuid();
    separating.put(request.playerId(), targetId);
    Runnable clear = () -> separating.remove(request.playerId(), targetId);
    if (!AdaptApi.scheduler().runEntity(request.target(), clear, 3L, clear)) {
      clear.run();
    }
    request.target().setVelocity(request.velocity());
    UnarmedGrapple.hurlFx(owner, request.player(), request.target(), request.velocity());
    if (!AdaptApi.scheduler().runEntity(request.player(), () -> completeHurl(request.player(), request.target()))) {
      pendingHurls.remove(request.playerId());
    }
  }

  private boolean isHurlTargetValid(HurlRequest request) {
    if (!request.target().isValid() || request.target().isDead()) {
      return false;
    }
    Loc targetLocation = request.target().location();
    return targetLocation.sameWorld(request.playerLocation())
        && targetLocation.distanceSquared(request.playerLocation()) <= request.maxRangeSquared();
  }

  private void completeHurl(PlayerRef player, LivingRef target) {
    pendingHurls.remove(player.uuid());
    if (!player.isOnline()) {
      return;
    }

    Throw tuning = throwAtLevel.apply(owner.getActiveLevel(player));
    cooldown.mark(player.uuid(), tuning.cooldownMillis());
    player.setExhaustion(player.exhaustion() + (float) tuning.exhaustion());
    onHurled.hurled(player, target);
  }

  private boolean grabHeld(PlayerRef p, EntityRef target, int level) {
    if (!cooldown.isReady(p.uuid(), throwAtLevel.apply(level).cooldownMillis())
        || !(target instanceof LivingRef victim) || victim.has(EntityTrait.BOSS)
        || !owner.preference(p, UnarmedPreferences.TARGETS).accepts(victim)) {
      return false;
    }
    Throw tuning = throwAtLevel.apply(level);
    int maxTicks = (int) Math.max(20L, grabTimeoutMillis.getAsLong() / 50L);
    int victimTicks = victim instanceof PlayerRef ? maxTicks / 2 : maxTicks;
    HoldSpec spec = HoldSpec.builder(tuning.maxMass())
        .handOffset(HAND_OFFSET.multiply(p.hasAttribute(Attributes.SCALE) ? p.attributeValue(Attributes.SCALE) : 1D))
        .breakFree(victim instanceof PlayerRef ? HoldSpec.BreakFree.JUMP_TAPS : HoldSpec.BreakFree.BY_MASS)
        .holderSlow(HOLDER_SLOW)
        .maxTicks(victimTicks)
        .onEnd((HoldEnd end) -> AdaptApi.scheduler().runEntity(p, () -> ended(p, end)))
        .onImpact((HoldImpact impact) -> {
          UnarmedHolds.impacted(impact);
          onImpact.accept(impact);
        })
        .build();
    Optional<Hold> hold = HoldPort.current().begin(p, victim, spec);
    if (hold.isEmpty()) {
      UnarmedGrapple.strainFx(owner, p, victim);
      return false;
    }
    long now = System.currentTimeMillis();
    holds.put(p.uuid(), hold.get());
    grabs.put(p.uuid(), new Grab(victim, now));
    HudStatus.duration(p.uuid(), owner, now, UnarmedHolds.holdTicks(hold.get().mass(), maxTicks) * 50L);
    UnarmedGrapple.grabFx(owner, p, victim);
    Wrestler.grabbed(owner, p, victim, UnarmedHolds.holdTicks(hold.get().mass(), victimTicks) * 50L);
    return true;
  }

  private void releaseHeld(PlayerRef p) {
    if (owner.preference(p, UnarmedPreferences.RELEASE) == UnarmedPreferences.Release.NEXT_HIT) {
      return;
    }
    Hold hold = holds.get(p.uuid());
    int level = owner.getActiveLevel(p);
    if (hold != null && hold.active() && level > 0) {
      throwHeld(p, hold, level);
    }
  }

  private void throwHeld(PlayerRef p, Hold hold, int level) {
    Throw tuning = throwAtLevel.apply(level);
    Vec3 velocity = UnarmedHolds.throwVelocity(p.location().direction(), tuning.force(), tuning.upwardBoost(),
        hold.mass());
    if (hold.target().orElse(null) instanceof LivingRef target) {
      UnarmedHolds.throwing(p, target);
    }
    hold.release(velocity);
  }

  private void ended(PlayerRef p, HoldEnd end) {
    boolean tracked = holds.remove(p.uuid(), end.hold());
    grabs.remove(p.uuid());
    HudStatus.clear(p.uuid(), owner, HudGlyph.DURATION);
    if (end.reason() != HoldEnd.Reason.THROWN) {
      // forget/close untrack the hold before dropping it, so only holds that ran their course cost the cooldown
      if (tracked) {
        cooldown.mark(p.uuid(), throwAtLevel.apply(owner.getActiveLevel(p)).cooldownMillis());
      }
      return;
    }
    if (!(end.hold().target().orElse(null) instanceof LivingRef target)) {
      return;
    }
    Vec3 velocity = end.throwVelocity() == null ? Vec3.ZERO : end.throwVelocity();
    UnarmedGrapple.hurlFx(owner, p, target, velocity);
    completeHurl(p, target);
  }

  /** Listens for the grapple key going down and coming up; the owner calls it when its runtime starts. */
  public void open() {
    grabKey = BindingRoute.hold(owner, UnarmedDeclarations.GRAPPLE, this::grabAimed, this::throwAimed);
  }

  /** The grapple key went down: grabs the creature the bare-handed player looks at within reach. */
  private void grabAimed(PlayerRef p) {
    int level = owner.getActiveLevel(p);
    if (level <= 0 || ItemKinds.isTool(p.inventory().mainHand()) || ItemKinds.isTool(p.inventory().offHand())) {
      return;
    }
    Loc eye = p.eyeLocation();
    RayHit hit = p.world().rayTrace(eye.position(), eye.direction(), GRAB_REACH, false, 0.2D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(p.uuid()));
    EntityRef target = hit == null ? null : hit.entity();
    if (target == null || !owner.canDamageTarget(p, target)) {
      return;
    }
    Hold current = holds.get(p.uuid());
    if (HoldPort.current().available() && (current == null || !current.active())) {
      grabHeld(p, target, level);
    } else if (!HoldPort.current().available() && !grabs.containsKey(p.uuid())) {
      grabLoose(p, target, level, System.currentTimeMillis());
    }
  }

  /** The grapple key came up: hurls what the press grabbed, if it is still held. */
  private void throwAimed(PlayerRef p) {
    int level = owner.getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    Hold hold = holds.get(p.uuid());
    if (hold != null && hold.active()) {
      throwHeld(p, hold, level);
      return;
    }
    if (HoldPort.current().available()) {
      return;
    }
    Grab state = releaseLoose(p.uuid());
    if (state == null) {
      return;
    }
    if (System.currentTimeMillis() - state.grabbedAtMillis <= grabTimeoutMillis.getAsLong()) {
      hurl(p, state.target, level);
    }
  }

  /** Stops listening for the grapple key and drops every hold; the owner calls it when it unregisters. */
  public void close() {
    grabKey.cancel();
    grabKey = Subscription.NONE;
    for (Hold hold : holds.values()) {
      if (hold.active()) {
        hold.drop();
      }
    }
    holds.clear();
    separating.clear();
    grabs.forEach(this::dropLoose);
  }

  public static final class Grab {
    public final LivingRef target;
    public final long grabbedAtMillis;
    private TaskHandle task;
    private FxAttach pose = FxAttach.NONE;

    private Grab(LivingRef target, long grabbedAtMillis) {
      this.target = target;
      this.grabbedAtMillis = grabbedAtMillis;
    }
  }

  private record HurlRequest(PlayerRef player, LivingRef target, Loc playerLocation, Vec3 velocity,
                             double maxRangeSquared, UUID playerId) {
  }

  /**
   * Follows a thrown {@code target} on its own thread until it comes back down and runs {@code landed} there; gives up
   * after {@code maxTicks} or once the target is gone. For throws without a real hold, which report no impact.
   */
  public static void followLanding(LivingRef target, int maxTicks, Runnable landed) {
    AdaptApi.scheduler().runEntity(target, () -> new Flight(target, maxTicks, landed).start());
  }

  private static final class Flight implements Runnable {
    private final LivingRef target;
    private final int maxTicks;
    private final Runnable landed;
    private TaskHandle handle;
    private int ticks;
    private boolean airborne;

    private Flight(LivingRef target, int maxTicks, Runnable landed) {
      this.target = target;
      this.maxTicks = maxTicks;
      this.landed = landed;
    }

    private void start() {
      handle = AdaptApi.scheduler().repeatEntity(target, this, 1, 1, null);
    }

    @Override
    public void run() {
      ticks++;
      if (!target.isValid() || target.isDead() || ticks > maxTicks) {
        stop();
        return;
      }
      if (!target.isOnGround()) {
        airborne = true;
        return;
      }
      if (airborne) {
        stop();
        landed.run();
      }
    }

    private void stop() {
      if (handle != null) {
        handle.cancel();
      }
    }
  }
}
