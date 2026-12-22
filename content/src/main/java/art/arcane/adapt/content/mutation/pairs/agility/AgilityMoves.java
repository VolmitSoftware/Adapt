package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.AgilityFeatherfoot;
import art.arcane.adapt.content.adaptation.agility.AgilityKipUp;
import art.arcane.adapt.content.adaptation.agility.AgilityLadderSlide;
import art.arcane.adapt.content.adaptation.agility.AgilitySlipstreamSlide;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.content.skill.AgilityDeclarations;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

/**
 * What the abilities Agility leads read from the agility moves they build on. A player who mutated Agility runs Wind
 * Up, Slipstream Slide and Marathoner as Slipstream; Wall Jump, Super Jump and Air Dash as Skyrunner; Cat Reflexes,
 * Roll Landing and Kip-Up as Untouchable; those originals read level 0. Armor-Up, Vault, Ladder Slide and Featherfoot
 * keep running as themselves. Spotters report the moves a pair ability reacts to; see {@link Spotter}.
 */
public final class AgilityMoves {
  private static final long KIP_PRIMED_MILLIS = 5_000L;
  private static final double FULL_SPEED_SHARE = 0.98D;
  private static final Id LISTENER = Id.adapt("agility/moves");
  private static final Map<Id, List<Spotter>> SPOTTERS = new ConcurrentHashMap<>();
  private static final Map<UUID, Vec3> ACTED = new ConcurrentHashMap<>();
  private static final Map<UUID, Map<MoveKind, Long>> MOVED_AT = new ConcurrentHashMap<>();
  private static final List<BiConsumer<PlayerRef, MoveKind>> WATCHERS = new CopyOnWriteArrayList<>();
  private static final Map<UUID, Move> LAST_MOVES = new ConcurrentHashMap<>();
  private static final Map<UUID, Map<Id, Integer>> AIRTIME_COUNTS = new ConcurrentHashMap<>();
  private static final Map<UUID, Map<Id, Set<UUID>>> AIRTIME_TARGETS = new ConcurrentHashMap<>();

  static {
    Skyrunner.onMove((PlayerRef player, Skyrunner.Move move) -> stamp(player, switch (move) {
      case WALL_JUMP -> MoveKind.WALL_JUMP;
      case AIR_JUMP -> MoveKind.AIR_JUMP;
      case HIGH_JUMP -> MoveKind.SUPER_JUMP;
      case DASH -> MoveKind.DASH;
    }));
    AgilityDash.onDash(LISTENER, (AgilityDash.DashStart start) -> stamp(start.player(), MoveKind.DASH));
    AgilityWallJump.onKick((PlayerRef player) -> stamp(player, MoveKind.WALL_JUMP));
    Slipstream.onSlide((PlayerRef player) -> stamp(player, MoveKind.SLIDE));
    AgilitySlipstreamSlide.onSlide((PlayerRef player) -> stamp(player, MoveKind.SLIDE));
    AgilityKipUp.onKipUp((PlayerRef player, LivingRef attacker) -> stamp(player, MoveKind.KIP));
    AgilityVault.onVault((PlayerRef player) -> stamp(player, MoveKind.VAULT));
    MotionGrant.of(AgilityMotionIds.KERNEL_KIP_UP).onAct(Id.adapt("agility/moves_kip"),
        (PlayerRef player, MotionResult result) -> {
          if (result.cue() != null && AgilityMotionIds.CUE_KIP_UP.equals(result.cue().id())) {
            stamp(player, MoveKind.KIP);
          }
        });
    for (Id kernel : new Id[] {AgilityMotionIds.KERNEL_SKYRUNNER, AgilityMotionIds.KERNEL_SLIDE,
        AgilityMotionIds.KERNEL_KIP_UP, AgilityMotionIds.KERNEL_AIR_DASH, AgilityMotionIds.KERNEL_WALL_JUMP}) {
      MotionGrant.of(kernel).onAct(LISTENER, (PlayerRef player, MotionResult result) -> {
        List<Spotter> spotters = result.cue() == null ? null : SPOTTERS.get(result.cue().id());
        if (spotters == null) {
          return;
        }
        if (result.velocity() != null) {
          ACTED.put(player.uuid(), result.velocity());
        }
        try {
          spotters.removeIf((Spotter spotter) -> !spotter.heard(player));
        } finally {
          ACTED.remove(player.uuid());
        }
      });
    }
  }

