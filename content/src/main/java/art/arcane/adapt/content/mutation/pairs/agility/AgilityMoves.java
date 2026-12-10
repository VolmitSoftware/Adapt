package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.agility.AgilityFeatherfoot;
import art.arcane.adapt.content.adaptation.agility.AgilityLadderSlide;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AgilityDeclarations;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What the abilities Agility leads read from the agility moves they build on. A player who mutated Agility runs Wind
 * Up, Slipstream Slide and Marathoner as Slipstream; Wall Jump, Super Jump and Air Dash as Skyrunner; Cat Reflexes,
 * Roll Landing and Kip-Up as Untouchable; those originals read level 0. Armor-Up, Vault, Ladder Slide and Featherfoot
 * keep running as themselves. Spotters report the moves a pair ability reacts to; see {@link Spotter}.
 */
final class AgilityMoves {
  private static final long KIP_PRIMED_MILLIS = 5_000L;
  private static final double FULL_SPEED_SHARE = 0.98D;
  private static final Id LISTENER = Id.adapt("agility/moves");
  private static final Map<Id, List<Spotter>> SPOTTERS = new ConcurrentHashMap<>();
  private static final Map<UUID, Vec3> ACTED = new ConcurrentHashMap<>();

  static {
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

  /** The server tick, the clock every timer here runs on. */
  /**
   * The velocity the move being spotted threw the player at. Where kernels run the client throws it and the server
   * velocity never holds it, so this is the kernel act's velocity; elsewhere the move set the server velocity itself.
   */
  static Vec3 thrown(PlayerRef player) {
    Vec3 acted = ACTED.get(player.uuid());
    return acted == null ? player.velocity() : acted;
  }

  static long now() {
    return AdaptApi.clock().tick();
  }

  /** Skyrunner's mid-air charges left this airtime; 0 on the ground or without Skyrunner. */
  static int airCharges(PlayerRef player) {
    Skyrunner sky = skyrunner();
    return sky == null ? 0 : sky.charges.getOrDefault(player.uuid(), 0);
  }

  /** Gives back {@code count} of Skyrunner's mid-air charges, up to full; false on the ground or when already full. */
  static boolean refundAirCharges(PlayerRef player, int count) {
    Skyrunner sky = skyrunner();
    int level = level(sky, player);
    Integer left = sky == null ? null : sky.charges.get(player.uuid());
    if (level <= 0 || left == null || player.isOnGround()) {
      return false;
    }
    int full = sky.getMidAirCharges(level);
    if (left >= full) {
      return false;
    }
    sky.setCharges(player, Math.min(full, left + Math.max(1, count)), full);
    return true;
  }

  /** Whether the player holds the latch: sneak, or the Wall Jump binding once it is on a key of its own. */
  static boolean latchHeld(PlayerRef player) {
    return BindingRoute.vanilla(player, AgilityDeclarations.WALL_JUMP) ? player.isSneaking()
        : BindingRoute.down(player, AgilityDeclarations.WALL_JUMP);
  }

  /** Whether the player holds Roll Landing: sneak, or its binding once it is on a key of its own. */
  static boolean rollHeld(PlayerRef player) {
    return BindingRoute.vanilla(player, AgilityDeclarations.ROLL) ? player.isSneaking()
        : BindingRoute.down(player, AgilityDeclarations.ROLL);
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
  static final class DashSpotter extends Spotter {
    private final Map<UUID, Integer> before = new ConcurrentHashMap<>();

    DashSpotter(ContentComponent owner, Predicate<PlayerRef> watching, Consumer<PlayerRef> spotted) {
      super(owner, AgilityMotionIds.CUE_DASH, watching, spotted);
    }

    /** Call from a LOWEST {@link PlayerInteractEvent} handler. */
    void before(PlayerInteractEvent e) {
      if (e.action() == InteractAction.LEFT_CLICK_AIR && !e.player().isOnGround() && watches(e.player())) {
        before.put(e.player().uuid(), airCharges(e.player()));
      }
    }

    /** Call from a MONITOR handler of the same event. */
    void after(PlayerInteractEvent e) {
      Integer was = before.remove(e.player().uuid());
      if (was != null && airCharges(e.player()) < was) {
        spot(e.player());
      }
    }
  }

  /** Spots Skyrunner's wall jump, the launch off a wall that letting go of the latch throws. */
  static final class ReleaseSpotter extends Spotter {
    private final Map<UUID, Integer> before = new ConcurrentHashMap<>();

    ReleaseSpotter(ContentComponent owner, Predicate<PlayerRef> watching, Consumer<PlayerRef> spotted) {
      super(owner, AgilityMotionIds.CUE_WALL_KICK, watching, spotted);
    }

    /** Call from a LOWEST {@link PlayerToggleSneakEvent} handler. */
    void before(PlayerToggleSneakEvent e) {
      if (!e.isSneaking() && latched(e.player()) && watches(e.player())) {
        before.put(e.player().uuid(), airCharges(e.player()));
      }
    }

    /** Call from a MONITOR handler of the same event. */
    void after(PlayerToggleSneakEvent e) {
      Integer was = before.remove(e.player().uuid());
      if (was != null && !latched(e.player()) && airCharges(e.player()) < was) {
        spot(e.player());
      }
    }
  }

  /** Spots Skyrunner's latch onto a wall, which holding the latch in the air beside one starts. */
  static final class LatchSpotter extends Spotter {
    private final Map<UUID, Boolean> before = new ConcurrentHashMap<>();

    LatchSpotter(ContentComponent owner, Predicate<PlayerRef> watching, Consumer<PlayerRef> spotted) {
      super(owner, AgilityMotionIds.CUE_WALL_LATCH, watching, spotted);
    }

    /** Call from a LOWEST {@link PlayerToggleSneakEvent} handler. */
    void before(PlayerToggleSneakEvent e) {
      if (e.isSneaking() && watches(e.player())) {
        before.put(e.player().uuid(), latched(e.player()));
      }
    }

    /** Call from a MONITOR handler of the same event. */
    void after(PlayerToggleSneakEvent e) {
      Boolean was = before.remove(e.player().uuid());
      if (was != null && !was && latched(e.player())) {
        spot(e.player());
      }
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
      if (e.entity() instanceof PlayerRef player && e.damager() instanceof ProjectileRef && player.isSprinting()) {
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
