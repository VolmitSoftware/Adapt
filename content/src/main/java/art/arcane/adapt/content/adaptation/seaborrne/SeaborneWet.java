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

  private SeaborneWet() {
  }

  /** In water, swimming, or under rain or a squall right now. */
  public static boolean isWet(PlayerRef player) {
    return player.isInWater() || player.isSwimming() || isRainingOn(player);
  }

  /** Starts a squall around {@code caller} that lasts until {@code until}; only the Seaborne masterwork perk calls this. */
  public static void squall(PlayerRef caller, double radius, long until) {
    SQUALLS.put(caller.uuid(), new Squall(caller, radius, until));
  }

  public static void forget(UUID player) {
    SQUALLS.remove(player);
  }

  public static void forgetAll() {
    SQUALLS.clear();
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

  /** A squall: who called it, how far it reaches from them, and when it ends in epoch millis. */
  private record Squall(PlayerRef caller, double radius, long until) {
    private boolean live(long now) {
      return now < until && caller.isOnline() && !caller.isDead();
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
