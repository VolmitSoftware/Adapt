package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Wetness checks and the brine regeneration shared by Brine Skin, Tidecaller and their upgrades. */
public final class SeaborneWet {
  private static final int REGEN_DURATION_TICKS = 100;
  private static final int REGEN_REFRESH_THRESHOLD_TICKS = 40;
  private static final Id REGENERATION = Id.minecraft("regeneration");
  /** Live squalls by the player who called them. */
  private static final Map<UUID, Squall> SQUALLS = new ConcurrentHashMap<>();
  /** Players Deepdiver keeps wet after they left water, until epoch millis. */
  private static final Map<UUID, Long> WET_UNTIL = new ConcurrentHashMap<>();
  /** Creatures a Stormlord surge soaked, until epoch millis. */
  private static final Map<UUID, Long> SOAKED = new ConcurrentHashMap<>();

  private SeaborneWet() {
  }

  /** In water, swimming, under rain or a squall, or still wet from Deepdiver right now. */
  public static boolean isWet(PlayerRef player) {
    return player.isInWater() || player.isSwimming() || isRainingOn(player) || stillWet(player.uuid());
  }

  /** Keeps {@code player} wet until {@code until} after they leave water. */
  public static void stayWet(UUID player, long until) {
    WET_UNTIL.merge(player, until, Math::max);
  }

  private static boolean stillWet(UUID player) {
    Long until = WET_UNTIL.get(player);
    if (until == null) {
      return false;
    }
    if (System.currentTimeMillis() < until) {
      return true;
    }
    WET_UNTIL.remove(player, until);
    return false;
  }

  /** Soaks the creature {@code entity} until {@code until}, letting go of soaks that already dried. */
  public static void soak(UUID entity, long until) {
    long now = System.currentTimeMillis();
    SOAKED.values().removeIf((Long dry) -> dry <= now);
    SOAKED.merge(entity, until, Math::max);
  }

  /** Whether a surge soaked {@code entity} and it has not dried yet. */
  public static boolean soaked(UUID entity) {
    Long until = SOAKED.get(entity);
    return until != null && System.currentTimeMillis() < until;
  }

  /**
   * Starts a squall around {@code caller} that lasts until {@code until}; each of the caller's lightning strikes then
   * keeps it up {@code step} millis longer, never past {@code latest}. Only the Seaborne masterwork perk calls this.
   */
  public static void squall(PlayerRef caller, double radius, long until, long step, long latest) {
    SQUALLS.put(caller.uuid(), new Squall(caller, radius, until, step, Math.max(until, latest)));
  }

  /** A lightning strike by {@code caller}: their live squall lasts its step longer. */
  public static void thunder(UUID caller) {
    long now = System.currentTimeMillis();
    SQUALLS.computeIfPresent(caller, (UUID ignored, Squall squall) -> squall.live(now) ? squall.longer() : squall);
  }

  public static void forget(UUID player) {
    SQUALLS.remove(player);
    WET_UNTIL.remove(player);
  }

  public static void forgetAll() {
    SQUALLS.clear();
    WET_UNTIL.clear();
    SOAKED.clear();
  }

  /** Whether {@code caller}'s own squall is still up. */
  public static boolean squalling(UUID caller) {
    Squall squall = SQUALLS.get(caller);
    return squall != null && squall.live(System.currentTimeMillis());
  }

  /** Whether the player stands inside anyone's live squall, which counts as rain. */
  public static boolean inSquall(PlayerRef player) {
    if (SQUALLS.isEmpty()) {
      return false;
    }
    long now = System.currentTimeMillis();
    Loc at = player.location();
    for (Squall squall : SQUALLS.values()) {
      if (!squall.live(now)) {
        SQUALLS.remove(squall.caller().uuid(), squall);
        continue;
      }
      Loc center = squall.caller().location();
      if (center.sameWorld(at) && center.distanceSquared(at) <= squall.radius() * squall.radius()) {
        return true;
      }
    }
    return false;
  }

  /**
   * A squall: who called it, how far it reaches from them, when it ends in epoch millis, how much later each of the
   * caller's strikes moves that end, and the latest it may end.
   */
  private record Squall(PlayerRef caller, double radius, long until, long step, long latest) {
    private boolean live(long now) {
      return now < until && caller.isOnline() && !caller.isDead();
    }

    private Squall longer() {
      return new Squall(caller, radius, Math.min(latest, until + step), step, latest);
    }
  }

  /** Rain falls on the player's feet or head (a storm, open sky, and a biome where it rains rather than snows), or a squall covers them. */
  public static boolean isRainingOn(PlayerRef player) {
    if (inSquall(player)) {
      return true;
    }
    WorldRef world = player.world();
    if (world == null || !world.hasStorm()) {
      return false;
    }
    Loc feet = player.location();
    Loc head = player.eyeLocation();
    return world.isRainingAt(feet.blockX(), feet.blockY(), feet.blockZ())
        || world.isRainingAt(head.blockX(), head.blockY(), head.blockZ());
  }

  /** The player stands in a thunderstorm's rain. */
  public static boolean isInThunderstorm(PlayerRef player) {
    return player.world() != null && player.world().isThundering() && isRainingOn(player);
  }

  public static void refreshRegeneration(PlayerRef player, int amplifier) {
    EffectInstance current = player.effect(REGENERATION);
    if (current == null || current.amplifier() < amplifier || current.durationTicks() <= REGEN_REFRESH_THRESHOLD_TICKS) {
      player.addEffect(EffectInstance.of(REGENERATION, REGEN_DURATION_TICKS, amplifier).withParticles(false));
    }
  }
}
