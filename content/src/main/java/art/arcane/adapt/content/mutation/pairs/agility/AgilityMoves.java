package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.agility.AgilityFeatherfoot;
import art.arcane.adapt.content.adaptation.agility.AgilityLadderSlide;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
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

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the abilities Agility leads read from the agility moves they build on. A player who mutated Agility runs Wind
 * Up, Slipstream Slide and Marathoner as Slipstream; Wall Jump, Super Jump and Air Dash as Skyrunner; Cat Reflexes,
 * Roll Landing and Kip-Up as Untouchable; those originals read level 0. Armor-Up, Vault, Ladder Slide and Featherfoot
 * keep running as themselves. Each spotter takes a reading in a LOWEST handler, before the move's own handler, and
 * compares it in a MONITOR handler after it ran.
 */
final class AgilityMoves {
  private static final long KIP_PRIMED_MILLIS = 5_000L;
  private static final double FULL_SPEED_SHARE = 0.98D;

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

  /** The level {@code parent} acts at for {@code player} now; 0 when it is missing or disabled. */
  static int level(@Nullable Adaptation<?> parent, PlayerRef player) {
    return parent == null || !parent.isEnabled() ? 0 : parent.getActiveLevel(player);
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

  /** Whether Skyrunner holds the player on a wall. */
  static boolean latched(PlayerRef player) {
    Skyrunner sky = skyrunner();
    return sky != null && sky.latch.latched(player.uuid());
  }

  /** The wall Skyrunner holds the player on, or null. */
  static @Nullable BlockRef latchedWall(PlayerRef player) {
    Skyrunner sky = skyrunner();
    return sky == null ? null : sky.latch.wall(player.uuid());
  }

  /** Whether Slipstream holds the player in a slide. */
  static boolean sliding(PlayerRef player) {
    Slipstream stream = slipstream();
    return stream != null && stream.slide.sliding(player.uuid());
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

  /** Spots Skyrunner's air dash from the left click that throws it. */
  static final class DashSpotter {
    private final Map<UUID, Integer> before = new ConcurrentHashMap<>();

    /** Call from a LOWEST {@link PlayerInteractEvent} handler. */
    void before(PlayerInteractEvent e) {
      if (e.action() == InteractAction.LEFT_CLICK_AIR && !e.player().isOnGround()) {
        before.put(e.player().uuid(), airCharges(e.player()));
      }
    }

    /** Call from a MONITOR handler of the same event: true when that click threw a dash. */
    boolean dashed(PlayerInteractEvent e) {
      Integer was = before.remove(e.player().uuid());
      return was != null && airCharges(e.player()) < was;
    }
  }

  /** Spots Skyrunner's wall jump, the launch off a wall that letting go of sneak throws. */
  static final class ReleaseSpotter {
    private final Map<UUID, Integer> before = new ConcurrentHashMap<>();

    /** Call from a LOWEST {@link PlayerToggleSneakEvent} handler. */
    void before(PlayerToggleSneakEvent e) {
      if (!e.isSneaking() && latched(e.player())) {
        before.put(e.player().uuid(), airCharges(e.player()));
      }
    }

    /** Call from a MONITOR handler of the same event: true when that toggle launched the player off the wall. */
    boolean released(PlayerToggleSneakEvent e) {
      Integer was = before.remove(e.player().uuid());
      return was != null && !latched(e.player()) && airCharges(e.player()) < was;
    }
  }

  /** Spots the start of Slipstream's slide, which a sneak toggle starts. */
  static final class SlideSpotter {
    private final Map<UUID, Boolean> before = new ConcurrentHashMap<>();

    /** Call from a LOWEST {@link PlayerToggleSneakEvent} handler. */
    void before(PlayerToggleSneakEvent e) {
      if (e.isSneaking()) {
        before.put(e.player().uuid(), sliding(e.player()));
      }
    }

    /** Call from a MONITOR handler of the same event: true when that toggle started a slide. */
    boolean started(PlayerToggleSneakEvent e) {
      Boolean was = before.remove(e.player().uuid());
      return was != null && !was && sliding(e.player());
    }
  }

  /** Spots Untouchable's recovery jump, the Kip-Up that leaving the ground soon after a hit throws. */
  static final class KipSpotter {
    private final Map<UUID, Boolean> before = new ConcurrentHashMap<>();

    /** Call from a LOWEST {@link PlayerMoveEvent} handler. */
    void before(PlayerMoveEvent e) {
      if (kipPrimed(e.player())) {
        before.put(e.player().uuid(), true);
      }
    }

    /** Call from a MONITOR handler of the same event: true when that move launched the recovery jump. */
    boolean kipped(PlayerMoveEvent e) {
      return before.remove(e.player().uuid()) != null && !kipPrimed(e.player());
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

  /** Spots a shot Untouchable's sidestep made miss. */
  static final class DodgeSpotter {
    private final Map<UUID, Boolean> before = new ConcurrentHashMap<>();

    /** Call from a LOWEST {@link EntityDamageByEntityEvent} handler. */
    void before(EntityDamageByEntityEvent e) {
      if (e.entity() instanceof PlayerRef player && e.damager() instanceof ProjectileRef && player.isSprinting()) {
        before.put(player.uuid(), true);
      }
    }

    /**
     * Call from a MONITOR handler marked to receive cancelled events: the projectile the sidestep made miss with that
     * hit, or null.
     */
    @Nullable ProjectileRef dodged(EntityDamageByEntityEvent e) {
      if (!(e.entity() instanceof PlayerRef player) || before.remove(player.uuid()) == null || !e.isCancelled()
          || !(e.damager() instanceof ProjectileRef projectile) || level(untouchable(), player) <= 0) {
        return null;
      }
      return projectile;
    }
  }
}