  private AgilityMoves() {
  }

  static @Nullable Skyrunner skyrunner() {
    return PairAbility.owned(Skyrunner.ID, Skyrunner.class);
  }

  static @Nullable Slipstream slipstream() {
    return PairAbility.owned(Slipstream.ID, Slipstream.class);
  }

  static @Nullable Untouchable untouchable() {
    return PairAbility.owned(Untouchable.ID, Untouchable.class);
  }

  static @Nullable AgilityArmorUp armorUp() {
    return PairAbility.owned(AgilityArmorUp.ID, AgilityArmorUp.class);
  }

  static @Nullable AgilityVault vault() {
    return PairAbility.owned(AgilityVault.ID, AgilityVault.class);
  }

  static @Nullable AgilityLadderSlide ladderSlide() {
    return PairAbility.owned(AgilityLadderSlide.ID, AgilityLadderSlide.class);
  }

  static @Nullable AgilityFeatherfoot featherfoot() {
    return PairAbility.owned(AgilityFeatherfoot.ID, AgilityFeatherfoot.class);
  }

  /** {@link Mutations#workingLevel} of {@code parent}. */
  static int level(@Nullable Adaptation<?> parent, PlayerRef player) {
    return Mutations.workingLevel(parent, player);
  }

  /** A named cue of an Agility pair ability; the ability id lets pair palettes apply. */
  static FxCue cue(Id cue, Adaptation<?> ability) {
    return new FxCue(cue, args(ability).build());
  }

  /** Cue arguments that start with the ability id. */
  static FxArgs.Builder args(Adaptation<?> ability) {
    return FxArgs.builder().id("ability", ability.getId());
  }

  /**
   * The velocity the move being spotted threw the player at. Where kernels run the client throws it and the server
   * velocity never holds it, so this is the kernel act's velocity; elsewhere the move set the server velocity itself.
   */
  static Vec3 thrown(PlayerRef player) {
    Vec3 acted = ACTED.get(player.uuid());
    return acted == null ? player.velocity() : acted;
  }

  /** The server tick, the clock every timer here runs on. */
  static long now() {
    return AdaptApi.clock().tick();
  }

  /** Skyrunner's mid-air charges left this airtime; 0 on the ground or without Skyrunner. */
  static int airCharges(PlayerRef player) {
    Skyrunner sky = skyrunner();
    return sky == null ? 0 : sky.charges.getOrDefault(player.uuid(), 0);
  }

  /**
   * Gives back {@code count} mid-air charges, Skyrunner's or else Air Dash's, up to full; false on the ground or when
   * none were spent.
   */
  public static boolean refundAirCharges(PlayerRef player, int count) {
    if (player.isOnGround()) {
      return false;
    }
    boolean any = false;
    for (int given = 0; given < Math.max(1, count); given++) {
      if (!AgilityDash.refundAirCharge(player)) {
        break;
      }
      any = true;
    }
    return any;
  }

  /** The Agility moves {@link #movedWithin} and {@link #lastMove} report. */
  public enum MoveKind { DASH, WALL_JUMP, AIR_JUMP, SUPER_JUMP, SLIDE, KIP, VAULT }

  /** A move and the server tick it started on. */
  public record Move(MoveKind kind, long tick) {
  }

