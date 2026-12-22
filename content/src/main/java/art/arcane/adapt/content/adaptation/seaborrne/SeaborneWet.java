package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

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
  /** Squalls pinned to a place, by the player who called them. */
  private static final Map<UUID, AnchoredSquall> ANCHORED = new ConcurrentHashMap<>();
  /** When each player was last seen in real water by a wetness read, epoch millis. */
  private static final Map<UUID, Long> IN_WATER_AT = new ConcurrentHashMap<>();
  private static final List<WetSource> SOURCES = new CopyOnWriteArrayList<>();

  private SeaborneWet() {
  }

  /** In water, swimming, under rain or a squall, still wet from Deepdiver, or wet by a registered source right now. */
  public static boolean isWet(PlayerRef player) {
    return inWaterOrRain(player) || stillWet(player.uuid()) || wetBySource(player);
  }

  /** {@link #isWet(PlayerRef)} for players; any other creature is wet in water, under rain or while soaked. */
  public static boolean isWet(LivingRef entity) {
    if (entity instanceof PlayerRef player) {
      return isWet(player);
    }
    if (entity.isInWater() || soaked(entity.uuid())) {
      return true;
    }
    WorldRef world = entity.world();
    if (world == null || !world.hasStorm()) {
      return false;
    }
    Loc feet = entity.location();
    Loc head = entity.eyeLocation();
    return world.isRainingAt(feet.blockX(), feet.blockY(), feet.blockZ())
        || world.isRainingAt(head.blockX(), head.blockY(), head.blockZ());
  }

  /** Real water, swimming, rain or a squall only: no Deepdiver linger and no registered source. */
  public static boolean inWaterOrRain(PlayerRef player) {
    if (player.isInWater() || player.isSwimming()) {
      IN_WATER_AT.put(player.uuid(), System.currentTimeMillis());
      return true;
    }
    return isRainingOn(player);
  }

  /**
   * When a wetness read last saw the player in water or swimming, epoch millis; 0 when none has. Read
   * {@link #inWaterOrRain} first for a fresh value.
   */
  public static long leftWaterAt(UUID player) {
    Long at = IN_WATER_AT.get(player);
    return at == null ? 0L : at;
  }

  /** Adds a source {@link #isWet(PlayerRef)} also counts; cancel the subscription to remove it. */
  public static Subscription register(WetSource source) {
    SOURCES.add(source);
    return () -> SOURCES.remove(source);
  }

  private static boolean wetBySource(PlayerRef player) {
    for (WetSource source : SOURCES) {
      if (source.wets(player)) {
        return true;
      }
    }
    return false;
  }

  /** Rain-Fed's grace after drying off at the level {@code player} holds or is lent; 0 below its grace level. */
  public static long rainFedGraceMillis(SeaborneRainFed fed, PlayerRef player) {
    int level = fed.getActiveLevel(player);
    return level <= 0 ? 0L : fed.getGraceMillis(level);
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

  /**
   * Pins a squall at {@code center} until {@code until}: players within {@code radius} who pass {@code counts} read as
   * rained on. One per owner; a later call replaces it.
   */
  public static void squallAt(UUID owner, Loc center, double radius, long until, Predicate<PlayerRef> counts) {
    ANCHORED.put(owner, new AnchoredSquall(center, radius, until, counts));
  }

  public static void forget(UUID player) {
    SQUALLS.remove(player);
    WET_UNTIL.remove(player);
    ANCHORED.remove(player);
    IN_WATER_AT.remove(player);
  }

  public static void forgetAll() {
    SQUALLS.clear();
    WET_UNTIL.clear();
    SOAKED.clear();
    ANCHORED.clear();
    IN_WATER_AT.clear();
  }

  /** Whether {@code caller}'s own squall is still up. */
  public static boolean squalling(UUID caller) {
    Squall squall = SQUALLS.get(caller);
    return squall != null && squall.live(System.currentTimeMillis());
  }

  /** Whether the player stands inside anyone's live squall, which counts as rain. */
  public static boolean inSquall(PlayerRef player) {
    if (SQUALLS.isEmpty() && ANCHORED.isEmpty()) {
      return false;
    }
    long now = System.currentTimeMillis();
    Loc at = player.location();
    for (Map.Entry<UUID, AnchoredSquall> entry : ANCHORED.entrySet()) {
      AnchoredSquall squall = entry.getValue();
      if (now >= squall.until()) {
        ANCHORED.remove(entry.getKey(), squall);
        continue;
      }
      if (squall.center().sameWorld(at) && squall.center().distanceSquared(at) <= squall.radius() * squall.radius()
          && squall.counts().test(player)) {
        return true;
      }
    }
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

  private record AnchoredSquall(Loc center, double radius, long until, Predicate<PlayerRef> counts) {
  }

  /** An extra reason a player counts as wet. */
  @FunctionalInterface
  public interface WetSource {
    boolean wets(PlayerRef player);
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
