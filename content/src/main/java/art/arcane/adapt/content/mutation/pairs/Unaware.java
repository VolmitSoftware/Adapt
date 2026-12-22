package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Whether a creature has lost track of a player, the way a hit from hiding is judged. */
public final class Unaware {
  private static final Map<UUID, Map<UUID, Long>> FORCED = new ConcurrentHashMap<>();

  private Unaware() {
  }

  /**
   * True while an ability {@link #force forces} it, when Stealth's own detection says the player is unseen by
   * {@code target}, or when {@code target} is not after the player and the player is invisible, out of its line of
   * sight, or in its rear half.
   */
  public static boolean of(PlayerRef player, LivingRef target) {
    if (forced(target, player.uuid())) {
      return true;
    }
    StealthCore core = PairAbility.owned(StealthCore.ID, StealthCore.class);
    if (core != null && core.isEnabled() && core.unseenByDetection(player, target)) {
      return true;
    }
    if (target instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
      return false;
    }
    return player.isInvisible() || !target.hasLineOfSight(player) || rear(player, target);
  }

  /** The player stands in the target's rear half, behind the way it faces. */
  public static boolean rear(PlayerRef player, LivingRef target) {
    Vec3 facing = target.eyeLocation().direction();
    Vec3 toPlayer = player.location().position().subtract(target.location().position());
    return toPlayer.lengthSquared() > 1.0E-6D && facing.dot(toPlayer.normalize()) < 0D;
  }

  /**
   * Makes {@link #of} true for this mob and player until {@code untilMillis}, its death or {@link #release}. Players,
   * bosses and wardens are never forced.
   */
  public static void force(LivingRef mob, UUID player, long untilMillis) {
    if (mob instanceof PlayerRef || TargetRules.isBoss(mob) || mob.isDead()) {
      return;
    }
    long now = AdaptApi.clock().millis();
    FORCED.values().forEach((Map<UUID, Long> players) -> players.values().removeIf((Long until) -> until <= now));
    FORCED.values().removeIf(Map::isEmpty);
    if (untilMillis > now) {
      FORCED.computeIfAbsent(mob.uuid(), (UUID id) -> new ConcurrentHashMap<>()).put(player, untilMillis);
    }
  }

  /** Ends a {@link #force} early, such as when the mob leaves the cover that hid the player or the player hits it. */
  public static void release(LivingRef mob, UUID player) {
    Map<UUID, Long> players = FORCED.get(mob.uuid());
    if (players != null) {
      players.remove(player);
    }
  }

  private static boolean forced(LivingRef mob, UUID player) {
    Map<UUID, Long> players = FORCED.get(mob.uuid());
    Long until = players == null ? null : players.get(player);
    if (until == null) {
      return false;
    }
    if (mob.isDead() || !mob.isValid() || until <= AdaptApi.clock().millis()) {
      players.remove(player);
      return false;
    }
    return true;
  }
}