  /** Whether the player made one of {@code kinds} within {@code millis}; every kind when none is named. */
  public static boolean movedWithin(PlayerRef player, long millis, MoveKind... kinds) {
    Map<MoveKind, Long> moved = MOVED_AT.get(player.uuid());
    if (moved == null) {
      return false;
    }
    long since = System.currentTimeMillis() - millis;
    if (kinds.length == 0) {
      for (long at : moved.values()) {
        if (at >= since) {
          return true;
        }
      }
      return false;
    }
    for (MoveKind kind : kinds) {
      Long at = moved.get(kind);
      if (at != null && at >= since) {
        return true;
      }
    }
    return false;
  }

  /** The player's last Agility move, or null when they made none since joining. */
  public static @Nullable Move lastMove(PlayerRef player) {
    return LAST_MOVES.get(player.uuid());
  }

  /** Listen to completed moves, including predicted ones. A dash reported by both parents counts once. */
  public static Subscription onMove(BiConsumer<PlayerRef, MoveKind> listener) {
    WATCHERS.add(listener);
    return () -> WATCHERS.remove(listener);
  }

  private static void stamp(PlayerRef player, MoveKind kind) {
    MOVED_AT.computeIfAbsent(player.uuid(), (UUID ignored) -> Collections.synchronizedMap(new EnumMap<>(MoveKind.class)))
        .put(kind, System.currentTimeMillis());
    Move current = new Move(kind, now());
    if (!current.equals(LAST_MOVES.put(player.uuid(), current))) {
      for (BiConsumer<PlayerRef, MoveKind> listener : WATCHERS) {
        listener.accept(player, kind);
      }
    }
  }

  /**
   * Per-player, per-key counters and target sets for one airtime, cleared on landing, water entry, death, logout and
   * a world change, never on a wall grab. They back every once-per-airtime cap.
   */
  public static final class Airtime {
    private Airtime() {
    }

    /** How many times {@code key} was taken this airtime. */
    public static int count(PlayerRef player, Id key) {
      Map<Id, Integer> counts = AIRTIME_COUNTS.get(player.uuid());
      return counts == null ? 0 : counts.getOrDefault(key, 0);
    }

    /** Takes one use of {@code key} when fewer than {@code most} were taken this airtime. */
    public static boolean take(PlayerRef player, Id key, int most) {
      Map<Id, Integer> counts = AIRTIME_COUNTS.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
      boolean[] taken = {false};
      counts.compute(key, (Id ignored, Integer used) -> {
        int now = used == null ? 0 : used;
        if (now >= most) {
          return used;
        }
        taken[0] = true;
        return now + 1;
      });
      return taken[0];
    }

    /** True the first time this airtime {@code target} is seen for {@code key}. */
    public static boolean first(PlayerRef player, Id key, UUID target) {
      return AIRTIME_TARGETS.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>())
          .computeIfAbsent(key, (Id ignored) -> ConcurrentHashMap.newKeySet()).add(target);
    }

