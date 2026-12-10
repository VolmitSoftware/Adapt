package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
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

  /** A bare-hand hit: hurls a held target, or grabs {@code target} when the player is sneaking. */
  public void strike(PlayerRef p, EntityRef target, int level) {
    if (HoldPort.current().available()) {
      strikeHeld(p, target, level);
      return;
    }
    if (!BindingRoute.vanilla(p, UnarmedDeclarations.GRAPPLE)) {
      return;
    }
    long now = System.currentTimeMillis();
    Grab state = grabs.remove(p.uuid());
    if (state != null) {
      HudStatus.clear(p.uuid(), owner, HudGlyph.DURATION);
    }
    if (state != null && now - state.grabbedAtMillis <= grabTimeoutMillis.getAsLong()) {
      hurl(p, state.target, level);
      return;
    }

    if (p.isSneaking()) {
      grabLoose(p, target, level, now);
    }
  }

  private void grabLoose(PlayerRef p, EntityRef target, int level, long now) {
    if (!cooldown.isReady(p.uuid(), throwAtLevel.apply(level).cooldownMillis())) {
      return;
    }

    if (!(target instanceof LivingRef victim)) {
      return;
    }

    if (victim.has(EntityTrait.BOSS) || !owner.preference(p, UnarmedPreferences.TARGETS).accepts(victim)) {
      return;
    }

    grabs.put(p.uuid(), new Grab(victim, now));
    HudStatus.duration(p.uuid(), owner, now, grabTimeoutMillis.getAsLong());
    UnarmedGrapple.grabFx(owner, p, victim);
    Wrestler.grabbed(owner, p, victim, grabTimeoutMillis.getAsLong());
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

    Grab state = grabs.remove(p.uuid());
    if (state == null) {
      return;
    }
    HudStatus.clear(p.uuid(), owner, HudGlyph.DURATION);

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
    if (grabs.remove(p.uuid()) != null) {
      HudStatus.clear(p.uuid(), owner, HudGlyph.DURATION);
    }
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
    if (!owner.masterworked(player)) {
      player.setExhaustion(player.exhaustion() + (float) tuning.exhaustion());
    }
    UnarmedGrapple.throwFx(owner, player);
    onHurled.hurled(player, target);
  }

  private void strikeHeld(PlayerRef p, EntityRef target, int level) {
    if (!BindingRoute.vanilla(p, UnarmedDeclarations.GRAPPLE)) {
      return;
    }
    Hold current = holds.get(p.uuid());
    if (current != null && current.active()) {
      throwHeld(p, current, level);
      return;
    }
    if (p.isSneaking()) {
      grabHeld(p, target, level);
    }
  }

  private void grabHeld(PlayerRef p, EntityRef target, int level) {
    if (!cooldown.isReady(p.uuid(), throwAtLevel.apply(level).cooldownMillis())
        || !(target instanceof LivingRef victim) || victim.has(EntityTrait.BOSS)
        || !owner.preference(p, UnarmedPreferences.TARGETS).accepts(victim)) {
      return;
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
      return;
    }
    long now = System.currentTimeMillis();
    holds.put(p.uuid(), hold.get());
    grabs.put(p.uuid(), new Grab(victim, now));
    HudStatus.duration(p.uuid(), owner, now, UnarmedHolds.holdTicks(hold.get().mass(), maxTicks) * 50L);
    UnarmedGrapple.grabFx(owner, p, victim);
    Wrestler.grabbed(owner, p, victim, UnarmedHolds.holdTicks(hold.get().mass(), victimTicks) * 50L);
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
    Grab state = grabs.remove(p.uuid());
    if (state == null) {
      return;
    }
    HudStatus.clear(p.uuid(), owner, HudGlyph.DURATION);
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
  }

  public static final class Grab {
    public final LivingRef target;
    public final long grabbedAtMillis;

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
