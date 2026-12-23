package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.projectile.ProjectileReplacements;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.adaptation.ranged.RangedRicochetBolt;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Thrown axes for Throwing Axe and Worldsplitter. A left-click in the air hurls the held axe as a snowball that deals
 * the throw's damage to what it hits. A thrown axe is stamped into the owner's data before it flies, so it returns to
 * the owner or drops where it landed even across ricochets, quits, crashes and shutdowns. {@link #fling} sends any other
 * item the same way (Clod Hurler, Brickbat): a tumbling block rides the snowball, and neither entity is ever saved.
 */
public final class AxeThrow {
  /** Marks the snowballs and tumbling blocks of a fling, so strays from a crash are removed when they load. */
  public static final DataKey<Byte> FLUNG_KEY = DataKey.adapt("flung-block", DataCodecs.BYTE);
  private static final int MAX_IN_FLIGHT = 512;
  private static final float LOOK_SCALE = 0.5F;
  private static final int TUMBLE_STEP_TICKS = 2;
  private static final Id BLOCK_DISPLAY = Id.minecraft("block_display");
  private static final Id ITEM_DISPLAY = Id.minecraft("item_display");
  private static final String RECOVERY_KEY_PREFIX = "throwing_axe_recovery_";
  private static final long TICK_NANOS = 50_000_000L;
  private static final long BLOCK_BREAK_SWING_GUARD_TICKS = 1L;
  private static final long SHUTDOWN_RECOVERY_MILLIS = 2_000L;
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final int MODDED_RETURN_TICKS = 12;
  private static final int MODDED_FLING_SPARE_TICKS = 20;
  private static final Map<UUID, UUID> MODDED_AXES = new ConcurrentHashMap<>();
  private static final Map<Id, BiConsumer<PlayerRef, ThrownHit>> MODDED_HITS = new ConcurrentHashMap<>();
  private static final Map<Id, ThrowShaper> THROW_SHAPERS = new ConcurrentHashMap<>();
  private static final Map<UUID, Id> MODDED_TYPES = new ConcurrentHashMap<>();
  private static final Map<UUID, Launch> MODDED_LAUNCHES = new ConcurrentHashMap<>();
  private static final Map<UUID, Integer> HELD_RETURNS = new ConcurrentHashMap<>();
  private static final int STUCK_TICKS = 1200;
  private static final int STUCK_POLL_TICKS = 5;
  private static final double STUCK_PICKUP_DISTANCE = 2.2D;
  private static final long LAUNCH_WINDOW_NANOS = 120_000_000L;
  private static final Map<UUID, AxeThrow> LAST_GATE = new ConcurrentHashMap<>();
  private static final Map<Id, Predicate<PlayerRef>> YIELDS = new ConcurrentHashMap<>();
  private static final Map<UUID, UUID> SNEAK_THROWS = new ConcurrentHashMap<>();
  private static final Set<AxeThrow> LIVE = ConcurrentHashMap.newKeySet();
  private static final Map<Id, Steer> STEERS = new ConcurrentHashMap<>();
  private static final Map<Id, ImpactHandler> RELAYS = new ConcurrentHashMap<>();
  private static final Map<Id, BiConsumer<PlayerRef, ReturnStart>> RETURN_LISTENERS = new ConcurrentHashMap<>();
  private static final Map<UUID, PendingReturn> PENDING_RETURNS = new ConcurrentHashMap<>();
  private static final ThrowShape DEFAULT_SHAPE = new ThrowShape(1D, 0.05D, true);
  private static final Map<UUID, Double> SPARES = new ConcurrentHashMap<>();
  private static final Map<Id, Integer> RETURN_SLOTS = new ConcurrentHashMap<>();
  /** Ticks a return waits for its landing smash to report before it starts without the smash victims. */
  static final int LANDING_WAIT_TICKS = 20;
  /** Most ticks a display flight flies out before it turns home. */
  static final int DISPLAY_FLIGHT_TICKS = 40;
  private final Adaptation<?> owner;
  public final Cooldowns cooldowns;
  private final Rules rules;
  private final Map<UUID, ThrownAxe> inFlight = new ConcurrentHashMap<>();
  private final Map<UUID, Flung> flung = new ConcurrentHashMap<>();
  private final Map<UUID, Thrown> moddedInFlight = new ConcurrentHashMap<>();
  private final Map<UUID, Pierce> piercing = new ConcurrentHashMap<>();
  private final Map<UUID, Long> gateMillis = new ConcurrentHashMap<>();
  private final Map<UUID, Id> gateAxes = new ConcurrentHashMap<>();
  private final Set<AxeReplacementTicket> pendingReplacements = ConcurrentHashMap.newKeySet();
  private final Map<Id, PendingAxeDrop> pendingDrops = new ConcurrentHashMap<>();
  private final AxeRecoveryJournal recoveryJournal = AxeRecoveryJournal.createDefault();
  private final ThreadLocal<Deque<ThrowDamageAttempt>> damageAttempts = new ThreadLocal<>();
  private final AtomicBoolean closing = new AtomicBoolean();
  private final Object lifecycleLock = new Object();
  private final AxeBlockBreakSwingGuard blockBreakSwingGuard =
      new AxeBlockBreakSwingGuard(BLOCK_BREAK_SWING_GUARD_TICKS);

  public AxeThrow(Adaptation<?> owner, Cooldowns cooldowns, Rules rules) {
    this.owner = owner;
    this.cooldowns = cooldowns;
    this.rules = rules;
  }

  /** What each owner decides about its throws. */
  public interface Rules {
    /** The throw a player at {@code level} makes with an axe of type {@code axe}. */
    Toss toss(int level, Id axe);

    /** Whether bounced axes skip passive and neutral mobs; read when each hit lands. */
    boolean ignorePassiveMobs();

    /** Runs on the player's thread after an axe left their hand. */
    void thrown(PlayerRef player);

    /** Runs on the owner's thread after a thrown axe damaged {@code target}. */
    void hit(PlayerRef owner, LivingRef target);

    /** Runs at the impact point when a thrown axe struck a block or an entity. */
    default void landed(PlayerRef owner, Loc impact) {
    }

    /** The launch fixes the presentation, even when the axe arrives on another region's thread. */
    default void landed(PlayerRef owner, Loc impact, boolean quiet) {
      landed(owner, impact);
    }

    /** As {@link #landed(PlayerRef, Loc, boolean)}, with the id of the thrown axe that landed. */
    default void landed(PlayerRef owner, UUID axe, Loc impact, boolean quiet) {
      landed(owner, impact, quiet);
    }

    /** Runs on the player's thread right after {@link #thrown}, with the axe's id, its heading and the slot it left. */
    default void launched(PlayerRef player, UUID axe, Vec3 direction, int sourceSlot) {
    }

    /**
     * Runs on the target's thread after a throw's damage landed on {@code target}, going out or, with
     * {@code returning}, on the way back; {@code killed} when that damage killed it.
     */
    default void landedHit(PlayerRef owner, LivingRef target, boolean returning, boolean killed) {
    }

    /** The creatures a returning axe strikes, from those on its path nearest the impact first; the path by default. */
    default List<LivingRef> returnTargets(PlayerRef owner, List<LivingRef> path) {
      return path;
    }

    /** Effects as the axe leaves the hand at {@code spawn} heading along {@code direction}, and along its flight. */
    void launchFx(PlayerRef owner, Loc spawn, Vec3 direction, ProjectileRef axe, int flightTicks);

    /** Effects where an axe broke on its throw. */
    void breakFx(PlayerRef owner, Loc impact);

    /** Effects on a target a thrown axe damaged. */
    void hitFx(PlayerRef owner, LivingRef target);

    /** Runs on the target's thread after {@code thrown} damaged it; effects by default. */
    default void struck(PlayerRef owner, LivingRef target, ItemRef thrown) {
      hitFx(owner, target);
    }

    /** Whether a throw by {@code ownerId} may damage {@code target}; read on the target's thread before each hit. */
    default boolean strikes(UUID ownerId, LivingRef target) {
      return true;
    }

    /** Effects as a flung block leaves {@code spawn} and along its flight. */
    default void flingFx(PlayerRef owner, Loc spawn, EntityRef ball, BlockStateRef block, int flightTicks) {
    }

    /** Runs when a flung block flying as a modded thrown block strikes {@code hit}, before its damage lands. */
    default void flingHit(PlayerRef owner, ThrownHit hit, ItemRef look) {
    }

    /** Effects where a flung block landed. */
    default void impactFx(PlayerRef owner, Loc impact, BlockStateRef block) {
    }

    /** Ticks a returning fling takes to fly back before it reaches the owner; 0 returns it at once. */
    default int returnTicks() {
      return 0;
    }

    /** Shows {@code item} flying from {@code impact} back to {@code owner} over {@code ticks}. */
    default void returnFlight(PlayerRef owner, Loc impact, ItemRef item, int ticks) {
    }

    /** Effects at the owner when an axe comes back. */
    void returnFx(PlayerRef owner);

    /** What a returning axe strikes on its way back to {@code owner}, or null when it strikes nothing. */
    default @Nullable ReturnSweep returnSweep(PlayerRef owner) {
      return null;
    }

    /** Runs on the owner's thread after a returning axe struck {@code hits}, nearest the impact first. */
    default void returned(PlayerRef owner, List<LivingRef> hits) {
    }

    /**
     * Whether {@link #landed(PlayerRef, UUID, Loc, boolean)} reports the creatures its landing struck through
     * {@link AxeThrow#landingResolved}, so {@link AxeThrow#onReturn} waits for them.
     */
    default boolean reportsLanding() {
      return false;
    }

    /** How many creatures the player's next throw passes through on its way out before it stops. */
    default int pierces(PlayerRef owner) {
      return 0;
    }
  }

  /** Turns a flying thrown axe toward a target each tick. */
  public interface Steer {
    /** The entity the axe riding {@code axe} homes on this tick, or null to leave it alone. */
    @Nullable EntityRef target(PlayerRef thrower, UUID axe);

    /** The most degrees the axe turns per tick. */
    double degreesPerTick(PlayerRef thrower);
  }

  /** Takes a thrown axe at an impact and relays it on as the same throw. */
  @FunctionalInterface
  public interface ImpactHandler {
    /**
     * Called on the impact's thread when a returning, recoverable throw strikes {@code hit} or a block; a non-null
     * relay flies the same stamped stack on from there instead of returning it.
     */
    @Nullable Relay take(PlayerRef owner, EntityRef axe, ItemRef item, Loc at, @Nullable LivingRef hit);
  }

  /** Where a relayed throw flies on from, its velocity and how long it may fly. */
  public record Relay(Loc from, Vec3 velocity, int flightTicks) {
  }

  /** A throw starting home: the axe's id, where it starts from and the creatures it struck going out and landing. */
  public record ReturnStart(UUID projectile, Loc from, List<LivingRef> struck) {
    public ReturnStart {
      struck = List.copyOf(struck);
    }
  }

  /** What a {@link #throwItem} throw struck: a creature, a block or neither when its flight ran out. */
  public record ItemHit(UUID projectile, Loc at, @Nullable LivingRef entity, @Nullable BlockRef block) {
  }

  private record PendingReturn(PlayerRef owner, UUID projectile, Loc from, List<LivingRef> direct,
                               boolean awaitsLanding) {
  }

  private static final class Pierce {
    private final AtomicInteger left;
    private final Set<UUID> struck = ConcurrentHashMap.newKeySet();

    private Pierce(int left) {
      this.left = new AtomicInteger(left);
    }
  }

  /**
   * The return path: creatures within {@code width} blocks of the line from the impact to the owner's eyes, each struck
   * once for {@code damageRatio} of the throw damage, at most {@code maxTargets}, each costing {@code durabilityPerHit}.
   */
  public record ReturnSweep(int maxTargets, double damageRatio, double width, int durabilityPerHit) {
  }

  /** One throw: its cooldown, damage, speed, whether it flies back, durability cost and flight time. */
  public record Toss(long cooldownMillis, double damage, double speed, boolean returns, int durabilityCost,
                     int flightTicks) {
  }

  /**
   * One fling: {@code carried} rides the flight and comes back, drops where it lands, or is spent when it is not
   * {@code recoverable}; {@code block} tumbles around the snowball, which shows {@code look}. A {@code strike} lands
   * each allowed hit itself in place of the throw's {@code damage}, {@link Rules#hit} and {@link Rules#struck}.
   */
  public record Fling(ItemRef carried, BlockStateRef block, ItemRef look, Vec3 velocity, double damage, boolean returns,
                      boolean recoverable, int flightTicks, @Nullable Strike strike) {
  }

  /** Lands a fling's hit on {@code target}, on the target's thread, once protection and eligibility allowed it. */
  public interface Strike {
    void hit(PlayerRef owner, LivingRef target, Loc impact);
  }

  private record Flung(ProjectileRef ball, BlockStateRef block, BlockDisplayRef look) {
  }

  public void activate() {
    closing.set(false);
    LIVE.add(this);
    for (PlayerRef player : host().onlinePlayers()) {
      AdaptApi.scheduler().runEntity(player, () -> recoverStampedAxes(player));
    }
    for (WorldRef world : host().worlds()) {
      sweep(world.entities());
    }
  }

  /** Removes flung snowballs, tumbling blocks and returning items no throw owns, such as any a crash left behind. */
  public void sweep(List<EntityRef> entities) {
    for (EntityRef entity : entities) {
      if (!flung.containsKey(entity.uuid()) && isFlungEntity(entity) && !isLook(entity.uuid())) {
        AdaptApi.scheduler().runEntity(entity, () -> {
          if (entity.isValid()) {
            entity.remove();
          }
        });
      }
    }
  }

  private boolean isLook(UUID id) {
    for (Flung throwing : flung.values()) {
      if (throwing.look() != null && throwing.look().uuid().equals(id)) {
        return true;
      }
    }
    return false;
  }

  static boolean isFlungEntity(EntityRef entity) {
    return entity != null && (isSnowball(entity) || BLOCK_DISPLAY.equals(entity.type())
        || ITEM_DISPLAY.equals(entity.type())) && entity.data().has(FLUNG_KEY);
  }

  /** Number of flings in the air. */
  public int flungCount() {
    return flung.size();
  }

  /**
   * Throws {@code fling.carried()} for {@code p} from {@code spawn}. True when it flies: from then on the throw owns the
   * item and every end returns it, drops it or spends it exactly once. False leaves the item with the caller.
   */
  public boolean fling(PlayerRef p, Loc spawn, Fling fling, int maxFlung) {
    if (closing.get() || inFlight.size() >= MAX_IN_FLIGHT || flung.size() >= maxFlung) {
      return false;
    }
    ItemRef carried = fling.carried().copy();
    byte[] recoveryData = null;
    if (fling.recoverable()) {
      try {
        recoveryData = items().serialize(carried);
      } catch (Throwable error) {
        AdaptApi.log().error("AxeThrow failed", error);
        return false;
      }
    }
    if (fling.block() != null && ThrownPort.current().available()) {
      return flingModded(p, spawn, fling, carried, recoveryData);
    }
    ProjectileRef ball;
    try {
      EntityRef spawned = p.world().spawn(SNOWBALL, spawn, (EntityRef entity) -> {
        entity.setPersistent(false);
        entity.data().set(FLUNG_KEY, (byte) 1);
        if (entity instanceof ProjectileRef snowball) {
          snowball.setItem(fling.look().copy());
          snowball.setShooter(p);
          snowball.setVelocity(fling.velocity());
        }
      });
      if (!(spawned instanceof ProjectileRef projectile)) {
        if (spawned != null) {
          spawned.remove();
        }
        return false;
      }
      ball = projectile;
    } catch (Throwable error) {
      AdaptApi.log().error("Failed to spawn a flung block for " + p.uuid() + ".", null);
      AdaptApi.log().error("AxeThrow failed", error);
      return false;
    }
    UUID ballId = ball.uuid();
    Id recoveryKey = recoveryKey(ballId);
    if (recoveryData != null) {
      try {
        p.data().set(recoveryData(recoveryKey), recoveryData);
      } catch (Throwable error) {
        ball.remove();
        AdaptApi.log().error("AxeThrow failed", error);
        return false;
      }
    }
    int flightTicks = Math.max(1, fling.flightTicks());
    ThrownAxe state = new ThrownAxe(p.uuid(), carried, fling.damage(), fling.returns(), false, fling.recoverable(),
        recoveryKey, flightDeadline(System.nanoTime(), flightTicks), fling.strike());
    synchronized (lifecycleLock) {
      if (closing.get()) {
        ball.remove();
        if (recoveryData != null) {
          p.data().remove(recoveryKey);
        }
        return false;
      }
      inFlight.put(ballId, state);
      flung.put(ballId, new Flung(ball, fling.block(), spawnLook(p, ball, fling.block(), flightTicks)));
    }
    rules.flingFx(p, spawn, ball, fling.block(), flightTicks);
    if (!scheduleThrowExpiry(ballId, ball, state)) {
      resolveThrow(ballId, ball, null, null, false);
    }
    return true;
  }

  /**
   * The modded fling: the block flies as a registered thrown block on the same arc, and its hits run through the
   * same state as the snowball's, so damage, drops and recovery are unchanged.
   */
  private boolean flingModded(PlayerRef p, Loc spawn, Fling fling, ItemRef carried, byte[] recoveryData) {
    UUID ownerId = p.uuid();
    UUID[] entityId = new UUID[1];
    int flightTicks = Math.max(1, fling.flightTicks());
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK)
        .spin(spinFor(fling.velocity().length()))
        .gravity(BlockFling.GRAVITY)
        .drag(1D - BlockFling.DRAG)
        .lifetimeTicks(flightTicks + MODDED_FLING_SPARE_TICKS)
        .onHit((ThrownHit hit) -> {
          UUID id = entityId[0];
          if (id == null || !inFlight.containsKey(id)) {
            return;
          }
          PlayerRef thrower = host().player(ownerId);
          if (thrower != null) {
            try {
              rules.flingHit(thrower, hit, fling.look());
            } catch (Throwable error) {
              AdaptApi.log().error("AxeThrow fling hit listener failed", error);
            }
          }
          resolveThrow(id, hit.thrown().entity(), hit.entity(), hit.block(), true);
          hit.thrown().remove();
        })
        .build();
    Thrown flying;
    try {
      flying = ThrownPort.current().throwBlock(p, fling.block(), spawn, fling.velocity(), spec).orElse(null);
    } catch (Throwable error) {
      AdaptApi.log().error("AxeThrow failed", error);
      flying = null;
    }
    if (flying == null) {
      return false;
    }
    UUID id = flying.entity().uuid();
    entityId[0] = id;
    Id recoveryKey = recoveryKey(id);
    if (recoveryData != null) {
      try {
        p.data().set(recoveryData(recoveryKey), recoveryData);
      } catch (Throwable error) {
        flying.remove();
        AdaptApi.log().error("AxeThrow failed", error);
        return false;
      }
    }
    ThrownAxe state = new ThrownAxe(ownerId, carried, fling.damage(), fling.returns(), false, fling.recoverable(),
        recoveryKey, flightDeadline(System.nanoTime(), flightTicks), fling.strike());
    synchronized (lifecycleLock) {
      if (closing.get()) {
        flying.remove();
        if (recoveryData != null) {
          p.data().remove(recoveryKey);
        }
        return false;
      }
      inFlight.put(id, state);
      flung.put(id, new Flung(null, fling.block(), null));
    }
    rules.flingFx(p, spawn, flying.entity(), fling.block(), flightTicks);
    if (!scheduleThrowExpiry(id, flying.entity(), state)) {
      resolveThrow(id, flying.entity(), null, null, false);
    }
    return true;
  }

  private BlockDisplayRef spawnLook(PlayerRef cause, ProjectileRef ball, BlockStateRef block, int flightTicks) {
    if (block == null) {
      return null;
    }
    BlockDisplayRef look;
    try {
      look = ball.world().spawnBlockDisplay(ball.location(), block, (BlockDisplayRef display) -> {
        display.setPersistent(false);
        display.data().set(FLUNG_KEY, (byte) 1);
        display.setGravity(false);
        display.setInvulnerable(true);
        display.setSilent(true);
        display.setShadowRadius(0F);
        display.setInterpolationDuration(TUMBLE_STEP_TICKS);
        display.setTransform(tumble(0D));
      });
    } catch (Throwable error) {
      AdaptApi.log().error("AxeThrow failed", error);
      return null;
    }
    if (look == null) {
      return null;
    }
    if (!ball.addPassenger(look)) {
      look.remove();
      return null;
    }
    FxTimeline.follow(owner, ball, FxKind.AESTHETIC, cause)
        .duration(flightTicks)
        .priority(FxPriority.GAMEPLAY)
        .cullRadius(64)
        .frame((FxEmitter f, int tick, double progress) -> {
          if (tick % TUMBLE_STEP_TICKS == 0 && look.isValid()) {
            look.setTransform(tumble(tick + TUMBLE_STEP_TICKS));
            look.setInterpolationDelay(0);
          }
        })
        .start();
    return look;
  }

  /** The tumbling block's pose {@code tick} ticks into its flight: a half-size cube spinning about its own centre. */
  static Transform tumble(double tick) {
    float angle = (float) (tick * 0.45D);
    Quat spin = Quat.axisAngle(0.6F, 0.8F, 0.0F, angle);
    Vec3 centre = rotate(spin, new Vec3(-LOOK_SCALE / 2D, -LOOK_SCALE / 2D, -LOOK_SCALE / 2D));
    return new Transform(centre.add(0D, -LOOK_SCALE / 2D, 0D), spin, new Vec3(LOOK_SCALE, LOOK_SCALE, LOOK_SCALE), Quat.IDENTITY);
  }

  static Vec3 rotate(Quat q, Vec3 v) {
    Vec3 axis = new Vec3(q.x(), q.y(), q.z());
    Vec3 t = axis.cross(v).multiply(2D);
    return v.add(t.multiply(q.w())).add(axis.cross(t));
  }

  private void endFling(UUID ballId, Loc impact, boolean landed, PlayerRef thrower) {
    Flung ended = flung.remove(ballId);
    if (ended == null) {
      return;
    }
    for (EntityRef part : new EntityRef[]{ended.look(), ended.ball()}) {
      if (part != null && part.isValid()) {
        AdaptApi.scheduler().runEntity(part, () -> {
          if (part.isValid()) {
            part.remove();
          }
        });
      }
    }
    if (landed && impact != null && ended.block() != null) {
      rules.impactFx(thrower, impact, ended.block());
    }
  }

  public void close() {
    List<AxeReplacementTicket> replacements;
    List<PendingAxeDrop> drops;
    List<Map.Entry<UUID, ThrownAxe>> activeThrows;
    LIVE.remove(this);
    synchronized (lifecycleLock) {
      closing.set(true);
      blockBreakSwingGuard.clear();
      replacements = new ArrayList<>(pendingReplacements);
      pendingReplacements.clear();
      drops = new ArrayList<>(pendingDrops.values());
      activeThrows = new ArrayList<>(inFlight.entrySet());
      inFlight.clear();
    }
    for (AxeReplacementTicket replacement : replacements) {
      replacement.cancel();
    }
    for (PendingAxeDrop drop : drops) {
      drop.cancel(null);
    }
    long recoveryDeadline = System.nanoTime()
        + TimeUnit.MILLISECONDS.toNanos(SHUTDOWN_RECOVERY_MILLIS);
    for (PendingAxeDrop drop : drops) {
      long remainingNanos = recoveryDeadline - System.nanoTime();
      if (remainingNanos <= 0L || !drop.awaitResolution(remainingNanos)) {
        if (!drop.persistFallback()) {
          AdaptApi.log().error("Failed to journal a reserved thrown axe during shutdown.", null);
        }
      }
    }
    for (Map.Entry<UUID, ThrownAxe> entry : activeThrows) {
      UUID projectileId = entry.getKey();
      ThrownAxe thrown = entry.getValue();
      ProjectileReplacements.unregister(projectileId);
      removeProjectile(projectileId);
      retireModded(projectileId);
      endFling(projectileId, null, false, null);
      recoverRetiredAxe(thrown);
    }
  }

  /** Throws on a left-click in the air, unless that click was the swing that just broke a block. */
  public void interact(PlayerInteractEvent e) {
    if (!isThrowInteraction(e.action(), e.hand())) {
      if (e.action() == InteractAction.LEFT_CLICK_BLOCK
          && (e.hand() == null || e.hand() == Hand.MAIN_HAND)) {
        blockBreakSwingGuard.clear(e.player().uuid());
      }
      return;
    }

    PlayerRef p = e.player();
    if (blockBreakSwingGuard.consume(p.uuid(), p.ticksLived()) || yielded(p)) {
      return;
    }

    if (!BindingRoute.inputOn(owner, p, AxePreferences.SNEAK) || p.isSneaking()) {
      owner.withAdaptedPlayer(p, () -> throwAxe(p));
    }
  }

  /**
   * Skips the throw gesture while {@code when} holds for the player, on every throw ability, so an ability that uses
   * the same click can take it; the skipped click starts no cooldown. A null {@code when} removes {@code owner}'s rule.
   */
  public static void yieldTo(Id owner, @Nullable Predicate<PlayerRef> when) {
    if (when == null) {
      YIELDS.remove(owner);
    } else {
      YIELDS.put(owner, when);
    }
  }

  private static boolean yielded(PlayerRef p) {
    for (Predicate<PlayerRef> when : YIELDS.values()) {
      if (when.test(p)) {
        return true;
      }
    }
    return false;
  }

  /** Whether {@code player} was sneaking when they threw the axe riding {@code projectile}, while it is away. */
  public static boolean thrownSneaking(UUID player, UUID projectile) {
    return player.equals(SNEAK_THROWS.get(projectile));
  }

  /** Whether one of {@code player}'s thrown axes is still away, on any throw ability. */
  public static boolean inFlight(UUID player) {
    for (AxeThrow throwing : LIVE) {
      for (ThrownAxe thrown : throwing.inFlight.values()) {
        if (thrown.ownerId().equals(player)) {
          return true;
        }
      }
    }
    return false;
  }

  /** Ends the player's throw cooldown on this ability, with its HUD glyph and the thrown axe's item cooldown. */
  public void clearCooldown(PlayerRef p) {
    UUID id = p.uuid();
    cooldowns.clear(id);
    gateMillis.remove(id);
    HudStatus.clear(id, owner, HudGlyph.COOLDOWN);
    Id axe = gateAxes.remove(id);
    if (axe != null) {
      p.setCooldown(axe, 0);
    }
  }

  /** True once for the swing that just broke a block, so that swing does not also throw. */
  public boolean consumeBreakSwing(PlayerRef p) {
    return blockBreakSwingGuard.consume(p.uuid(), p.ticksLived());
  }

  /** Remembers that the player's swing broke a block, so the same swing does not also throw. */
  public void blockBroken(PlayerRef p) {
    blockBreakSwingGuard.mark(p.uuid(), p.ticksLived());
  }


  private void throwAxe(PlayerRef p) {
    launch(p, p.inventory().heldSlot(), p.eyeLocation().direction(), null, null, true, false);
  }

  /**
   * Throws the axe in {@code sourceSlot} along {@code direction} as a full throw of this ability: its own damage,
   * landing, durability and return, back into that slot while it is empty (the inventory otherwise, or dropped where
   * the throw lands on death, quit or a world change). It skips this ability's throw cooldown and starts none; unless
   * {@code skipItemCooldown}, an axe type on item cooldown is refused and the throw sets that cooldown. False when the
   * slot holds no axe, the player lacks this ability or nothing flew.
   */
  public boolean throwFrom(PlayerRef player, int sourceSlot, Vec3 direction, boolean skipItemCooldown) {
    return launch(player, sourceSlot, direction, null, null, false, skipItemCooldown);
  }

  /**
   * Throws the held {@code item}, any item (a pickaxe included), along the look through the stamped path with
   * {@code toss}: it returns to its slot or drops where it lands, across quits, crashes and shutdowns, never duplicated.
   * A creature it may strike takes {@code toss.damage()}, then {@code onHit} runs on that creature's thread; a block hit
   * or a spent flight runs {@code onHit} on the impact's thread. This ability's landing, hit rules and throw cooldown do
   * not run; the item cooldown of {@code toss.cooldownMillis()} does. False when the main hand holds another type.
   */
  public boolean throwItem(PlayerRef p, ItemRef item, Toss toss, BiConsumer<PlayerRef, ItemHit> onHit) {
    ItemRef hand = p.inventory().mainHand();
    if (item == null || item.isEmpty() || hand == null || hand.isEmpty() || !hand.type().equals(item.type())) {
      return false;
    }
    return launch(p, p.inventory().heldSlot(), p.eyeLocation().direction(), toss, onHit, false, false);
  }

  /**
   * Throws a spare: {@code look} flies this ability's throw at {@code damageScale} of its damage, and its landing reads
   * the same scale through {@link #smashScale}; it crumbles where it lands. Nothing leaves the inventory, so there is
   * no item, no pickup, no recovery stamp and no return. False when the player lacks this ability or nothing flew.
   */
  public boolean throwSpare(PlayerRef player, ItemRef look, double damageScale) {
    if (closing.get() || look == null || look.isEmpty() || inFlight.size() >= MAX_IN_FLIGHT) {
      return false;
    }
    int level = owner.getActiveLevel(player);
    if (level <= 0) {
      return false;
    }
    double scale = Math.max(0D, damageScale);
    Toss toss = rules.toss(level, look.type());
    Loc eye = player.eyeLocation();
    Vec3 dir = eye.direction().normalize();
    Loc spawn = eye.add(dir.multiply(0.6D));
    Vec3 velocity = dir.multiply(toss.speed());
    int flightTicks = Math.max(1, toss.flightTicks());
    ItemRef shown = look.copyWithAmount(1);
    UUID ownerId = player.uuid();
    long deadline = flightDeadline(System.nanoTime(), flightTicks);
    if (ThrownPort.current().available()) {
      UUID[] entityId = new UUID[1];
      Thrown flying = flyModded(player, shown, spawn, velocity, DEFAULT_SHAPE, flightTicks, true, 0, entityId);
      if (flying == null) {
        return false;
      }
      UUID id = flying.entity().uuid();
      entityId[0] = id;
      ThrownAxe state = spare(ownerId, shown, toss.damage() * scale, recoveryKey(id), deadline);
      synchronized (lifecycleLock) {
        if (closing.get()) {
          flying.remove();
          return false;
        }
        SPARES.put(id, scale);
        inFlight.put(id, state);
        moddedInFlight.put(id, flying);
        MODDED_AXES.put(id, ownerId);
        MODDED_TYPES.put(id, shown.type());
      }
      steer(id, flying.entity(), ownerId, flying);
      if (!scheduleThrowExpiry(id, flying.entity(), state)) {
        resolveThrow(id, flying.entity(), null, null, false);
      }
      return true;
    }
    ProjectileRef ball = spawnSnowball(player, shown, spawn, velocity);
    if (ball == null) {
      return false;
    }
    UUID id = ball.uuid();
    ThrownAxe state = spare(ownerId, shown, toss.damage() * scale, recoveryKey(id), deadline);
    SPARES.put(id, scale);
    if (!registerThrow(ball, state)) {
      SPARES.remove(id);
      ball.remove();
      return false;
    }
    rules.launchFx(player, spawn, dir, ball, flightTicks);
    steer(id, ball, ownerId, null);
    if (!scheduleThrowExpiry(id, ball, state)) {
      resolveThrow(id, ball, null, null, false);
    }
    return true;
  }

  private static ThrownAxe spare(UUID ownerId, ItemRef look, double damage, Id recoveryKey, long deadline) {
    return new ThrownAxe(ownerId, look, damage, false, false, false, recoveryKey, deadline, null, false, -1, null);
  }

  /**
   * The share of its landing a throw's owner deals for the axe riding {@code axe}: a spare's damage scale while its
   * landing runs, 1 for every other throw.
   */
  public static double smashScale(UUID axe) {
    return SPARES.getOrDefault(axe, 1D);
  }

  private boolean launch(PlayerRef p, int slot, Vec3 direction, @Nullable Toss given,
                         @Nullable BiConsumer<PlayerRef, ItemHit> impact, boolean gesture, boolean skipItemCooldown) {
    if (closing.get() || inFlight.size() >= MAX_IN_FLIGHT || direction == null || direction.lengthSquared() <= 1.0E-9D) {
      return false;
    }
    PlayerInventoryRef inventory = p.inventory();
    boolean held = slot == inventory.heldSlot();
    if (!held && (slot < 0 || slot >= inventory.size())) {
      return false;
    }
    ItemRef stack = held ? inventory.mainHand() : inventory.item(slot);
    if (stack == null || stack.isEmpty() || (given == null && !ItemKinds.isAxe(stack))) {
      return false;
    }

    Toss toss = given;
    if (toss == null) {
      int level = owner.getActiveLevel(p);
      if (level <= 0) {
        return false;
      }
      toss = rules.toss(level, stack.type());
    }

    UUID id = p.uuid();
    long cooldown = toss.cooldownMillis();
    if (gesture && !cooldowns.isReady(id, gateMillis.getOrDefault(id, cooldown))) {
      return false;
    }
    if (!gesture && !skipItemCooldown && p.cooldownTicks(stack.type()) > 0) {
      return false;
    }

    // Decide once on the thrower's thread. The projectile may land in a different region.
    ThrowShape shape = DEFAULT_SHAPE;
    for (ThrowShaper shaper : THROW_SHAPERS.values()) {
      shape = shaper.shape(p, shape);
    }
    ItemOps items = items();
    ItemRef consumedAxe = stack.copyWithAmount(1);
    ItemRef thrown = consumedAxe.copy();
    boolean broken = applyThrowDurability(thrown, toss.durabilityCost());

    AtomicBoolean defaultConsumed = new AtomicBoolean();
    if (!owner.payItemCost(p, "throw", items.create(stack.type()), 1, () -> {
      ItemRef left = items.empty();
      if (stack.amount() > 1) {
        stack.setAmount(stack.amount() - 1);
        left = stack;
      }
      if (held) {
        inventory.setMainHand(left);
      } else {
        inventory.setItem(slot, left);
      }
      defaultConsumed.set(true);
      return true;
    })) {
      return false;
    }

    int returnSlot = gesture ? -1 : slot;
    boolean recoverable = isRecoverableThrow(defaultConsumed.get(), broken);
    byte[] recoveryData = null;
    if (recoverable) {
      try {
        recoveryData = items.serialize(thrown);
      } catch (Throwable error) {
        deliverAxe(p, consumedAxe, returnSlot);
        rules.returnFx(p);
        AdaptApi.log().warn("Failed to prepare durable recovery for a thrown axe owned by " + p.name() + ".");
        AdaptApi.log().error("AxeThrow failed", error);
        return false;
      }
    }

    Loc eye = p.eyeLocation();
    Vec3 dir = direction.normalize();
    Loc spawn = eye.add(dir.multiply(0.6D));
    int pierces = impact == null ? Math.max(0, rules.pierces(p)) : 0;
    Launching launching = new Launching(thrown, consumedAxe, defaultConsumed.get(), broken, recoverable, recoveryData,
        toss, spawn, dir, shape, slot, returnSlot, impact, gesture, skipItemCooldown, pierces);
    if (ThrownPort.current().available()) {
      return throwModded(p, launching);
    }
    ProjectileRef ball = spawnSnowball(p, thrown, spawn, dir.multiply(toss.speed()));
    if (ball == null) {
      if (defaultConsumed.get()) {
        deliverAxe(p, consumedAxe, returnSlot);
        rules.returnFx(p);
      }
      AdaptApi.log().error("Failed to spawn a thrown axe for " + p.uuid() + ".", null);
      return false;
    }

    UUID ballId = ball.uuid();
    Id recoveryKey = recoveryKey(ballId);
    if (recoveryData != null) {
      try {
        p.data().set(recoveryData(recoveryKey), recoveryData);
      } catch (Throwable error) {
        ball.remove();
        deliverAxe(p, consumedAxe, returnSlot);
        rules.returnFx(p);
        AdaptApi.log().warn("Failed to persist durable recovery for a thrown axe owned by " + p.name() + ".");
        AdaptApi.log().error("AxeThrow failed", error);
        return false;
      }
    }
    int flightTicks = Math.max(1, toss.flightTicks());
    ThrownAxe state = new ThrownAxe(id, thrown, toss.damage(), toss.returns(), defaultConsumed.get() && broken,
        recoverable, recoveryKey, flightDeadline(System.nanoTime(), flightTicks), itemStrike(ballId, toss, impact),
        !shape.whirl(), returnSlot, impact);
    if (!registerThrow(ball, state)) {
      ball.remove();
      recoverRetiredAxe(state);
      return false;
    }
    launched(p, ballId, recoveryKey, launching);
    if (!state.quiet()) {
      rules.launchFx(p, spawn, dir, ball, flightTicks);
    }
    steer(ballId, ball, id, null);
    if (!scheduleThrowExpiry(ballId, ball, state)) {
      resolveThrow(ballId, ball, null, null, false);
    }
    return true;
  }

  /** Everything one throw decided on the thrower's thread before it flies. */
  private record Launching(ItemRef thrown, ItemRef consumedAxe, boolean defaultConsumed, boolean broken,
                           boolean recoverable, @Nullable byte[] recoveryData, Toss toss, Loc spawn, Vec3 direction,
                           ThrowShape shape, int sourceSlot, int returnSlot,
                           @Nullable BiConsumer<PlayerRef, ItemHit> impact, boolean gesture, boolean skipItemCooldown,
                           int pierces) {
  }

  /** Bookkeeping once a throw flies: cooldowns, the return slot, the pierce count and the owner's launch rules. */
  private void launched(PlayerRef p, UUID axe, Id recoveryKey, Launching launching) {
    Id type = launching.thrown().type();
    long cooldown = launching.toss().cooldownMillis();
    if (launching.gesture()) {
      startGate(p, type, cooldown);
    } else if (!launching.skipItemCooldown() && cooldown > 0L) {
      p.setCooldown(type, (int) Math.max(1L, cooldown / 50L));
    }
    if (launching.returnSlot() >= 0) {
      RETURN_SLOTS.put(recoveryKey, launching.returnSlot());
    }
    if (launching.pierces() > 0) {
      piercing.put(axe, new Pierce(launching.pierces()));
    }
    if (p.isSneaking()) {
      SNEAK_THROWS.put(axe, p.uuid());
    }
    if (launching.impact() == null) {
      rules.thrown(p);
      rules.launched(p, axe, launching.direction(), launching.sourceSlot());
    }
  }

  /** The strike of a {@link #throwItem} throw: its damage, then the caller's hit. */
  private static @Nullable Strike itemStrike(UUID axe, Toss toss, @Nullable BiConsumer<PlayerRef, ItemHit> impact) {
    if (impact == null) {
      return null;
    }
    return (PlayerRef owner, LivingRef target, Loc at) -> {
      if (toss.damage() > 0D) {
        AbilityDamage.deal(target, toss.damage(), owner);
      }
      impact.accept(owner, new ItemHit(axe, at, target, null));
    };
  }

  private @Nullable ProjectileRef spawnSnowball(PlayerRef shooter, ItemRef look, Loc at, Vec3 velocity) {
    try {
      EntityRef spawned = at.world().spawn(SNOWBALL, at, (EntityRef entity) -> {
        if (entity instanceof ProjectileRef snowball) {
          snowball.setItem(look.copy());
          snowball.setShooter(shooter);
          snowball.setVelocity(velocity);
        }
      });
      if (spawned instanceof ProjectileRef projectile) {
        return projectile;
      }
      if (spawned != null) {
        spawned.remove();
      }
    } catch (Throwable error) {
      AdaptApi.log().error("AxeThrow failed", error);
    }
    return null;
  }

  private boolean registerThrow(ProjectileRef ball, ThrownAxe thrown) {
    synchronized (lifecycleLock) {
      if (closing.get()) {
        return false;
      }
      UUID projectileId = ball.uuid();
      inFlight.put(projectileId, thrown);
      ProjectileReplacements.register(
          ball,
          source -> beginRicochetReplacement(source, thrown)
      );
      return true;
    }
  }

  private ProjectileReplacements.Ticket beginRicochetReplacement(
      ProjectileRef source,
      ThrownAxe thrown
  ) {
    synchronized (lifecycleLock) {
      UUID projectileId = source.uuid();
      if (closing.get() || !isSnowball(source)
          || !inFlight.remove(projectileId, thrown)) {
        return null;
      }

      Loc impact = safeLocation(source);
      AxeReplacementTicket replacement = new AxeReplacementTicket(thrown, impact);
      pendingReplacements.add(replacement);
      return replacement;
    }
  }

  private boolean scheduleThrowExpiry(UUID projectileId, EntityRef ball, ThrownAxe thrown) {
    long remainingTicks = remainingFlightTicks(thrown.expiresAtNanos(), System.nanoTime());
    if (remainingTicks <= 0L) {
      return false;
    }
    try {
      return AdaptApi.scheduler().runEntity(
          ball,
          () -> resolveThrow(projectileId, ball, null, null, false),
          (int) Math.min(Integer.MAX_VALUE, remainingTicks)
      );
    } catch (Throwable error) {
      AdaptApi.log().error("Failed to schedule thrown axe expiry for " + projectileId + ".", null);
      AdaptApi.log().error("AxeThrow failed", error);
      return false;
    }
  }

  private void retireThrow(UUID ballId, Loc impact, EntityRemoveEvent.Cause cause) {
    ProjectileReplacements.unregister(ballId);
    SNEAK_THROWS.remove(ballId);
    piercing.remove(ballId);
    ThrownAxe thrown = inFlight.remove(ballId);
    if (thrown == null) {
      // A resolved throw drops its own snowball while its landing, a tick later, still needs its scale and return.
      return;
    }
    SPARES.remove(ballId);

    boolean wasFlung = flung.containsKey(ballId);
    endFling(ballId, impact, false, null);
    if (wasFlung && cause == EntityRemoveEvent.Cause.UNLOAD) {
      recoverRetiredAxe(thrown);
      return;
    }
    finishThrow(impact, thrown);
  }

  public void projectileHit(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    if (!isSnowball(ball) || !inFlight.containsKey(ball.uuid())) {
      return;
    }
    Pierce pierce = piercing.get(ball.uuid());
    if (pierce != null && e.hitEntity() != null && pierce.struck.contains(e.hitEntity().uuid())) {
      return;
    }
    resolveThrow(ball.uuid(), ball, e.hitEntity(), e.hitBlock(), true);
  }

  /**
   * Lets a throw with pierces left pass through the creature {@code e} reports: the creature takes the hit and the
   * event is cancelled so the axe flies on. Call it before {@link #projectileHit}, at a priority that may cancel.
   */
  public void pierce(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    if (e.hitEntity() instanceof LivingRef target && isSnowball(ball) && inFlight.containsKey(ball.uuid())
        && pierceThrough(ball.uuid(), target, safeLocation(ball))) {
      e.setCancelled(true);
    }
  }

  /** True when the throw passes through {@code target}: a pierce it spends now, or one it already spent on it. */
  private boolean pierceThrough(UUID axe, LivingRef target, @Nullable Loc at) {
    Pierce pierce = piercing.get(axe);
    if (pierce == null) {
      return false;
    }
    if (pierce.struck.contains(target.uuid())) {
      return true;
    }
    if (pierce.left.getAndUpdate((int left) -> Math.max(0, left - 1)) <= 0) {
      return false;
    }
    pierce.struck.add(target.uuid());
    ThrownAxe thrown = inFlight.get(axe);
    PlayerRef thrower = thrown == null ? null : host().player(thrown.ownerId());
    if (thrower != null) {
      AdaptApi.scheduler().runEntity(target, () -> prepareThrowHit(target, thrower, thrown,
          new RangedRicochetBolt.RicochetImpact(0, 0D), at));
    }
    return true;
  }

  public void entityRemoved(EntityRemoveEvent e) {
    if (isSnowball(e.entity())) {
      retireThrow(e.entity().uuid(), safeLocation(e.entity()), e.cause());
    }
  }

  public void entityDamaged(EntityDamageByEntityEvent e) {
    ThrowDamageAttempt attempt = landingAttempt(e);
    if (attempt != null) {
      attempt.resolve(isSuccessfulDamageEvent(true, e.isCancelled(), e.finalDamage()));
    }
  }

  /** Whether {@code e} is the damage of an axe this ability is landing right now, going out or coming back. */
  public boolean isThrowDamage(EntityDamageByEntityEvent e) {
    return landingAttempt(e) != null;
  }

  private @Nullable ThrowDamageAttempt landingAttempt(EntityDamageByEntityEvent e) {
    Deque<ThrowDamageAttempt> active = damageAttempts.get();
    ThrowDamageAttempt attempt = active == null ? null : active.peekLast();
    if (attempt == null || !sameEntity(e.damager(), attempt.owner()) || !sameEntity(e.entity(), attempt.target())) {
      return null;
    }
    return attempt;
  }

  public void entityDied(EntityDeathEvent e) {
    Deque<ThrowDamageAttempt> active = damageAttempts.get();
    if (active == null) {
      return;
    }
    ThrowDamageAttempt attempt = active.peekLast();
    if (attempt != null && sameEntity(e.entity(), attempt.target())) {
      attempt.markKilled();
    }
  }

  private void resolveThrow(UUID ballId, EntityRef ball, @Nullable EntityRef hit, @Nullable BlockRef block,
                            boolean landed) {
    ProjectileReplacements.unregister(ballId);
    SNEAK_THROWS.remove(ballId);
    piercing.remove(ballId);
    ThrownAxe thrown = inFlight.remove(ballId);
    Thrown flying = moddedInFlight.remove(ballId);
    if (thrown == null) {
      SPARES.remove(ballId);
      return;
    }

    Loc impact = safeLocation(ball);
    PlayerRef thrower = host().player(thrown.ownerId());
    RangedRicochetBolt.RicochetImpact ricochet = ball instanceof ProjectileRef projectile
        ? RangedRicochetBolt.impactOf(projectile) : new RangedRicochetBolt.RicochetImpact(0, 0D);
    boolean spare = SPARES.containsKey(ballId);
    LivingRef struck = hit instanceof LivingRef living ? living : null;

    if (struck != null && thrower != null) {
      AdaptApi.scheduler().runEntity(struck, () -> prepareThrowHit(struck, thrower, thrown, ricochet, impact));
    }
    BiConsumer<PlayerRef, ItemHit> onHit = thrown.impact();
    boolean homeward = thrower != null && impact != null && onHit == null && thrown.returns() && thrown.recoverable()
        && !thrown.broken();
    PendingReturn pendingReturn = homeward ? pendingReturn(thrower, ballId, impact, struck, landed) : null;
    if (onHit != null) {
      if (struck == null && thrower != null && impact != null) {
        AdaptApi.scheduler().runAt(impact, () -> onHit.accept(thrower, new ItemHit(ballId, impact, null, block)));
      }
      SPARES.remove(ballId);
    } else if (landed && thrower != null && impact != null) {
      boolean scheduled = AdaptApi.scheduler().runAt(impact, () -> {
        try {
          rules.landed(thrower, ballId, impact, thrown.quiet());
        } finally {
          SPARES.remove(ballId);
        }
        if (spare) {
          rules.breakFx(thrower, impact);
        }
      });
      if (!scheduled) {
        SPARES.remove(ballId);
      }
    } else {
      SPARES.remove(ballId);
      if (spare && thrower != null && impact != null) {
        rules.breakFx(thrower, impact);
      }
    }
    endFling(ballId, impact, landed, thrower);

    if (thrower != null && impact != null && onHit == null && !spare && thrown.recoverable() && !thrown.broken()
        && !RELAYS.isEmpty()) {
      Relay relay = relayFor(thrower, ball, thrown.axe(), impact, struck);
      if (relay != null && relaunch(thrower, thrown, relay)) {
        PENDING_RETURNS.remove(ballId);
        if (flying != null) {
          flying.remove();
          forgetModded(ballId);
        }
        if (ball.isValid()) {
          ball.remove();
        }
        return;
      }
    }
    if (pendingReturn != null) {
      startReturn(pendingReturn, impact);
    }

    if (flying != null && thrower != null && impact != null && thrown.returns() && thrown.recoverable()
        && !thrown.broken() && flying.active()) {
      flyHome(flying, thrower, impact, thrown);
      return;
    }
    if (flying != null && thrower != null && thrown.recoverable() && flying.active()
        && thrower.data().get(recoveryData(thrown.recoveryKey())) == null) {
      flyBack(flying, thrower, ballId);
      return;
    }
    if (flying != null && thrower != null && impact != null && landed && hit == null && !thrown.returns()
        && thrown.recoverable() && !thrown.broken() && flying.active()) {
      stick(flying, thrower, impact, thrown, 0);
      return;
    }
    if (flying != null) {
      flying.remove();
      forgetModded(ballId);
    }
    if (ball.isValid()) {
      ball.remove();
    }

    finishThrow(impact, thrown);
  }

  /**
   * Lets {@code handler} relay throws on from their impacts instead of returning them: the same stamped stack flies
   * on as the same throw, with its damage, landing and recovery, and comes home once no handler relays it again.
   * Registering again under {@code key} replaces the earlier handler; null removes it.
   */
  public static void onImpact(Id key, @Nullable ImpactHandler handler) {
    if (handler == null) {
      RELAYS.remove(key);
    } else {
      RELAYS.put(key, handler);
    }
  }

  private static @Nullable Relay relayFor(PlayerRef owner, EntityRef axe, ItemRef item, Loc at, @Nullable LivingRef hit) {
    for (ImpactHandler handler : RELAYS.values()) {
      try {
        Relay relay = handler.take(owner, axe, item.copy(), at, hit);
        if (relay != null) {
          return relay;
        }
      } catch (Throwable error) {
        AdaptApi.log().error("AxeThrow relay failed", error);
      }
    }
    return null;
  }

  /** Flies the same throw on from a relay; false leaves it to return as usual. */
  private boolean relaunch(PlayerRef thrower, ThrownAxe thrown, Relay relay) {
    Loc from = relay.from();
    if (closing.get() || from == null || from.world() == null || relay.velocity() == null
        || relay.velocity().lengthSquared() <= 1.0E-9D) {
      return false;
    }
    int flightTicks = Math.max(1, relay.flightTicks());
    ThrownAxe next = thrown.relaunched(flightDeadline(System.nanoTime(), flightTicks));
    if (ThrownPort.current().available()) {
      UUID[] entityId = new UUID[1];
      Thrown flying = flyModded(thrower, thrown.axe(), from, relay.velocity(), DEFAULT_SHAPE, flightTicks,
          next.returns(), 0, entityId);
      if (flying == null) {
        return false;
      }
      UUID id = flying.entity().uuid();
      entityId[0] = id;
      synchronized (lifecycleLock) {
        if (closing.get()) {
          flying.remove();
          return false;
        }
        inFlight.put(id, next);
        moddedInFlight.put(id, flying);
        MODDED_AXES.put(id, thrown.ownerId());
        MODDED_TYPES.put(id, thrown.axe().type());
      }
      if (!scheduleThrowExpiry(id, flying.entity(), next)) {
        resolveThrow(id, flying.entity(), null, null, false);
      }
      return true;
    }
    ProjectileRef ball = spawnSnowball(thrower, thrown.axe(), from, relay.velocity());
    if (ball == null) {
      return false;
    }
    if (!registerThrow(ball, next)) {
      ball.remove();
      return false;
    }
    if (!scheduleThrowExpiry(ball.uuid(), ball, next)) {
      resolveThrow(ball.uuid(), ball, null, null, false);
    }
    return true;
  }

  /**
   * Hears every returning throw as it starts home, on the thrower's thread, with the creature it struck directly and,
   * for an owner whose landing reports its victims, the creatures that landing struck. Registering again under
   * {@code key} replaces the earlier listener; null removes it.
   */
  public static void onReturn(Id key, @Nullable BiConsumer<PlayerRef, ReturnStart> listener) {
    if (listener == null) {
      RETURN_LISTENERS.remove(key);
    } else {
      RETURN_LISTENERS.put(key, listener);
    }
  }

  /**
   * Reports the creatures the landing of the throw riding {@code axe} struck, which releases its {@link #onReturn}
   * call; owners whose {@link Rules#reportsLanding} is true call it once their landing resolves.
   */
  public static void landingResolved(UUID axe, List<LivingRef> struck) {
    PendingReturn pending = PENDING_RETURNS.remove(axe);
    if (pending != null) {
      publishReturn(pending, struck);
    }
  }

  /**
   * The return of a throw headed home, waiting in {@link #PENDING_RETURNS} for its landing's report when the owner
   * gives one; registered before the landing runs, which may resolve at once. Null without return listeners.
   */
  private @Nullable PendingReturn pendingReturn(PlayerRef thrower, UUID axe, Loc impact, @Nullable LivingRef hit,
                                                boolean landed) {
    if (RETURN_LISTENERS.isEmpty()) {
      return null;
    }
    List<LivingRef> direct = hit != null && isEligibleThrowTarget(hit, thrower.uuid()) ? List.of(hit) : List.of();
    PendingReturn pending = new PendingReturn(thrower, axe, impact, direct, landed && rules.reportsLanding());
    if (pending.awaitsLanding()) {
      PENDING_RETURNS.put(axe, pending);
    }
    return pending;
  }

  private void startReturn(PendingReturn pending, Loc impact) {
    if (!pending.awaitsLanding()) {
      publishReturn(pending, List.of());
      return;
    }
    UUID axe = pending.projectile();
    if (PENDING_RETURNS.get(axe) == pending
        && !AdaptApi.scheduler().runAt(impact, () -> landingResolved(axe, List.of()), LANDING_WAIT_TICKS)) {
      landingResolved(axe, List.of());
    }
  }

  private static void publishReturn(PendingReturn pending, List<LivingRef> landing) {
    List<LivingRef> struck = new ArrayList<>(pending.direct());
    Set<UUID> seen = new HashSet<>();
    for (LivingRef target : pending.direct()) {
      seen.add(target.uuid());
    }
    for (LivingRef target : landing) {
      if (target != null && seen.add(target.uuid())) {
        struck.add(target);
      }
    }
    ReturnStart start = new ReturnStart(pending.projectile(), pending.from(), struck);
    PlayerRef owner = pending.owner();
    Runnable notify = () -> {
      for (BiConsumer<PlayerRef, ReturnStart> listener : RETURN_LISTENERS.values()) {
        try {
          listener.accept(owner, start);
        } catch (Throwable error) {
          AdaptApi.log().error("AxeThrow return listener failed", error);
        }
      }
    };
    if (AdaptApi.scheduler().owns(owner)) {
      notify.run();
    } else {
      AdaptApi.scheduler().runEntity(owner, notify);
    }
  }

  /**
   * Homes every throw on the target {@code steer} names, on the snowball and the modded paths alike, turning it at
   * most {@link Steer#degreesPerTick} a tick and never toward a target behind a block; when several steers name a
   * target the sharpest turn wins. Registering again under {@code owner} replaces the earlier steer; null removes it.
   */
  public static void steer(Id owner, @Nullable Steer steer) {
    if (steer == null) {
      STEERS.remove(owner);
    } else {
      STEERS.put(owner, steer);
    }
  }

  private void steer(UUID axe, EntityRef flying, UUID ownerId, @Nullable Thrown modded) {
    if (STEERS.isEmpty()) {
      return;
    }
    AdaptApi.scheduler().runEntity(flying, () -> steerStep(axe, flying, ownerId, modded), 1);
  }

  private void steerStep(UUID axe, EntityRef flying, UUID ownerId, @Nullable Thrown modded) {
    if (STEERS.isEmpty() || !inFlight.containsKey(axe) || !flying.isValid()) {
      return;
    }
    PlayerRef thrower = host().player(ownerId);
    if (thrower == null || !thrower.isOnline()) {
      return;
    }
    EntityRef target = null;
    double turn = 0D;
    for (Steer steer : STEERS.values()) {
      try {
        EntityRef candidate = steer.target(thrower, axe);
        double degrees = candidate == null ? 0D : steer.degreesPerTick(thrower);
        if (candidate != null && degrees > turn) {
          target = candidate;
          turn = degrees;
        }
      } catch (Throwable error) {
        AdaptApi.log().error("AxeThrow steer failed", error);
      }
    }
    Vec3 steered = target == null ? null : steered(flying, target, turn);
    if (steered != null) {
      if (modded != null) {
        modded.redirect(steered);
      } else {
        flying.setVelocity(steered);
      }
    }
    AdaptApi.scheduler().runEntity(flying, () -> steerStep(axe, flying, ownerId, modded), 1);
  }

  /** The velocity of {@code flying} turned toward {@code target}'s middle, or null when it may not turn. */
  private static @Nullable Vec3 steered(EntityRef flying, EntityRef target, double degrees) {
    Loc at = flying.location();
    Loc aim = target.isValid() ? target.location() : null;
    if (at == null || aim == null || at.world() == null || aim.world() == null
        || !at.world().uid().equals(aim.world().uid())) {
      return null;
    }
    Vec3 from = at.position();
    Vec3 toward = aim.position().add(0D, target.height() * 0.5D, 0D).subtract(from);
    double distance = toward.length();
    Vec3 velocity = flying.velocity();
    if (distance <= 1.0E-6D || velocity.lengthSquared() <= 1.0E-9D
        || at.world().rayTraceBlock(from, toward.multiply(1D / distance), distance, false) != null) {
      return null;
    }
    return turn(velocity, toward, degrees);
  }

  /** {@code velocity} turned toward {@code toward} by at most {@code maxDegrees}, keeping its speed. */
  static Vec3 turn(Vec3 velocity, Vec3 toward, double maxDegrees) {
    double speed = velocity.length();
    if (speed <= 1.0E-9D || toward.lengthSquared() <= 1.0E-12D || maxDegrees <= 0D) {
      return velocity;
    }
    Vec3 from = velocity.multiply(1D / speed);
    Vec3 to = toward.normalize();
    double angle = Math.acos(Math.max(-1D, Math.min(1D, from.dot(to))));
    double limit = Math.toRadians(maxDegrees);
    if (angle <= limit) {
      return to.multiply(speed);
    }
    Vec3 axis = from.cross(to);
    if (axis.lengthSquared() <= 1.0E-12D) {
      axis = Math.abs(from.y()) < 0.9D ? from.cross(new Vec3(0D, 1D, 0D)) : from.cross(new Vec3(1D, 0D, 0D));
    }
    axis = axis.normalize();
    Vec3 rotated = from.multiply(Math.cos(limit)).add(axis.cross(from).multiply(Math.sin(limit)))
        .add(axis.multiply(axis.dot(from) * (1D - Math.cos(limit))));
    return rotated.normalize().multiply(speed);
  }

  /**
   * Flies {@code look} as a display only from the player's eyes onto {@code target} at {@code speed} blocks a tick and
   * back to the player along the same line: nothing leaves the inventory and nothing is spawned but the display. A
   * block in the way turns it home; reaching the target runs {@code onHit} once on the target's thread. It turns home
   * after {@value #DISPLAY_FLIGHT_TICKS} ticks out, and its display is never saved.
   */
  public static void displayFlight(Adaptation<?> owner, PlayerRef player, ItemRef look, LivingRef target, double speed,
                                   Consumer<LivingRef> onHit) {
    double step = Math.max(0.1D, speed);
    Loc eye = player.eyeLocation();
    DisplayRig rig = look == null || look.isEmpty() ? null
        : DisplayRig.open(owner, eye, 64D, DISPLAY_FLIGHT_TICKS * 2 + 4, FxKind.AESTHETIC, player,
            (PlayerRef viewer) -> true);
    ItemDisplayRef shown = rig == null ? null : rig.item(look, flightPose(Vec3.ZERO, 0), Billboard.FIXED, null);
    if (rig != null) {
      rig.reveal();
    }
    DisplayFlight flight = new DisplayFlight(player, target, step, onHit, rig, shown, eye.position());
    if (!AdaptApi.scheduler().runEntity(player, flight::step, 1)) {
      flight.end();
    }
  }

  static Transform flightPose(Vec3 offset, int tick) {
    Quat spin = Quat.axisAngle(0F, 0F, 1F, (float) (tick * Math.PI / 3D));
    return new Transform(offset, spin, new Vec3(0.75D, 0.75D, 0.75D), Quat.IDENTITY);
  }

  /** One display flight, stepped on the player's thread. */
  private static final class DisplayFlight {
    private final PlayerRef player;
    private final LivingRef target;
    private final double speed;
    private final Consumer<LivingRef> onHit;
    private final @Nullable DisplayRig rig;
    private final @Nullable ItemDisplayRef shown;
    private Vec3 position;
    private boolean home;
    private int tick;

    private DisplayFlight(PlayerRef player, LivingRef target, double speed, Consumer<LivingRef> onHit,
                          @Nullable DisplayRig rig, @Nullable ItemDisplayRef shown, Vec3 position) {
      this.player = player;
      this.target = target;
      this.speed = speed;
      this.onHit = onHit;
      this.rig = rig;
      this.shown = shown;
      this.position = position;
    }

    private void step() {
      tick++;
      if (!player.isOnline() || player.isDead() || tick > DISPLAY_FLIGHT_TICKS * 2) {
        end();
        return;
      }
      WorldRef world = player.world();
      if (home) {
        Vec3 to = player.eyeLocation().position().subtract(position);
        if (to.length() <= speed) {
          end();
          return;
        }
        position = position.add(to.normalize().multiply(speed));
      } else {
        Loc aim = target.isValid() && !target.isDead() ? target.location() : null;
        if (aim == null || aim.world() == null || !aim.world().uid().equals(world.uid()) || tick > DISPLAY_FLIGHT_TICKS) {
          home = true;
        } else {
          Vec3 to = aim.position().add(0D, target.height() * 0.5D, 0D).subtract(position);
          double distance = to.length();
          if (distance <= speed + target.width() * 0.5D) {
            position = position.add(to);
            home = true;
            LivingRef struck = target;
            AdaptApi.scheduler().runEntity(struck, () -> {
              try {
                onHit.accept(struck);
              } catch (Throwable error) {
                AdaptApi.log().error("AxeThrow display flight hit failed", error);
              }
            });
          } else if (world.rayTraceBlock(position, to.multiply(1D / distance), speed, false) != null) {
            home = true;
          } else {
            position = position.add(to.multiply(speed / distance));
          }
        }
      }
      if (rig != null && shown != null) {
        rig.pose(shown, flightPose(position.subtract(rig.anchor().position()), tick), 1);
      }
      if (!AdaptApi.scheduler().runEntity(player, this::step, 1)) {
        end();
      }
    }

    private void end() {
      if (rig != null) {
        rig.close();
      }
    }
  }

  /**
   * The modded throw: the axe flies as its own entity, spinning end over end along a real arc. It owns the item the
   * same way the snowball does, through the recovery stamp under its entity's id.
   */
  private boolean throwModded(PlayerRef p, Launching launching) {
    UUID ownerId = p.uuid();
    UUID[] entityId = new UUID[1];
    Toss toss = launching.toss();
    ThrowShape shape = launching.shape();
    Vec3 velocity = launching.direction().multiply(toss.speed() * shape.speedScale());
    Thrown flying = flyModded(p, launching.thrown(), launching.spawn(), velocity, shape, toss.flightTicks(),
        toss.returns(), launching.pierces(), entityId);
    if (flying == null) {
      if (launching.defaultConsumed()) {
        deliverAxe(p, launching.consumedAxe(), launching.returnSlot());
        rules.returnFx(p);
      }
      return false;
    }
    UUID id = flying.entity().uuid();
    entityId[0] = id;
    Id recoveryKey = recoveryKey(id);
    if (launching.recoveryData() != null) {
      try {
        p.data().set(recoveryData(recoveryKey), launching.recoveryData());
      } catch (Throwable error) {
        flying.remove();
        deliverAxe(p, launching.consumedAxe(), launching.returnSlot());
        rules.returnFx(p);
        AdaptApi.log().error("AxeThrow failed", error);
        return false;
      }
    }
    ItemRef thrown = launching.thrown();
    int flightTicks = Math.max(1, toss.flightTicks());
    ThrownAxe state = new ThrownAxe(ownerId, thrown, toss.damage(), toss.returns(),
        launching.defaultConsumed() && launching.broken(), launching.recoverable(), recoveryKey,
        flightDeadline(System.nanoTime(), flightTicks), itemStrike(id, toss, launching.impact()), !shape.whirl(),
        launching.returnSlot(), launching.impact());
    synchronized (lifecycleLock) {
      if (closing.get()) {
        flying.remove();
        recoverRetiredAxe(state);
        return false;
      }
      inFlight.put(id, state);
      moddedInFlight.put(id, flying);
      MODDED_AXES.put(id, ownerId);
      MODDED_TYPES.put(id, thrown.type());
      MODDED_LAUNCHES.put(ownerId, new Launch(flying, thrown.type(), thrown.copy(), System.nanoTime()));
    }
    launched(p, id, recoveryKey, launching);
    if (shape.whirl()) {
      Fx.cue(owner, flying.entity(), whirl(velocity.length()), FxPriority.TRAIL, FxKind.AESTHETIC, p,
          (FxEmitter fallback) -> fallback.sound(art.arcane.adapt.api.fx.Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.6F, 0.8F));
    }
    steer(id, flying.entity(), ownerId, flying);
    if (!scheduleThrowExpiry(id, flying.entity(), state)) {
      resolveThrow(id, flying.entity(), null, null, false);
    }
    return true;
  }

  /** Launches {@code look} as a modded thrown axe whose hits resolve the throw stored under {@code entityId[0]}. */
  private @Nullable Thrown flyModded(PlayerRef p, ItemRef look, Loc spawn, Vec3 velocity, ThrowShape shape,
                                     int flightTicks, boolean returns, int pierces, UUID[] entityId) {
    UUID ownerId = p.uuid();
    ThrownSpec.Builder spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_AXE)
        .spin(spinFor(velocity.length()))
        .gravity(shape.gravity())
        .drag(0.01D)
        .returns(ThrownSpec.Return.NEVER, Math.max(MODDED_RETURN_TICKS, rules.returnTicks()))
        .lifetimeTicks(Math.max(20, flightTicks) + (returns ? 0 : STUCK_TICKS))
        .onHit((ThrownHit hit) -> moddedHit(ownerId, entityId, hit));
    if (pierces > 0) {
      spec.pierce(pierces);
    }
    try {
      return ThrownPort.current().throwItem(p, look.copy(), spawn, velocity, spec.build()).orElse(null);
    } catch (Throwable error) {
      AdaptApi.log().error("AxeThrow failed", error);
      return null;
    }
  }

  private void moddedHit(UUID ownerId, UUID[] entityId, ThrownHit hit) {
    UUID id = entityId[0];
    if (id == null || !inFlight.containsKey(id)) {
      return;
    }
    if (hit.entity() instanceof LivingRef target && pierceThrough(id, target, hit.at())) {
      return;
    }
    PlayerRef thrower = host().player(ownerId);
    if (thrower != null) {
      for (BiConsumer<PlayerRef, ThrownHit> listener : MODDED_HITS.values()) {
        try {
          listener.accept(thrower, hit);
        } catch (Throwable error) {
          AdaptApi.log().error("AxeThrow hit listener failed", error);
        }
      }
    }
    resolveThrow(id, hit.thrown().entity(), hit.entity(), hit.block(), true);
  }

  /**
   * A modded axe that does not return stays embedded where it struck the block. Walking up to it, or anything that
   * takes its recovery stamp, pulls it free and flies it to the hand; left too long, it drops as before.
   */
  private void stick(Thrown flying, PlayerRef thrower, Loc impact, ThrownAxe thrown, int waited) {
    UUID id = flying.entity().uuid();
    Runnable poll = () -> {
      boolean stamped = thrower.data().get(recoveryData(thrown.recoveryKey())) != null;
      if (!flying.active()) {
        forgetModded(id);
        if (stamped) {
          finishThrow(impact, thrown);
        }
        return;
      }
      if (!stamped) {
        flyBack(flying, thrower, id);
        return;
      }
      boolean near = thrower.isOnline() && !thrower.isDead() && impact.world() != null
          && impact.world().uid().equals(thrower.world().uid())
          && thrower.location().distanceSquared(impact) <= STUCK_PICKUP_DISTANCE * STUCK_PICKUP_DISTANCE;
      if (near) {
        flying.recall();
        AdaptApi.scheduler().runEntity(thrower, () -> {
          forgetModded(id);
          if (flying.active()) {
            flying.remove();
          }
          recoverStampedAxe(thrower, thrown.recoveryKey(), thrown.quiet());
          if (!thrown.quiet()) {
            rules.returnFx(thrower);
          }
        }, MODDED_RETURN_TICKS / 2);
        return;
      }
      if (waited + STUCK_POLL_TICKS >= STUCK_TICKS || !thrower.isOnline()) {
        flying.remove();
        forgetModded(id);
        finishThrow(impact, thrown);
        return;
      }
      stick(flying, thrower, impact, thrown, waited + STUCK_POLL_TICKS);
    };
    if (!AdaptApi.scheduler().runEntity(thrower, poll, STUCK_POLL_TICKS)) {
      flying.remove();
      forgetModded(id);
      finishThrow(impact, thrown);
    }
  }

  /**
   * Sets how many ticks the modded axe riding {@code projectile} flies back for once an ability has taken its stamp, so
   * the flight ends when that ability hands the axe back.
   */
  public static void returnIn(UUID projectile, int ticks) {
    HELD_RETURNS.put(projectile, Math.max(1, ticks));
  }

  /** Flies a modded axe whose stamp an ability already took back to the hand, for show only. */
  private void flyBack(Thrown flying, PlayerRef thrower, UUID id) {
    Integer held = HELD_RETURNS.remove(id);
    int ticks = held == null ? MODDED_RETURN_TICKS : held;
    flying.recall();
    if (!AdaptApi.scheduler().runEntity(thrower, () -> {
      forgetModded(id);
      if (flying.active()) {
        flying.remove();
      }
    }, ticks)) {
      forgetModded(id);
      flying.remove();
    }
  }

  /** Drops the bookkeeping of a throw retired before it resolved; its later hit finds no throw to clear it. */
  private void retireModded(UUID id) {
    SNEAK_THROWS.remove(id);
    SPARES.remove(id);
    PENDING_RETURNS.remove(id);
    piercing.remove(id);
    Thrown flying = moddedInFlight.remove(id);
    forgetModded(id);
    if (flying != null) {
      MODDED_LAUNCHES.values().removeIf((Launch launch) -> launch.flying() == flying);
    }
  }

  private static void forgetModded(UUID id) {
    MODDED_AXES.remove(id);
    MODDED_TYPES.remove(id);
    HELD_RETURNS.remove(id);
  }

  /** The modded return: the axe flies back to the hand, striking what lies on the return line as it reaches it. */
  private void flyHome(Thrown flying, PlayerRef thrower, Loc impact, ThrownAxe thrown) {
    UUID id = flying.entity().uuid();
    int ticks = Math.max(MODDED_RETURN_TICKS, rules.returnTicks());
    List<LivingRef> struck = new ArrayList<>();
    ReturnSweep sweep = rules.returnSweep(thrower);
    if (sweep != null && sweep.maxTargets() > 0 && impact.world() != null
        && impact.world().uid().equals(thrower.world().uid())) {
      Vec3 from = impact.position();
      Vec3 to = thrower.eyeLocation().position();
      Vec3 line = to.subtract(from);
      double lengthSquared = line.lengthSquared();
      double damage = thrown.damage() * sweep.damageRatio();
      boolean ignorePassive = rules.ignorePassiveMobs()
          || owner.preferenceEnabled(thrower, AxePreferences.IGNORE_PASSIVE);
      int index = 0;
      for (LivingRef target : rules.returnTargets(thrower, returnPath(thrower, from, to, sweep.width()))) {
        if (index++ >= sweep.maxTargets()) {
          break;
        }
        int delay = returnStrikeDelay(target.location().position(), from, line, lengthSquared, ticks);
        AdaptApi.scheduler().runEntity(target, () -> {
          if (thrower.isOnline() && strikeOnReturn(thrower, target, damage, ignorePassive, thrown.quiet())) {
            synchronized (struck) {
              struck.add(target);
            }
          }
        }, Math.max(1, delay));
      }
    }
    flying.recall();
    Runnable arrived = () -> {
      forgetModded(id);
      if (flying.active()) {
        flying.remove();
      }
      if (!thrower.isOnline()) {
        return;
      }
      List<LivingRef> hits;
      synchronized (struck) {
        hits = List.copyOf(struck);
      }
      if (!hits.isEmpty() && sweep != null) {
        wearReturned(thrower, thrown, hits.size() * sweep.durabilityPerHit());
        rules.returned(thrower, hits);
      }
      arrive(thrower, impact, thrown);
      if (!thrown.quiet()) {
        rules.returnFx(thrower);
      }
    };
    if (!AdaptApi.scheduler().runEntity(thrower, arrived, ticks + 1)) {
      arrived.run();
    }
  }

  private void wearReturned(PlayerRef thrower, ThrownAxe thrown, int wear) {
    if (wear <= 0) {
      return;
    }
    DataHolder data = thrower.data();
    DataKey<byte[]> key = recoveryData(thrown.recoveryKey());
    byte[] encoded = data.get(key);
    if (encoded == null) {
      return;
    }
    try {
      ItemRef axe = items().deserialize(encoded);
      if (!axe.isUnbreakable()) {
        axe.setDamage(Math.min(maxDurability(axe) - 1, axe.damage() + wear));
        data.set(key, items().serialize(axe));
      }
    } catch (Throwable error) {
      AdaptApi.log().error("AxeThrow failed", error);
    }
  }

  /** Ticks after the return starts that the axe reaches {@code point}, flying {@code line} in {@code ticks}. */
  static int returnStrikeDelay(Vec3 point, Vec3 from, Vec3 line, double lengthSquared, int ticks) {
    double along = lengthSquared <= 0D ? 0D : Math.max(0D, Math.min(1D, point.subtract(from).dot(line) / lengthSquared));
    return (int) Math.round(along * ticks);
  }

  /** Degrees per tick a thrown axe spins at {@code speed} blocks per tick: faster throws spin faster. */
  static double spinFor(double speed) {
    return Math.max(18D, Math.min(72D, 24D + speed * 24D));
  }

  private static FxCue whirl(double speed) {
    return new FxCue(AxesDeclarations.CUE_AXE_THROW, FxArgs.builder().number("speed", speed).build());
  }

  /**
   * Hears every modded thrown-axe impact, which raises no projectile hit event; {@code key} replaces an earlier
   * listener under the same key.
   */
  public static void onModdedHit(Id key, BiConsumer<PlayerRef, ThrownHit> listener) {
    MODDED_HITS.put(key, listener);
  }

  /**
   * Shapes each throw before it leaves the hand; {@code key} replaces an earlier shaper under the same key.
   */
  public static void onThrow(Id key, ThrowShaper shaper) {
    THROW_SHAPERS.put(key, shaper);
  }

  /** Modded flight modifiers have their own projectile, whereas Paper handles velocity on the snowball. */
  public static void onModdedThrow(Id key, ThrowShaper shaper) {
    onThrow(key, (player, shape) -> ThrownPort.current().available() ? shaper.shape(player, shape) : shape);
  }

  /** The axe type riding the modded thrown axe {@code entity}, or null. */
  public static @Nullable Id moddedAxeType(@Nullable EntityRef entity) {
    return entity == null ? null : MODDED_TYPES.get(entity.uuid());
  }

  /** The modded axe {@code player} threw within the last few ticks, or null. */
  public static @Nullable Launch moddedLaunch(UUID player) {
    Launch launch = MODDED_LAUNCHES.get(player);
    if (launch == null || System.nanoTime() - launch.at() > LAUNCH_WINDOW_NANOS || !launch.flying().active()) {
      return null;
    }
    return launch;
  }

  /** Modded flight speed and gravity, plus the flight and impact effects shared by both paths. */
  public record ThrowShape(double speedScale, double gravity, boolean whirl) {
  }

  /** Adjusts the shape of a throw on the player thread. */
  @FunctionalInterface
  public interface ThrowShaper {
    ThrowShape shape(PlayerRef thrower, ThrowShape current);
  }

  /** A modded throw as it left the hand. */
  public record Launch(Thrown flying, Id axe, ItemRef item, long at) {
  }

  /** Whether {@code entity} is a thrown axe on the modded path, and its thrower's id, or null. */
  public static @Nullable UUID moddedThrower(@Nullable EntityRef entity) {
    return entity == null ? null : MODDED_AXES.get(entity.uuid());
  }

  private void finishThrow(Loc impact, ThrownAxe thrown) {
    if (thrown.broken()) {
      if (impact != null) {
        rules.breakFx(host().player(thrown.ownerId()), impact);
      }
      return;
    }

    if (!thrown.recoverable()) {
      return;
    }

    PlayerRef thrower = host().player(thrown.ownerId());
    if (thrower != null) {
      AdaptApi.scheduler().runEntity(thrower, () -> completeThrowRecovery(thrower, impact, thrown));
    }
  }

  private void prepareThrowHit(
      LivingRef target,
      PlayerRef thrower,
      ThrownAxe thrown,
      RangedRicochetBolt.RicochetImpact ricochet,
      Loc impact
  ) {
    if (!isEligibleThrowTarget(target, thrown.ownerId())
        || !allowsThrowImpact(target, ricochet.count(), rules.ignorePassiveMobs())) {
      return;
    }

    Loc targetLocation = target.location();
    boolean playerTarget = target instanceof PlayerRef;
    boolean passive = !AdaptationDamageTargets.allows(target, true);
    AdaptApi.scheduler().runEntity(
        thrower,
        () -> authorizeThrowHit(thrower, target, targetLocation, playerTarget, passive, thrown, ricochet, impact)
    );
  }

  private void authorizeThrowHit(
      PlayerRef thrower,
      LivingRef target,
      Loc targetLocation,
      boolean playerTarget,
      boolean passive,
      ThrownAxe thrown,
      RangedRicochetBolt.RicochetImpact ricochet,
      Loc impact
  ) {
    if (!thrower.isOnline() || !owner.hasActiveAdaptation(thrower)
        || (ricochet.count() > 0 && passive && owner.preferenceEnabled(thrower, AxePreferences.IGNORE_PASSIVE))) {
      return;
    }
    boolean allowed = playerTarget ? owner.canPVP(thrower, targetLocation) : owner.canPVE(thrower, targetLocation);
    if (allowed) {
      AdaptApi.scheduler().runEntity(target, () -> damageThrowTarget(target, thrower, thrown, ricochet, impact));
    }
  }

  private void damageThrowTarget(
      LivingRef target,
      PlayerRef thrower,
      ThrownAxe thrown,
      RangedRicochetBolt.RicochetImpact ricochet,
      Loc impact
  ) {
    if (!isEligibleThrowTarget(target, thrown.ownerId())
        || !allowsThrowImpact(target, ricochet.count(), rules.ignorePassiveMobs())) {
      return;
    }
    if (thrown.strike() != null) {
      thrown.strike().hit(thrower, target, impact == null ? target.location() : impact);
      return;
    }
    double before = target.health();
    ThrowDamageAttempt attempt = new ThrowDamageAttempt(thrower, target);
    Deque<ThrowDamageAttempt> active = damageAttempts.get();
    if (active == null) {
      active = new ArrayDeque<>();
      damageAttempts.set(active);
    }
    active.addLast(attempt);
    try {
      AbilityDamage.deal(target, thrown.damage() + ricochet.bonusDamage(), thrower);
    } catch (Throwable error) {
      AdaptApi.log().error("Thrown axe damage failed for target " + target.uuid() + ".", null);
      AdaptApi.log().error("AxeThrow failed", error);
      return;
    } finally {
      active.removeLastOccurrence(attempt);
      if (active.isEmpty()) {
        damageAttempts.remove();
      }
    }
    if (attempt.successful() || target.isDead() || target.health() < before) {
      rules.landedHit(thrower, target, false, attempt.killed() || target.isDead());
    }
    if (!attempt.successful()) {
      return;
    }
    if (!thrown.quiet()) {
      rules.struck(thrower, target, thrown.axe());
    }
    AdaptApi.scheduler().runEntity(thrower, () -> rewardHit(thrower, target));
    if (attempt.killed() && ricochet.count() > 0) {
      Loc deathLocation = target.location();
      AdaptApi.scheduler().runEntity(
          thrower,
          () -> rewardRicochetKill(thrower, deathLocation, ricochet.count())
      );
    }
  }

  private void rewardRicochetKill(PlayerRef thrower, Loc deathLocation, int ricochetCount) {
    if (!thrower.isOnline()) {
      return;
    }
    RangedRicochetBolt.rewardRicochetKill(thrower, deathLocation, ricochetCount);
  }

  static boolean allowsThrowImpact(LivingRef target, int ricochetCount, boolean ignorePassiveMobs) {
    return ricochetCount <= 0 || AdaptationDamageTargets.allows(target, ignorePassiveMobs);
  }

  private boolean isEligibleThrowTarget(LivingRef target, UUID ownerId) {
    if (!target.isValid() || target.isDead() || ownerId.equals(target.uuid())
        || owner.isProtectedFriendly(null, target)) {
      return false;
    }
    UUID tamer = target.tameOwner();
    return (tamer == null || !ownerId.equals(tamer)) && rules.strikes(ownerId, target);
  }

  private void completeThrowRecovery(PlayerRef thrower, Loc impact, ThrownAxe thrown) {
    if (!thrower.isOnline()) {
      return;
    }
    int returnTicks = rules.returnTicks();
    if (thrown.returns() && returnTicks > 0 && impact != null) {
      rules.returnFlight(thrower, impact, thrown.axe(), returnTicks);
      if (!AdaptApi.scheduler().runEntity(thrower, () -> arrive(thrower, impact, thrown), returnTicks)) {
        arrive(thrower, impact, thrown);
      }
    } else if (thrown.returns()) {
      sweepHome(thrower, impact, thrown);
      recoverStampedAxe(thrower, thrown.recoveryKey(), thrown.quiet());
    } else {
      dropAxe(impact, thrown, thrower);
    }
  }

  /** A returning fling reaches its owner: into the inventory, or down at the impact when they died or left the world. */
  private void arrive(PlayerRef thrower, Loc impact, ThrownAxe thrown) {
    if (!thrower.isOnline()) {
      return;
    }
    if (returnLandsAtImpact(thrower.isDead(), impact.world(), thrower.world())) {
      dropAxe(impact, thrown, thrower);
    } else {
      recoverStampedAxe(thrower, thrown.recoveryKey(), thrown.quiet());
    }
  }

  static boolean returnLandsAtImpact(boolean ownerDead, WorldRef impactWorld, WorldRef ownerWorld) {
    return ownerDead || impactWorld == null || ownerWorld == null || !impactWorld.uid().equals(ownerWorld.uid());
  }

  private void sweepHome(PlayerRef thrower, Loc impact, ThrownAxe thrown) {
    ReturnSweep sweep = rules.returnSweep(thrower);
    if (sweep == null || sweep.maxTargets() <= 0 || impact == null || impact.world() == null
        || !impact.world().uid().equals(thrower.world().uid())) {
      return;
    }
    DataHolder data = thrower.data();
    DataKey<byte[]> key = recoveryData(thrown.recoveryKey());
    byte[] encoded = data.get(key);
    if (encoded == null) {
      return;
    }
    ItemRef axe;
    try {
      axe = items().deserialize(encoded);
    } catch (Throwable error) {
      return;
    }
    ItemRef flown = thrown.axe();
    int hitsAllowed = Math.min(sweep.maxTargets(), returnHitsBeforeBreaking(flown.isUnbreakable(), flown.damage(),
        maxDurability(flown), sweep.durabilityPerHit()));
    double damage = thrown.damage() * sweep.damageRatio();
    boolean ignorePassive = rules.ignorePassiveMobs() || owner.preferenceEnabled(thrower, AxePreferences.IGNORE_PASSIVE);
    List<LivingRef> struck = new ArrayList<>();
    for (LivingRef target : rules.returnTargets(thrower,
        returnPath(thrower, impact.position(), thrower.eyeLocation().position(), sweep.width()))) {
      if (struck.size() >= hitsAllowed) {
        break;
      }
      if (strikeOnReturn(thrower, target, damage, ignorePassive, thrown.quiet())) {
        struck.add(target);
      }
    }
    if (struck.isEmpty()) {
      return;
    }
    if (!axe.isUnbreakable() && sweep.durabilityPerHit() > 0) {
      axe.setDamage(axe.damage() + (struck.size() * sweep.durabilityPerHit()));
      try {
        data.set(key, items().serialize(axe));
      } catch (Throwable error) {
        AdaptApi.log().error("Failed to wear a returning thrown axe owned by " + thrower.name() + ".", null);
        AdaptApi.log().error("AxeThrow failed", error);
      }
    }
    rules.returned(thrower, struck);
  }

  /** How many return hits an axe can pay for and still not break. */
  static int returnHitsBeforeBreaking(boolean unbreakable, int damage, int maxDurability, int perHit) {
    if (unbreakable || maxDurability <= 0 || perHit <= 0) {
      return Integer.MAX_VALUE;
    }
    return Math.max(0, (maxDurability - 1 - damage) / perHit);
  }

  private List<LivingRef> returnPath(PlayerRef thrower, Vec3 from, Vec3 to, double width) {
    Vec3 line = to.subtract(from);
    double lengthSquared = line.lengthSquared();
    Box box = new Box(Math.min(from.x(), to.x()), Math.min(from.y(), to.y()), Math.min(from.z(), to.z()),
        Math.max(from.x(), to.x()), Math.max(from.y(), to.y()), Math.max(from.z(), to.z())).expand(width + 1D);
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : thrower.world().entitiesIn(box, (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef target = (LivingRef) entity;
      if (isEligibleThrowTarget(target, thrower.uuid())
          && distanceToLine(target.location().position().add(0D, target.height() * 0.5D, 0D), from, line,
          lengthSquared) <= width) {
        found.add(target);
      }
    }
    found.sort(Comparator.comparingDouble((LivingRef target) -> target.location().position().distanceSquared(from)));
    return found;
  }

  static double distanceToLine(Vec3 point, Vec3 from, Vec3 line, double lengthSquared) {
    double along = lengthSquared <= 0D ? 0D : Math.max(0D, Math.min(1D, point.subtract(from).dot(line) / lengthSquared));
    return point.distance(from.add(line.multiply(along)));
  }

  private boolean strikeOnReturn(PlayerRef thrower, LivingRef target, double damage, boolean ignorePassive,
                                 boolean quiet) {
    Loc at = target.location();
    if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(at))
        || !AdaptationDamageTargets.allows(target, ignorePassive)) {
      return false;
    }
    if (!owner.canDamageTarget(thrower, target)) {
      return false;
    }
    double before = target.health();
    ThrowDamageAttempt attempt = new ThrowDamageAttempt(thrower, target);
    Deque<ThrowDamageAttempt> active = damageAttempts.get();
    if (active == null) {
      active = new ArrayDeque<>();
      damageAttempts.set(active);
    }
    active.addLast(attempt);
    try {
      AbilityDamage.deal(target, damage, thrower);
    } catch (Throwable error) {
      AdaptApi.log().error("Returning axe damage failed for target " + target.uuid() + ".", null);
      AdaptApi.log().error("AxeThrow failed", error);
      return false;
    } finally {
      active.removeLastOccurrence(attempt);
      if (active.isEmpty()) {
        damageAttempts.remove();
      }
    }
    boolean landed = attempt.successful() || target.isDead() || target.health() < before;
    if (landed) {
      rules.landedHit(thrower, target, true, attempt.killed() || target.isDead());
    }
    if (landed && !quiet) {
      rules.hitFx(thrower, target);
    }
    return landed;
  }

  private void rewardHit(PlayerRef thrower, LivingRef target) {
    if (!thrower.isOnline() || !owner.hasActiveAdaptation(thrower)) {
      return;
    }
    rules.hit(thrower, target);
  }

  private void deliverAxe(PlayerRef thrower, ItemRef axe) {
    deliverAxe(thrower, axe, -1);
  }

  /** Into {@code slot} while it is empty, else the empty main hand, else the inventory, the rest at the feet. */
  private void deliverAxe(PlayerRef thrower, ItemRef axe, int slot) {
    PlayerInventoryRef inventory = thrower.inventory();
    if (slot >= 0 && slot < inventory.size() && slot != inventory.heldSlot()) {
      ItemRef there = inventory.item(slot);
      if (there == null || there.isEmpty()) {
        inventory.setItem(slot, axe);
        return;
      }
    }
    ItemRef main = inventory.mainHand();
    if (main == null || main.isEmpty()) {
      inventory.setMainHand(axe);
    } else {
      List<ItemRef> overflow = thrower.inventory().addItem(axe);
      for (ItemRef item : overflow) {
        thrower.world().dropItem(thrower.location().position(), item);
      }
    }
  }

  private void dropAxe(Loc impact, ThrownAxe thrown, PlayerRef thrower) {
    if (impact == null || impact.world() == null) {
      return;
    }
    DataHolder data = thrower.data();
    byte[] encoded = data.get(recoveryData(thrown.recoveryKey()));
    if (encoded == null) {
      return;
    }

    PendingAxeDrop pending = new PendingAxeDrop(thrown, impact, encoded);
    synchronized (lifecycleLock) {
      if (closing.get() || pendingDrops.putIfAbsent(thrown.recoveryKey(), pending) != null) {
        return;
      }
      try {
        data.remove(thrown.recoveryKey());
        RETURN_SLOTS.remove(thrown.recoveryKey());
      } catch (Throwable error) {
        pendingDrops.remove(thrown.recoveryKey(), pending);
        AdaptApi.log().error("Failed to reserve a thrown axe impact drop.", null);
        AdaptApi.log().error("AxeThrow failed", error);
        return;
      }
    }

    if (!AdaptApi.scheduler().runAt(impact, pending::deliver)) {
      pending.cancel(thrower);
    }
  }

  void startGate(PlayerRef p, Id axe, long cooldownMillis) {
    UUID id = p.uuid();
    gateMillis.put(id, cooldownMillis);
    gateAxes.put(id, axe);
    LAST_GATE.put(id, this);
    cooldowns.mark(id, cooldownMillis);
    p.setCooldown(axe, (int) Math.max(1L, cooldownMillis / 50L));
  }

  /**
   * Keeps {@code keep} of what is left of the player's throw cooldown, 0 ending it, on whichever throw ability last
   * started it. The ability's gate, its HUD glyph and the {@code axe} item cooldown all follow.
   */
  public static void scaleCooldown(PlayerRef p, Id axe, double keep) {
    AxeThrow gate = LAST_GATE.get(p.uuid());
    if (gate != null) {
      gate.scaleGate(p, axe, keep);
    } else {
      p.setCooldown(axe, (int) Math.round(p.cooldownTicks(axe) * Math.max(0D, keep)));
    }
  }

  private void scaleGate(PlayerRef p, Id axe, double keep) {
    UUID id = p.uuid();
    Long length = gateMillis.get(id);
    long left = length == null ? 0L : cooldowns.remaining(id, length);
    long next = Math.round(left * Math.max(0D, Math.min(1D, keep)));
    HudStatus.clear(id, owner, HudGlyph.COOLDOWN);
    if (next <= 0L) {
      cooldowns.clear(id);
      gateMillis.remove(id);
      p.setCooldown(axe, 0);
      return;
    }
    gateMillis.put(id, next);
    cooldowns.mark(id, next);
    p.setCooldown(axe, (int) Math.max(1L, next / 50L));
  }

  public void joined(PlayerRef player) {
    recoverStampedAxes(player);
  }

  public void quit(PlayerRef player) {
    UUID playerId = player.uuid();
    blockBreakSwingGuard.clear(playerId);
    gateMillis.remove(playerId);
    gateAxes.remove(playerId);
    LAST_GATE.remove(playerId, this);
    MODDED_LAUNCHES.remove(playerId);
    for (AxeReplacementTicket replacement : new ArrayList<>(pendingReplacements)) {
      if (replacement.ownerId().equals(playerId)) {
        replacement.cancel();
      }
    }
    for (PendingAxeDrop drop : new ArrayList<>(pendingDrops.values())) {
      if (drop.ownerId().equals(playerId)) {
        drop.cancel(player);
      }
    }
    for (Map.Entry<UUID, ThrownAxe> entry : new ArrayList<>(inFlight.entrySet())) {
      ThrownAxe thrown = entry.getValue();
      if (!thrown.ownerId().equals(playerId) || !inFlight.remove(entry.getKey(), thrown)) {
        continue;
      }
      ProjectileReplacements.unregister(entry.getKey());
      removeProjectile(entry.getKey());
      retireModded(entry.getKey());
      endFling(entry.getKey(), null, false, null);
      if (thrown.recoverable()) {
        recoverStampedAxe(player, thrown.recoveryKey());
      }
    }
  }

  private void recoverStampedAxes(PlayerRef player) {
    if (!player.isOnline()) {
      return;
    }
    for (PendingAxeDrop drop : new ArrayList<>(pendingDrops.values())) {
      if (drop.ownerId().equals(player.uuid())) {
        drop.cancel(player);
      }
    }
    JournalRecoveryBatch journalRecovery = recoverJournalAxes(player);
    if (!journalRecovery.available()) {
      return;
    }
    DataHolder data = player.data();
    for (Id key : new ArrayList<>(data.keys())) {
      if (key.namespace().equals(Id.ADAPT)
          && key.path().startsWith(RECOVERY_KEY_PREFIX)
          && !journalRecovery.keys().contains(key)) {
        recoverStampedAxe(player, key);
      }
    }
  }

  private JournalRecoveryBatch recoverJournalAxes(PlayerRef player) {
    UUID ownerId = player.uuid();
    List<String> recoveryKeys;
    try {
      recoveryKeys = recoveryJournal.keys(ownerId);
    } catch (Throwable error) {
      AdaptApi.log().error("Failed to list journaled thrown axes for " + ownerId + ".", null);
      AdaptApi.log().error("AxeThrow failed", error);
      return new JournalRecoveryBatch(false, Set.of());
    }

    Set<Id> journalKeys = new HashSet<>(recoveryKeys.size());
    for (String recoveryKeyName : recoveryKeys) {
      Id journalKey = Id.adapt(recoveryKeyName);
      journalKeys.add(journalKey);
      Id recoveryKey = stageJournaledAxe(player, recoveryKeyName);
      if (recoveryKey != null) {
        recoverStampedAxe(player, recoveryKey);
      }
    }
    return new JournalRecoveryBatch(true, journalKeys);
  }

  private Id stageJournaledAxe(PlayerRef player, String recoveryKeyName) {
    UUID ownerId = player.uuid();
    try {
      Id recoveryKey = Id.adapt(recoveryKeyName);
      byte[] journaled = recoveryJournal.read(ownerId, recoveryKeyName);
      DataHolder data = player.data();
      byte[] stamped = data.get(recoveryData(recoveryKey));
      if (stamped != null && !Arrays.equals(stamped, journaled)) {
        AdaptApi.log().error("Conflicting journaled thrown axe for " + ownerId
            + " at " + recoveryKeyName + ".", null);
        return null;
      }
      if (stamped == null) {
        data.set(recoveryData(recoveryKey), journaled);
      }
      recoveryJournal.delete(ownerId, recoveryKeyName);
      return recoveryKey;
    } catch (Throwable error) {
      AdaptApi.log().error("Failed to import a journaled thrown axe for " + ownerId
          + " at " + recoveryKeyName + ".", null);
      AdaptApi.log().error("AxeThrow failed", error);
      return null;
    }
  }

  private void recoverStampedAxe(PlayerRef player, Id key) {
    recoverStampedAxe(player, key, false);
  }

  private void recoverStampedAxe(PlayerRef player, Id key, boolean quiet) {
    DataHolder data = player.data();
    byte[] encoded = data.get(recoveryData(key));
    if (encoded == null) {
      return;
    }

    ItemRef axe;
    try {
      axe = items().deserialize(encoded);
    } catch (Throwable error) {
      AdaptApi.log().warn("Failed to decode durable thrown-axe recovery for " + player.name() + ".");
      AdaptApi.log().error("AxeThrow failed", error);
      return;
    }

    try {
      data.remove(key);
      Integer slot = RETURN_SLOTS.remove(key);
      deliverAxe(player, axe, slot == null ? -1 : slot);
    } catch (Throwable error) {
      try {
        data.set(recoveryData(key), encoded);
      } catch (Throwable restoreError) {
        error.addSuppressed(restoreError);
      }
      AdaptApi.log().error("Failed to deliver durable thrown-axe recovery to " + player.name() + ".", null);
      AdaptApi.log().error("AxeThrow failed", error);
      return;
    }
    if (!quiet) {
      rules.returnFx(player);
    }
  }

  private Id recoveryKey(UUID projectileId) {
    return Id.adapt(RECOVERY_KEY_PREFIX + projectileId.toString().replace("-", ""));
  }

  private static DataKey<byte[]> recoveryData(Id recoveryKey) {
    return DataKey.of(recoveryKey, DataCodecs.BYTE_ARRAY);
  }

  private void removeProjectile(UUID projectileId) {
    EntityRef projectile = host().entity(projectileId);
    if (projectile != null) {
      AdaptApi.scheduler().runEntity(projectile, () -> {
        if (projectile.isValid()) {
          projectile.remove();
        }
      });
    }
  }

  private Loc safeLocation(EntityRef entity) {
    try {
      return entity.location();
    } catch (Throwable ignored) {
      return null;
    }
  }

  private boolean applyThrowDurability(ItemRef stack, int amount) {
    if (stack.isUnbreakable()) {
      return false;
    }

    int next = stack.damage() + amount;
    if (reachesBreakThreshold(
        stack.damage(),
        amount,
        maxDurability(stack)
    )) {
      return true;
    }
    stack.setDamage(next);
    return false;
  }

  private static int maxDurability(ItemRef stack) {
    return stack.maxDamage() > 0 ? stack.maxDamage() : items().maxDurability(stack.type());
  }

  /** The vanilla melee damage of an axe type, which throws scale. */
  /** The level direction from {@code from} toward {@code target}, or the target's facing without a thrower. */
  public static Vec3 hitDirection(@Nullable EntityRef from, EntityRef target) {
    Vec3 away = from == null ? target.location().direction()
        : target.location().position().subtract(from.location().position());
    return new Vec3(away.x(), 0D, away.z());
  }

  public static double meleeBaseDamage(Id axe) {
    return switch (axe.isMinecraft() ? axe.path() : "") {
      case "netherite_axe" -> 10D;
      case "diamond_axe", "iron_axe", "stone_axe" -> 9D;
      case "wooden_axe", "golden_axe" -> 7D;
      default -> 7D;
    };
  }

  static boolean isThrowInteraction(InteractAction action, Hand hand) {
    return action == InteractAction.LEFT_CLICK_AIR
        && (hand == null || hand == Hand.MAIN_HAND);
  }

  static boolean reachesBreakThreshold(int currentDamage, int addedDamage, int maxDurability) {
    return (long) currentDamage + addedDamage >= maxDurability;
  }

  static long flightDeadline(long nowNanos, long flightTicks) {
    long safeTicks = Math.max(1L, flightTicks);
    long maximumTicks = Long.MAX_VALUE / TICK_NANOS;
    long duration = Math.min(safeTicks, maximumTicks) * TICK_NANOS;
    if (nowNanos > Long.MAX_VALUE - duration) {
      return Long.MAX_VALUE;
    }
    return nowNanos + duration;
  }

  static long remainingFlightTicks(long deadlineNanos, long nowNanos) {
    long remainingNanos = deadlineNanos - nowNanos;
    if (remainingNanos <= 0L) {
      return 0L;
    }
    long completeTicks = remainingNanos / TICK_NANOS;
    return remainingNanos % TICK_NANOS == 0L ? completeTicks : completeTicks + 1L;
  }

  static boolean isSuccessfulDamageEvent(boolean observed, boolean cancelled, double finalDamage) {
    return observed && !cancelled && finalDamage > 0D;
  }

  private void recoverRetiredAxe(ThrownAxe thrown) {
    PlayerRef thrower = host().player(thrown.ownerId());
    RecoveryDisposition disposition = recoveryDisposition(thrown.recoverable(), thrower != null && thrower.isOnline());
    if (disposition == RecoveryDisposition.DESTROYED) {
      return;
    }
    if (disposition == RecoveryDisposition.OWNER) {
      AdaptApi.scheduler().runEntity(thrower, () -> recoverStampedAxe(thrower, thrown.recoveryKey()));
    }
  }

  static boolean isRecoverableThrow(boolean defaultConsumed, boolean broken) {
    return defaultConsumed && !broken;
  }

  static RecoveryDisposition recoveryDisposition(boolean recoverable, boolean ownerOnline) {
    if (!recoverable) {
      return RecoveryDisposition.DESTROYED;
    }
    return ownerOnline ? RecoveryDisposition.OWNER : RecoveryDisposition.PENDING;
  }

  private static boolean isSnowball(EntityRef entity) {
    return entity != null && SNOWBALL.equals(entity.type());
  }

  private static boolean sameEntity(EntityRef first, EntityRef second) {
    return first != null && second != null && first.uuid().equals(second.uuid());
  }

  private static PlatformHost host() {
    return AdaptApi.platform().host();
  }

  private static ItemOps items() {
    return host().items();
  }

  enum RecoveryDisposition {
    DESTROYED,
    OWNER,
    PENDING
  }

  record ThrownAxe(
      UUID ownerId,
      ItemRef axe,
      double damage,
      boolean returns,
      boolean broken,
      boolean recoverable,
      Id recoveryKey,
      long expiresAtNanos,
      @Nullable Strike strike,
      boolean quiet,
      int returnSlot,
      @Nullable BiConsumer<PlayerRef, ItemHit> impact
  ) {
    ThrownAxe(UUID ownerId, ItemRef axe, double damage, boolean returns, boolean broken, boolean recoverable,
              Id recoveryKey, long expiresAtNanos, @Nullable Strike strike) {
      this(ownerId, axe, damage, returns, broken, recoverable, recoveryKey, expiresAtNanos, strike, false, -1, null);
    }

    ThrownAxe {
      axe = axe.copy();
    }

    /** The same throw flying on with a fresh deadline. */
    ThrownAxe relaunched(long deadlineNanos) {
      return new ThrownAxe(ownerId, axe, damage, returns, broken, recoverable, recoveryKey, deadlineNanos, strike, quiet,
          returnSlot, impact);
    }
  }

  private record JournalRecoveryBatch(boolean available, Set<Id> keys) {
    private JournalRecoveryBatch {
      keys = Set.copyOf(keys);
    }
  }

  private final class PendingAxeDrop {
    private final ThrownAxe thrown;
    private final Loc impact;
    private final byte[] encoded;
    private final CountDownLatch resolution = new CountDownLatch(1);
    private boolean deliveryAllowed = true;
    private boolean resolved;
    private boolean restorationScheduled;

    private PendingAxeDrop(ThrownAxe thrown, Loc impact, byte[] encoded) {
      this.thrown = thrown;
      this.impact = impact;
      this.encoded = encoded.clone();
    }

    private void deliver() {
      Throwable failure = null;
      synchronized (this) {
        if (resolved || !deliveryAllowed) {
          return;
        }
        try {
          impact.world().dropItem(impact.position(), thrown.axe());
          resolved = true;
          pendingDrops.remove(thrown.recoveryKey(), this);
          resolution.countDown();
        } catch (Throwable error) {
          deliveryAllowed = false;
          failure = error;
        }
      }
      if (failure != null) {
        AdaptApi.log().error("Failed to materialize a thrown axe impact drop.", null);
        AdaptApi.log().error("AxeThrow failed", failure);
        cancel(null);
      }
    }

    private void cancel(PlayerRef knownOwner) {
      PlayerRef thrower = knownOwner == null ? host().player(thrown.ownerId()) : knownOwner;
      synchronized (this) {
        deliveryAllowed = false;
        if (resolved || restorationScheduled) {
          return;
        }
        if (thrower == null) {
          persistFallback();
          return;
        }
        restorationScheduled = true;
      }

      if (AdaptApi.scheduler().owns(thrower)) {
        restoreOwned(thrower);
        return;
      }
      try {
        boolean scheduled = AdaptApi.scheduler().runEntity(
            thrower,
            () -> restoreOwned(thrower),
            0,
            this::restoreRetired
        );
        if (!scheduled) {
          restoreRetired();
        }
      } catch (Throwable error) {
        restoreRetired();
        AdaptApi.log().error("Failed to schedule restoration of a reserved thrown axe drop.", null);
        AdaptApi.log().error("AxeThrow failed", error);
      }
    }

    private void restoreOwned(PlayerRef thrower) {
      try {
        synchronized (this) {
          if (resolved) {
            return;
          }
          DataHolder data = thrower.data();
          byte[] stamped = data.get(recoveryData(thrown.recoveryKey()));
          if (stamped != null && !Arrays.equals(stamped, encoded)) {
            throw new IllegalStateException(
                "Conflicting durable thrown-axe stamp for " + thrown.ownerId()
            );
          }
          if (stamped == null) {
            data.set(recoveryData(thrown.recoveryKey()), encoded.clone());
          }
          resolved = true;
          restorationScheduled = false;
          pendingDrops.remove(thrown.recoveryKey(), this);
          resolution.countDown();
        }
      } catch (Throwable error) {
        persistFallback();
        AdaptApi.log().error("Failed to restore a reserved thrown axe drop.", null);
        AdaptApi.log().error("AxeThrow failed", error);
      }
    }

    private void restoreRetired() {
      synchronized (this) {
        restorationScheduled = false;
      }
      if (!persistFallback()) {
        AdaptApi.log().error("Failed to journal a retired thrown axe recovery.", null);
      }
    }

    private synchronized boolean persistFallback() {
      deliveryAllowed = false;
      if (resolved) {
        return true;
      }
      try {
        recoveryJournal.persist(thrown.ownerId(), thrown.recoveryKey(), encoded);
        resolved = true;
        restorationScheduled = false;
        pendingDrops.remove(thrown.recoveryKey(), this);
        resolution.countDown();
        return true;
      } catch (Throwable error) {
        restorationScheduled = false;
        AdaptApi.log().error("Failed to persist durable thrown-axe recovery for "
            + thrown.ownerId() + ".", null);
        AdaptApi.log().error("AxeThrow failed", error);
        return false;
      }
    }

    private boolean awaitResolution(long timeoutNanos) {
      try {
        return resolution.await(Math.max(0L, timeoutNanos), TimeUnit.NANOSECONDS);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
        return false;
      }
    }

    private UUID ownerId() {
      return thrown.ownerId();
    }
  }

  private final class AxeReplacementTicket implements ProjectileReplacements.Ticket {
    private final ThrownAxe thrown;
    private final Loc impact;
    private boolean finished;

    private AxeReplacementTicket(ThrownAxe thrown, Loc impact) {
      this.thrown = thrown;
      this.impact = impact;
    }

    @Override
    public synchronized boolean complete(ProjectileRef replacement) {
      if (finished || !isSnowball(replacement)) {
        return false;
      }

      synchronized (lifecycleLock) {
        UUID projectileId = replacement.uuid();
        if (closing.get()
            || remainingFlightTicks(thrown.expiresAtNanos(), System.nanoTime()) <= 0L
            || inFlight.putIfAbsent(projectileId, thrown) != null) {
          return false;
        }
        ProjectileReplacements.register(
            replacement,
            source -> beginRicochetReplacement(source, thrown)
        );
        if (!scheduleThrowExpiry(projectileId, replacement, thrown)) {
          ProjectileReplacements.unregister(projectileId);
          inFlight.remove(projectileId, thrown);
          return false;
        }

        finished = true;
        pendingReplacements.remove(this);
        return true;
      }
    }

    @Override
    public synchronized void cancel() {
      if (finished) {
        return;
      }
      finished = true;
      pendingReplacements.remove(this);
      finishThrow(impact, thrown);
    }

    private UUID ownerId() {
      return thrown.ownerId();
    }
  }

  private static final class ThrowDamageAttempt {
    private final PlayerRef owner;
    private final LivingRef target;
    private boolean successful;
    private boolean killed;

    private ThrowDamageAttempt(PlayerRef owner, LivingRef target) {
      this.owner = owner;
      this.target = target;
    }

    private PlayerRef owner() {
      return owner;
    }


    private LivingRef target() {
      return target;
    }

    private void resolve(boolean accepted) {
      successful = accepted;
    }

    private boolean successful() {
      return successful;
    }

    private void markKilled() {
      killed = true;
    }

    private boolean killed() {
      return killed;
    }
  }
}