    static void end(UUID player) {
      AIRTIME_COUNTS.remove(player);
      AIRTIME_TARGETS.remove(player);
    }
  }

  /** Wires the airtime and move state into the server's events; Agility's pair registration calls it once. */
  public static void register(ContentRegistrar registrar) {
    registrar.listener(new AirtimeEnds());
    registrar.listener(new PairStateCleanup((UUID player) -> {
      Airtime.end(player);
      MOVED_AT.remove(player);
      LAST_MOVES.remove(player);
    }, () -> {
      AIRTIME_COUNTS.clear();
      AIRTIME_TARGETS.clear();
      MOVED_AT.clear();
      LAST_MOVES.clear();
    }));
  }

  /** Ends an airtime on landing, water entry, death and world change. */
  public static final class AirtimeEnds {
    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerMoveEvent e) {
      PlayerRef player = e.player();
      if ((player.isOnGround() || player.isInWater()) && (AIRTIME_COUNTS.containsKey(player.uuid())
          || AIRTIME_TARGETS.containsKey(player.uuid()))) {
        Airtime.end(player.uuid());
      }
    }

    @Handle
    public void on(PlayerDeathEvent e) {
      Airtime.end(e.player().uuid());
    }

    @Handle
    public void on(PlayerChangedWorldEvent e) {
      Airtime.end(e.player().uuid());
    }
  }

  /** Whether the player holds the latch: sneak, or the Wall Jump binding once it is on a key of its own. */
  static boolean latchHeld(PlayerRef player) {
    return BindingRoute.vanilla(player, AgilityDeclarations.WALL_JUMP) ? player.isSneaking()
        : BindingRoute.down(player, AgilityDeclarations.WALL_JUMP);
  }

  /** Whether Skyrunner holds the player on a wall. */
  static boolean latched(PlayerRef player) {
    if (MotionGrant.live()) {
      return MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER).state(player).phase() == AgilityKernels.LATCHED;
    }
    Skyrunner sky = skyrunner();
    return sky != null && sky.latch.latched(player.uuid());
  }

  /** The wall Skyrunner holds the player on, or null. */
  static @Nullable BlockRef latchedWall(PlayerRef player) {
    if (MotionGrant.live()) {
      MotionState state = MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER).state(player);
      if (state.phase() != AgilityKernels.LATCHED) {
        return null;
      }
      Vec3 normal = state.memory();
      Loc at = player.location().add(-normal.x() * 0.6D, 0.9D, -normal.z() * 0.6D);
      BlockRef wall = at.world().blockAt(at);
      return wall.isAir() ? null : wall;
    }
    Skyrunner sky = skyrunner();
    return sky == null ? null : sky.latch.wall(player.uuid());
  }

  /** Whether Slipstream holds the player in a slide. */
  static boolean sliding(PlayerRef player) {
    Slipstream stream = slipstream();
    return stream != null && stream.sliding(player);
  }

  /** The run speed bonus Slipstream gives the player now, as a share of walking speed. */
  static double runBonus(PlayerRef player) {
    Slipstream stream = slipstream();
    return stream == null ? 0D : stream.runRamp.bonus(player.uuid());
  }

  /** How far Slipstream's run has ramped toward its ceiling, 0 to 1; 0 without Slipstream. */
  static double runProgress(PlayerRef player) {
    Slipstream stream = slipstream();
    int level = level(stream, player);
    if (level <= 0) {
      return 0D;
    }
    double ceiling = stream.getMaximumSpeedBonus(level);
    return ceiling <= 0D ? 0D : Math.min(1D, runBonus(player) / ceiling);
  }

  /** Whether Slipstream's run is at its top speed. */
  static boolean atTopSpeed(PlayerRef player) {
    return player.isSprinting() && runProgress(player) >= FULL_SPEED_SHARE;
  }

  /** The armor Armor-Up's plating gives the player now. */
  static double armorUpArmor(PlayerRef player) {
    AttributeMod plating = player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(AgilityArmorUp.ID.toString(), "plating"));
    return plating == null ? 0D : plating.amount();
  }

  /** Whether a hit primed Untouchable's recovery jump and the jump has not come yet. */
  static boolean kipPrimed(PlayerRef player) {
    Untouchable guard = untouchable();
    return guard != null && guard.struckAt.remaining(player.uuid(), KIP_PRIMED_MILLIS) > 0L;
  }

  /**
   * One pair ability's watch on an Agility move. Where kernels run, the move's kernel act reports it, so the pair fires
   * whatever key the move is bound to; elsewhere the vanilla event that throws the move does, checked in a LOWEST
   * handler and confirmed in a MONITOR handler of the same event. {@code watching} is the pair's own condition, read
   * when the move starts; {@code spotted} runs once per move.
   */
  abstract static class Spotter {
    private final ContentComponent owner;
    private final Predicate<PlayerRef> watching;
    private final Consumer<PlayerRef> spotted;
    private volatile boolean registered;

    Spotter(ContentComponent owner, Id cue, Predicate<PlayerRef> watching, Consumer<PlayerRef> spotted) {
      this.owner = owner;
      this.watching = watching;
      this.spotted = spotted;
      SPOTTERS.computeIfAbsent(cue, (Id key) -> new CopyOnWriteArrayList<>()).add(this);
    }

    /** Whether the vanilla path should take a reading for {@code player}. */
    final boolean watches(PlayerRef player) {
      return !MotionGrant.live() && watching.test(player);
    }

    final void spot(PlayerRef player) {
      spotted.accept(player);
    }

    /** Hears a kernel act; false once the owner was retired, so the spotter is dropped. */
    final boolean heard(PlayerRef player) {
      if (!owner.isRuntimeRegistered()) {
        return !registered;
      }
      registered = true;
      if (watching.test(player)) {
        spotted.accept(player);
      }
      return true;
    }
  }

  /** Spots Skyrunner's air dash, which a left click throws. */
  public static final class DashSpotter extends Spotter {
    private final Map<UUID, Integer> before = new ConcurrentHashMap<>();

    public DashSpotter(ContentComponent owner, Predicate<PlayerRef> watching, Consumer<PlayerRef> spotted) {
      super(owner, AgilityMotionIds.CUE_DASH, watching, spotted);
    }

    /**
     * Calls {@code dashed} once per Air Dash or Skyrunner air dash, on the kernel and the server path, with no event
     * handlers needed; replaces {@code key}'s earlier watcher.
     */
    public static void onDash(Id key, Consumer<PlayerRef> dashed) {
      AgilityDash.onDash(key, (AgilityDash.DashStart start) -> dashed.accept(start.player()));
    }

    /** Call from a LOWEST {@link PlayerInteractEvent} handler. */
    public void before(PlayerInteractEvent e) {
      if (e.action() == InteractAction.LEFT_CLICK_AIR && !e.player().isOnGround() && watches(e.player())) {
        before.put(e.player().uuid(), airCharges(e.player()));
      }
    }

    /** Call from a MONITOR handler of the same event. */
    public void after(PlayerInteractEvent e) {
      Integer was = before.remove(e.player().uuid());
      if (was != null && airCharges(e.player()) < was) {
        spot(e.player());
      }
    }
  }

  /**
   * Spots Skyrunner's high jump: the charged jump off the ground and, unless {@code groundOnly}, the mid-air jump, on
   * the kernel and the server path alike. It needs no event handlers; it stops once the owner is retired.
   */
  public static final class HighJumpSpotter {
    private final Subscription subscription;

    public HighJumpSpotter(ContentComponent owner, boolean groundOnly, Predicate<PlayerRef> watching,
                           Consumer<PlayerRef> spotted) {
      Subscription[] self = new Subscription[1];
      boolean[] registered = {false};
      self[0] = Skyrunner.onMove((PlayerRef player, Skyrunner.Move move) -> {
        if (!owner.isRuntimeRegistered()) {
          if (registered[0] && self[0] != null) {
            self[0].cancel();
          }
          return;
        }
        registered[0] = true;
        boolean high = move == Skyrunner.Move.HIGH_JUMP || (!groundOnly && move == Skyrunner.Move.AIR_JUMP);
        if (high && watching.test(player)) {
          spotted.accept(player);
        }
      });
      subscription = self[0];
    }

    /** Stops spotting. */
    public void cancel() {
      subscription.cancel();
    }
  }

  /** Spots the start of Slipstream's slide, which a sneak toggle starts. */
  static final class SlideSpotter extends Spotter {
    private final Map<UUID, Boolean> before = new ConcurrentHashMap<>();

    SlideSpotter(ContentComponent owner, Predicate<PlayerRef> watching, Consumer<PlayerRef> spotted) {
      super(owner, AgilityMotionIds.CUE_SLIDE, watching, spotted);
    }

    /** Call from a LOWEST {@link PlayerToggleSneakEvent} handler. */
    void before(PlayerToggleSneakEvent e) {
      if (e.isSneaking() && watches(e.player())) {
        before.put(e.player().uuid(), sliding(e.player()));
      }
    }

    /** Call from a MONITOR handler of the same event. */
    void after(PlayerToggleSneakEvent e) {
      Boolean was = before.remove(e.player().uuid());
      if (was != null && !was && sliding(e.player())) {
        spot(e.player());
      }
    }
  }

  /** Spots Untouchable's recovery jump, the Kip-Up that leaving the ground soon after a hit throws. */
  static final class KipSpotter extends Spotter {
    private final Map<UUID, Boolean> before = new ConcurrentHashMap<>();

    KipSpotter(ContentComponent owner, Predicate<PlayerRef> watching, Consumer<PlayerRef> spotted) {
      super(owner, AgilityMotionIds.CUE_KIP_UP, watching, spotted);
    }

    /** Call from a LOWEST {@link PlayerMoveEvent} handler. */
    void before(PlayerMoveEvent e) {
      if (kipPrimed(e.player()) && watches(e.player())) {
        before.put(e.player().uuid(), true);
      }
    }

    /** Call from a MONITOR handler of the same event. */
    void after(PlayerMoveEvent e) {
      if (before.remove(e.player().uuid()) != null && !kipPrimed(e.player())) {
        spot(e.player());
      }
    }
  }

  /** Spots Untouchable's roll, which cancels the fall damage of a fall it can take. */
  static final class RollSpotter {
    private final Map<UUID, Double> before = new ConcurrentHashMap<>();

    /** Call from a LOWEST {@link EntityDamageEvent} handler. */
    void before(EntityDamageEvent e) {
      if (e.cause() == DamageCause.FALL && e.entity() instanceof PlayerRef player && e.damage() > 0D) {
        before.put(player.uuid(), e.damage());
      }
    }

    /**
     * Call from a MONITOR handler marked to receive cancelled events: the fall damage the roll took, or a negative
     * number when that fall made no roll.
     */
    double rolled(EntityDamageEvent e) {
      if (!(e.entity() instanceof PlayerRef player)) {
        return -1D;
      }
      Double damage = before.remove(player.uuid());
      return damage == null || !e.isCancelled() || level(untouchable(), player) <= 0 ? -1D : damage;
    }
  }

  /**
   * Spots a shot Untouchable's sidestep made miss. A hit cancelled by anything else (a PvP region, a protection plugin,
   * a shield) is no dodge, so the spotter reads Untouchable's own dodge counter, which only its sidestep raises.
   */
  static final class DodgeSpotter {
    private static final String DODGES = "agility.untouchable.dodges";
    private final Map<UUID, Double> before = new ConcurrentHashMap<>();

    /** Call from a LOWEST {@link EntityDamageByEntityEvent} handler. */
    void before(EntityDamageByEntityEvent e) {
      if (e.entity() instanceof PlayerRef player && e.damager() instanceof ProjectileRef) {
        before.put(player.uuid(), dodges(player));
      }
    }

    /**
     * Call from a MONITOR handler marked to receive cancelled events: the projectile the sidestep made miss with that
     * hit, or null.
     */
    @Nullable ProjectileRef dodged(EntityDamageByEntityEvent e) {
      if (!(e.entity() instanceof PlayerRef player)) {
        return null;
      }
      Double counted = before.remove(player.uuid());
      if (counted == null || !e.isCancelled() || !(e.damager() instanceof ProjectileRef projectile)
          || level(untouchable(), player) <= 0 || dodges(player) <= counted) {
        return null;
      }
      return projectile;
    }

    private static double dodges(PlayerRef player) {
      PlayerProfile profile = AdaptApi.players().find(player).orElse(null);
      return profile == null ? 0D : profile.stat(DODGES);
    }
  }
}
