package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A concealment source: while an ability's condition holds it wraps the player in Shadowmeld's short veil of
 * invisibility, which Stealth counts as hidden from every creature, and lifts it once the condition ends. A creature
 * watching from close range can be made to break it with {@link #watched}.
 */
final class Cover {
  private static final double WATCH_DOT = 0.2D;
  private static final int MAX_WATCHERS_CHECKED = 32;

  private final Set<UUID> veiled = ConcurrentHashMap.newKeySet();

  /** Veils the player, or renews the veil; true when this call began it. */
  boolean hold(PlayerRef player) {
    StealthVeil.veil(player);
    return veiled.add(player.uuid());
  }

  /** Lifts a veil this cover put on; true when there was one. */
  boolean release(PlayerRef player) {
    if (!veiled.remove(player.uuid())) {
      return false;
    }
    if (player.isOnline()) {
      StealthVeil.unveil(player);
    }
    return true;
  }

  boolean holds(UUID player) {
    return veiled.contains(player);
  }

  void forget(UUID player) {
    veiled.remove(player);
  }

  void clear() {
    veiled.clear();
  }

  /**
   * Whether a mob between {@code nearest} and {@code farthest} blocks away faces the player with a clear line of sight,
   * by Silent Step's facing rule.
   */
  static boolean watched(PlayerRef player, double nearest, double farthest) {
    if (farthest <= 0D || farthest < nearest) {
      return false;
    }
    Loc eye = player.eyeLocation();
    double nearSquared = nearest * nearest;
    double farSquared = farthest * farthest;
    int checked = 0;
    for (EntityRef entity : StealthCore.nearbyEntities(player.location(), farthest,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      if (++checked > MAX_WATCHERS_CHECKED) {
        return false;
      }
      LivingRef mob = (LivingRef) entity;
      double distance = mob.location().distanceSquared(player.location());
      if (mob.isDead() || distance < nearSquared || distance > farSquared) {
        continue;
      }
      Loc mobEye = mob.eyeLocation();
      Vec3 toPlayer = eye.position().subtract(mobEye.position());
      if (toPlayer.lengthSquared() < 1.0E-4D) {
        return true;
      }
      if (mobEye.direction().normalize().dot(toPlayer.normalize()) >= WATCH_DOT && mob.hasLineOfSight(player)) {
        return true;
      }
    }
    return false;
  }
}
