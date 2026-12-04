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
  /** Until when each masterworked Seaborne player still counts as wet after leaving water or rain, in epoch millis. */
  private static final Map<UUID, Long> WET_UNTIL = new ConcurrentHashMap<>();

  private SeaborneWet() {
  }

  public static boolean isWet(PlayerRef player) {
    return isSoaked(player) || lingers(player);
  }

  /** In water, swimming, or under rain right now, without the masterwork linger. */
  public static boolean isSoaked(PlayerRef player) {
    return player.isInWater() || player.isSwimming() || isRainingOn(player);
  }

  /** Keeps the player wet until {@code until}; only the Seaborne masterwork perk calls this. */
  public static void linger(UUID player, long until) {
    WET_UNTIL.put(player, until);
  }

  public static void forget(UUID player) {
    WET_UNTIL.remove(player);
  }

  public static void forgetAll() {
    WET_UNTIL.clear();
  }

  /** Still wet from the Seaborne masterwork perk after leaving water or rain; never true for anyone else. */
  public static boolean lingers(PlayerRef player) {
    return lingers(player.uuid(), System.currentTimeMillis());
  }

  static boolean lingers(UUID player, long now) {
    Long until = WET_UNTIL.get(player);
    return until != null && now < until;
  }

  /** Rain falls on the player's feet or head: a storm, open sky, and a biome where it rains rather than snows. */
  public static boolean isRainingOn(PlayerRef player) {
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
