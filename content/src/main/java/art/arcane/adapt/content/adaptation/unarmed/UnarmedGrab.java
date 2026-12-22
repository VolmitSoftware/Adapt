package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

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
  private static final Set<BiConsumer<PlayerRef, LivingRef>> LANDED = ConcurrentHashMap.newKeySet();
  private static final Set<ShieldRule> SHIELDS = ConcurrentHashMap.newKeySet();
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
  private final CopyOnWriteArrayList<Watcher> watchers = new CopyOnWriteArrayList<>();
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

  /** What one grab tells its watchers, on the holder's thread. */
  public interface Watcher {
    default void grabbed(PlayerRef p, LivingRef target) {
    }

    /** Each tick a grab without a real hold carries the creature. */
    default void holding(PlayerRef p, LivingRef target) {
    }

    /** Just before the creature is launched; the watcher may move it first. */
    default void hurling(PlayerRef p, LivingRef target, Vec3 velocity) {
    }

    default void released(PlayerRef p, LivingRef target, boolean thrown) {
    }
  }

  /** Decides whether a holder's grabbed creature takes hits aimed at the holder. */
  @FunctionalInterface
  public interface ShieldRule {
    /** Least look dot from the holder's facing to the attacker that the held creature covers; above 1 covers nothing. */
    double coneDot(PlayerRef holder, LivingRef held);
  }

  public Subscription watch(Watcher watcher) {
    watchers.add(watcher);
    return () -> watchers.remove(watcher);
  }

  /** Told when any thrown creature of a Grapple or Seismic Throw grab lands. */
  public static Subscription onLanded(BiConsumer<PlayerRef, LivingRef> listener) {
    LANDED.add(listener);
    return () -> LANDED.remove(listener);
  }

  /** The owner reports where its thrown creature landed. */
  public static void landed(PlayerRef holder, LivingRef thrown) {
    for (BiConsumer<PlayerRef, LivingRef> listener : LANDED) {
      listener.accept(holder, thrown);
    }
  }

  /**
   * While a grab holds, hits from a living attacker or its projectile inside the widest rule's cone of the holder's
   * facing land on the held creature instead. A held player never shields.
   */
  public static Subscription shield(ShieldRule rule) {
    SHIELDS.add(rule);
    return () -> SHIELDS.remove(rule);
  }

  /** A carried mob cannot knock its carrier away. Other attackers and player escape mechanics are unaffected. */
  public void guardCarrier(EntityDamageByEntityEvent event) {
    if (!(event.entity() instanceof PlayerRef holder)) {
      return;
    }
    Grab state = grabs.get(holder.uuid());
    UUID attacker = event.damager().uuid();
    if (event.cause() == DamageCause.ENTITY_ATTACK && !(event.damager() instanceof PlayerRef)
        && ((state != null && state.target.uuid().equals(attacker)) || attacker.equals(separating.get(holder.uuid())))) {
      event.setCancelled(true);
      return;
    }
    if (state != null && !event.isCancelled()) {
      shieldWith(holder, state.target, event);
    }
  }

  private static void shieldWith(PlayerRef holder, LivingRef held, EntityDamageByEntityEvent event) {
    if (SHIELDS.isEmpty() || held instanceof PlayerRef || !held.isValid() || held.isDead()) {
      return;
    }
    EntityRef source = event.damager() instanceof ProjectileRef projectile ? projectile.shooter() : event.damager();
    if (!(source instanceof LivingRef attacker) || attacker.uuid().equals(held.uuid())) {
      return;
    }
    double coneDot = Double.POSITIVE_INFINITY;
    for (ShieldRule rule : SHIELDS) {
      coneDot = Math.min(coneDot, rule.coneDot(holder, held));
    }
    Vec3 to = event.damager().location().position().subtract(holder.location().position()).withY(0D);
    Vec3 facing = holder.location().direction().withY(0D);
    if (coneDot > 1D || to.lengthSquared() < 1.0E-6D || facing.lengthSquared() < 1.0E-6D
        || facing.normalize().dot(to.normalize()) < coneDot) {
      return;
    }
    double damage = event.damage();
    event.setCancelled(true);
    AdaptApi.scheduler().runEntity(held, () -> {
      if (held.isValid() && !held.isDead()) {
        AbilityDamage.deal(held, damage, attacker);
      }
    });
  }

  /** True when the grab or throw consumed this bare-hand hit. */
  public boolean strike(PlayerRef p, EntityRef target, int level) {
    if (!BindingRoute.vanilla(p, UnarmedDeclarations.GRAPPLE)) {
      return false;
    }
    if (HoldPort.current().available()) {
      Hold current = holds.get(p.uuid());
      if (current != null && current.active()) {
        throwHeld(p, current, level, UnarmedHolds.Release.NEXT_HIT);
        return true;
      }
      return p.isSneaking() && sneakGrab(p, grabHeld(p, target, level, grabTimeoutMillis.getAsLong()));
    }
    long now = System.currentTimeMillis();
    Grab state = releaseLoose(p.uuid());
    if (state != null && state.fresh(now)) {
      hurl(p, state.target, level, null, UnarmedHolds.Release.NEXT_HIT);
      return true;
    }
    return p.isSneaking() && sneakGrab(p, grabLoose(p, target, level, now, grabTimeoutMillis.getAsLong()));
  }

  private static boolean sneakGrab(PlayerRef p, boolean grabbed) {
    if (!grabbed) {
      UnarmedHolds.grabbed(p, null, false);
    }
    return grabbed;
  }

  /**
   * Grabs {@code target} without the sneak-hit trigger or the binding route, under every other rule a grab has:
   * cooldown, bosses, protection, PvP, mass and the player's target preference. The caller tests the hands.
   */
  public boolean grab(PlayerRef p, LivingRef target, int level) {
    return grab(p, target, level, grabTimeoutMillis.getAsLong());
  }

  /** As {@link #grab(PlayerRef, LivingRef, int)} at the owner's level, when {@code hand} accepts the main hand. */
  public boolean grab(PlayerRef p, LivingRef target, Predicate<ItemRef> hand) {
    return hand.test(p.inventory().mainHand()) && grab(p, target, owner.getActiveLevel(p));
  }

  /** Grabs {@code target} for {@code holder} at {@code level} with no binding-route check, as {@link #strike} would after it. */
  public boolean seize(PlayerRef holder, LivingRef target, int level) {
    return grab(holder, target, level);
  }

  /** As {@link #grab(PlayerRef, LivingRef, int)}, held for at most {@code holdMillis}. */
  public boolean grab(PlayerRef p, LivingRef target, int level, long holdMillis) {
    if (level <= 0 || target.uuid().equals(p.uuid()) || !owner.canDamageTarget(p, target)) {
      return false;
    }
    if (HoldPort.current().available()) {
      Hold current = holds.get(p.uuid());
      return (current == null || !current.active()) && grabHeld(p, target, level, holdMillis);
    }
    return !grabs.containsKey(p.uuid()) && grabLoose(p, target, level, System.currentTimeMillis(), holdMillis);
  }

  /** The creature the player holds now, with or without a real hold; null when none. */
  public @Nullable LivingRef held(PlayerRef player) {
    return held(player.uuid());
  }

  /** As {@link #held(PlayerRef)} by the player's id. */
  public @Nullable LivingRef held(UUID player) {
    Hold hold = holds.get(player);
    if (hold != null && hold.active()) {
      return hold.target().orElse(null) instanceof LivingRef target ? target : null;
    }
    Grab state = grabs.get(player);
    if (state == null || !state.fresh(System.currentTimeMillis()) || !state.target.isValid() || state.target.isDead()) {
      return null;
    }
    return state.target;
  }

  /**
   * Throws {@code target} from the player with {@code force} instead of the level's, under the throw's own checks and
   * costs; true when the throw was started.
   */
  public boolean hurl(PlayerRef p, LivingRef target, double force) {
    int level = owner.getActiveLevel(p);
    if (level <= 0 || !owner.canDamageTarget(p, target)) {
      return false;
    }
    Hold hold = holds.get(p.uuid());
    if (hold != null && hold.active() && hold.target().orElse(null) instanceof LivingRef held
        && held.uuid().equals(target.uuid())) {
      throwHeld(p, hold, level, force, UnarmedHolds.Release.NEXT_HIT);
      return true;
    }
    Grab state = grabs.get(p.uuid());
    if (state != null && state.target.uuid().equals(target.uuid())) {
      dropLoose(p.uuid(), state, true);
    }
    return hurl(p, target, level, force, UnarmedHolds.Release.NEXT_HIT);
  }

  private boolean grabLoose(PlayerRef p, EntityRef target, int level, long now, long duration) {
    Throw tuning = throwAtLevel.apply(level);
    if (!cooldown.isReady(p.uuid(), tuning.cooldownMillis()) || !(target instanceof LivingRef victim)
        || victim.has(EntityTrait.BOSS) || !owner.preference(p, UnarmedPreferences.TARGETS).accepts(victim)
        || !AdaptApi.scheduler().owns(victim) || victim.vehicle() != null || !victim.passengers().isEmpty()) {
      return false;
    }

    Grab state = new Grab(p, victim, now, duration);
    if (carried.putIfAbsent(victim.uuid(), state) != null) {
      return false;
    }
    UUID id = p.uuid();
    grabs.put(id, state);
    state.task = AdaptApi.scheduler().repeatEntity(p, () -> {
      if (grabs.get(id) != state || System.currentTimeMillis() - now > duration
          || !carry(p, victim, tuning.maxRange())) {
        dropLoose(id, state);
        return;
      }
      for (Watcher watcher : watchers) {
        watcher.holding(p, victim);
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
    took(p, victim);
    return true;
  }

  private void took(PlayerRef p, LivingRef victim) {
    UnarmedHolds.grabbed(p, victim, true);
    for (Watcher watcher : watchers) {
      watcher.grabbed(p, victim);
    }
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

  /** Ends the loose grab; a grab that is still fresh is about to be thrown and reports so. */
  private Grab releaseLoose(UUID id) {
    Grab state = grabs.get(id);
    if (state != null) {
      dropLoose(id, state, state.fresh(System.currentTimeMillis()));
    }
    return state;
  }

  private void dropLoose(UUID id, Grab state) {
    dropLoose(id, state, false);
  }

  private void dropLoose(UUID id, Grab state, boolean thrown) {
    if (state.task != null) {
      state.task.cancel();
    }
    state.pose.end();
    carried.remove(state.target.uuid(), state);
    if (grabs.remove(id, state)) {
      HudStatus.clear(id, owner, HudGlyph.DURATION);
      for (Watcher watcher : watchers) {
        watcher.released(state.holder, state.target, thrown);
      }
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
    if (state == null || !state.fresh(System.currentTimeMillis())) {
      return;
    }

    int level = owner.getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    hurl(p, state.target, level, null, UnarmedHolds.Release.SNEAK_RELEASE);
  }

  public void forget(PlayerRef p) {
    Hold hold = holds.remove(p.uuid());
    if (hold != null && hold.active()) {
      hold.drop();
    }
    Grab state = grabs.get(p.uuid());
    if (state != null) {
      dropLoose(p.uuid(), state);
    }
  }

  /** Throws with the level's force, or {@code force} when given. */
  private boolean hurl(PlayerRef p, LivingRef target, int level, @Nullable Double force, UnarmedHolds.Release cause) {
    UUID playerId = p.uuid();
    long now = System.currentTimeMillis();
    if (pendingHurls.getOrDefault(playerId, 0L) > now) {
      return false;
    }
    pendingHurls.put(playerId, now + 1000L);

    Throw tuning = throwAtLevel.apply(level);
    Loc playerLocation = p.location();
    Vec3 velocity = playerLocation.direction().normalize().multiply(force == null ? tuning.force() : force)
        .withY(tuning.upwardBoost());
    UnarmedHolds.throwing(p, target, cause);
    HurlRequest request = new HurlRequest(p, target, playerLocation, velocity, tuning.maxRange() * tuning.maxRange(), playerId);
    boolean scheduled = AdaptApi.scheduler().runEntity(target, () -> prepareHurlTargetOwned(request));
    if (!scheduled) {
      pendingHurls.remove(playerId);
    }
    return scheduled;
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
    for (Watcher watcher : watchers) {
      watcher.hurling(request.player(), request.target(), request.velocity());
    }
    request.target().setVelocity(request.velocity());
    UnarmedHolds.shoved(request.player(), request.target());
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

  private boolean grabHeld(PlayerRef p, EntityRef target, int level, long holdMillis) {
    if (!cooldown.isReady(p.uuid(), throwAtLevel.apply(level).cooldownMillis())
        || !(target instanceof LivingRef victim) || victim.has(EntityTrait.BOSS)
        || !owner.preference(p, UnarmedPreferences.TARGETS).accepts(victim)) {
      return false;
    }
    Throw tuning = throwAtLevel.apply(level);
    int maxTicks = (int) Math.max(20L, holdMillis / 50L);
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
    grabs.put(p.uuid(), new Grab(p, victim, now, holdMillis));
    HudStatus.duration(p.uuid(), owner, now, UnarmedHolds.holdTicks(hold.get().mass(), maxTicks) * 50L);
    UnarmedGrapple.grabFx(owner, p, victim);
    Wrestler.grabbed(owner, p, victim, UnarmedHolds.holdTicks(hold.get().mass(), victimTicks) * 50L);
    took(p, victim);
    return true;
  }

  private void releaseHeld(PlayerRef p) {
    if (owner.preference(p, UnarmedPreferences.RELEASE) == UnarmedPreferences.Release.NEXT_HIT) {
      return;
    }
    Hold hold = holds.get(p.uuid());
    int level = owner.getActiveLevel(p);
    if (hold != null && hold.active() && level > 0) {
      throwHeld(p, hold, level, UnarmedHolds.Release.SNEAK_RELEASE);
    }
  }

  private void throwHeld(PlayerRef p, Hold hold, int level, UnarmedHolds.Release cause) {
    throwHeld(p, hold, level, throwAtLevel.apply(level).force(), cause);
  }

  private void throwHeld(PlayerRef p, Hold hold, int level, double force, UnarmedHolds.Release cause) {
    Throw tuning = throwAtLevel.apply(level);
    Vec3 velocity = UnarmedHolds.throwVelocity(p.location().direction(), force, tuning.upwardBoost(), hold.mass());
    if (hold.target().orElse(null) instanceof LivingRef target) {
      UnarmedHolds.throwing(p, target, cause);
      for (Watcher watcher : watchers) {
        watcher.hurling(p, target, velocity);
      }
    }
    hold.release(velocity);
  }

  private void ended(PlayerRef p, HoldEnd end) {
    boolean tracked = holds.remove(p.uuid(), end.hold());
    grabs.remove(p.uuid());
    HudStatus.clear(p.uuid(), owner, HudGlyph.DURATION);
    if (end.hold().target().orElse(null) instanceof LivingRef released) {
      for (Watcher watcher : watchers) {
        watcher.released(p, released, end.reason() == HoldEnd.Reason.THROWN);
      }
    }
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
    UnarmedHolds.shoved(p, target);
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
    if (level <= 0 || !UnarmedHands.bare(p)) {
      return;
    }
    Loc eye = p.eyeLocation();
    RayHit hit = p.world().rayTrace(eye.position(), eye.direction(), GRAB_REACH, false, 0.2D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(p.uuid()));
    EntityRef target = hit == null ? null : hit.entity();
    if (target == null && hit != null && hit.block() != null && UnarmedGrapple.offerBlock(p, hit.block())) {
      return;
    }
    if (target == null || !owner.canDamageTarget(p, target)) {
      return;
    }
    Hold current = holds.get(p.uuid());
    if (HoldPort.current().available() && (current == null || !current.active())) {
      grabHeld(p, target, level, grabTimeoutMillis.getAsLong());
    } else if (!HoldPort.current().available() && !grabs.containsKey(p.uuid())) {
      grabLoose(p, target, level, System.currentTimeMillis(), grabTimeoutMillis.getAsLong());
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
      throwHeld(p, hold, level, UnarmedHolds.Release.KEY);
      return;
    }
    if (HoldPort.current().available()) {
      return;
    }
    Grab state = releaseLoose(p.uuid());
    if (state != null && state.fresh(System.currentTimeMillis())) {
      hurl(p, state.target, level, null, UnarmedHolds.Release.KEY);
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
    private final PlayerRef holder;
    public final LivingRef target;
    public final long grabbedAtMillis;
    private final long timeoutMillis;
    private TaskHandle task;
    private FxAttach pose = FxAttach.NONE;

    private Grab(PlayerRef holder, LivingRef target, long grabbedAtMillis, long timeoutMillis) {
      this.holder = holder;
      this.target = target;
      this.grabbedAtMillis = grabbedAtMillis;
      this.timeoutMillis = timeoutMillis;
    }

    private boolean fresh(long now) {
      return now - grabbedAtMillis <= timeoutMillis;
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
