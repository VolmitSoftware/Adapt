package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Marks that make one mob lose sight of one player for a while: {@link StealthCore#unseenBy} answers true for the pair,
 * the mob may not target that player, and a mob already on the player drops it. Bosses
 * ({@link TargetRules#isBoss}) and wardens are never marked.
 */
public final class StealthUnseen {
  private static final Id WARDEN = Id.minecraft("warden");
  private static final int HARD_MAX_MARKED_MOBS = 4_096;
  private static final Map<UUID, Map<UUID, Long>> MARKS = new ConcurrentHashMap<>();

  private StealthUnseen() {
  }

  public static void mark(MobRef mob, PlayerRef owner, int ticks) {
    if (mob == null || owner == null || ticks <= 0 || TargetRules.isBoss(mob) || WARDEN.equals(mob.type())) {
      return;
    }
    long now = AdaptApi.clock().millis();
    if (MARKS.size() >= HARD_MAX_MARKED_MOBS && !MARKS.containsKey(mob.uuid())) {
      prune(now);
      if (MARKS.size() >= HARD_MAX_MARKED_MOBS) {
        return;
      }
    }
    MARKS.computeIfAbsent(mob.uuid(), (UUID id) -> new ConcurrentHashMap<>())
        .merge(owner.uuid(), now + (ticks * 50L), Math::max);
    LivingRef target = mob.target();
    if (target != null && target.uuid().equals(owner.uuid())) {
      LoseTarget.drop(mob);
    }
  }

  /** {@link #marked}, for callers that read it as a question about the mark. */
  public static boolean isMarked(MobRef mob, PlayerRef owner) {
    return marked(mob, owner);
  }

  /** True while a mark from {@code owner} is live on {@code mob}. */
  public static boolean marked(MobRef mob, PlayerRef owner) {
    if (mob == null || owner == null) {
      return false;
    }
    Map<UUID, Long> owners = MARKS.get(mob.uuid());
    if (owners == null) {
      return false;
    }
    Long until = owners.get(owner.uuid());
    if (until == null) {
      return false;
    }
    if (until > AdaptApi.clock().millis()) {
      return true;
    }
    owners.remove(owner.uuid(), until);
    if (owners.isEmpty()) {
      MARKS.remove(mob.uuid(), owners);
    }
    return false;
  }

  static void forget(UUID player) {
    for (Map<UUID, Long> owners : MARKS.values()) {
      owners.remove(player);
    }
    MARKS.values().removeIf(Map::isEmpty);
  }

  static void clear() {
    MARKS.clear();
  }

  private static void prune(long now) {
    for (Map<UUID, Long> owners : MARKS.values()) {
      owners.values().removeIf((Long until) -> until <= now);
    }
    MARKS.values().removeIf(Map::isEmpty);
  }
}
