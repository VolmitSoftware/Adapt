package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Death Mark's killing blow and the mobs Assassinate and Death Mark may strike. */
public final class StealthExecution {
  private static final Id WARDEN = Id.minecraft("warden");
  private static final long KILL_MEMORY_MILLIS = 1_000L;
  private static final int HARD_MAX_TRACKED = 4_096;
  /** Vanilla armor and enchantment protection each stop at most 80% of a hit, so 25 times the health always lands. */
  private static final double REDUCTION_FLOOR_FACTOR = 25D;
  private static final Map<UUID, Execution> EXECUTED = new ConcurrentHashMap<>();
  private static final Map<UUID, Map<UUID, Long>> EXCLUDED = new ConcurrentHashMap<>();

  private StealthExecution() {
  }

  /** Mobs that may be executed at all: not the attacker, not players, bosses ({@link TargetRules#isBoss}) or wardens. */
  public static boolean isExecutable(PlayerRef attacker, LivingRef target) {
    return !target.uuid().equals(attacker.uuid()) && !(target instanceof PlayerRef) && !TargetRules.isBoss(target)
        && !target.type().equals(WARDEN);
  }

  public static double maxHealth(LivingRef entity) {
    return entity.hasAttribute(Attributes.MAX_HEALTH) ? entity.attributeValue(Attributes.MAX_HEALTH) : entity.health();
  }

  static double executionDamage(double currentHealth) {
    return Math.max(0D, currentHealth);
  }

  public static void applyExecutionDamage(EntityDamageByEntityEvent event, double currentHealth) {
    event.setDamage(executionDamage(currentHealth));
    event.setIgnoreReductions(true);
  }

  /**
   * Executes {@code target} for {@code player} when it is executable and its max health is at most {@code cap}. On a
   * hit the hit becomes the killing blow; otherwise the target takes ability damage credited to the player, so loot,
   * XP and farmed rules are the normal kill rules. Unless {@code skipCooldown}, Death Mark's cooldown must be ready and
   * restarts; {@code xp} pays Death Mark's execution XP. Claimed creatures ({@link TargetRules#claimed}) are never
   * executed. Never reported through {@link DeathMark#onOutcome}.
   */
  public static boolean execute(PlayerRef player, LivingRef target, double cap, boolean skipCooldown, boolean xp,
                                @Nullable EntityDamageByEntityEvent hit) {
    if (player == null || target == null || !target.isValid() || target.isDead() || !isExecutable(player, target)
        || TargetRules.claimed(target)) {
      return false;
    }
    double max = maxHealth(target);
    if (max <= 0D || max > cap) {
      return false;
    }
    DeathMark mark = deathMark();
    if (mark != null && !mark.spendExecution(player, target, skipCooldown, xp)) {
      return false;
    }
    remember(EXECUTED, target.uuid(), new Execution(player.uuid(), AdaptApi.clock().millis()));
    if (hit != null) {
      applyExecutionDamage(hit, target.health());
    } else {
      AbilityDamage.deal(target, Math.max(1D, target.health() * REDUCTION_FLOOR_FACTOR), player);
    }
    return true;
  }

  /** The player's live Death Mark cap for {@code target} after every cap modifier; 0 without Death Mark. */
  public static double cap(PlayerRef player, LivingRef target) {
    DeathMark mark = deathMark();
    return mark == null || player == null || target == null ? 0D : mark.cap(player, target);
  }

  /** Death Mark ignores {@code target} for {@code attacker} until {@code untilMillis}. */
  public static void exclude(LivingRef target, UUID attacker, long untilMillis) {
    if (target == null || attacker == null || untilMillis <= AdaptApi.clock().millis()) {
      return;
    }
    if (EXCLUDED.size() >= HARD_MAX_TRACKED && !EXCLUDED.containsKey(target.uuid())) {
      long now = AdaptApi.clock().millis();
      for (Map<UUID, Long> attackers : EXCLUDED.values()) {
        attackers.values().removeIf((Long until) -> until <= now);
      }
      EXCLUDED.values().removeIf(Map::isEmpty);
      if (EXCLUDED.size() >= HARD_MAX_TRACKED) {
        return;
      }
    }
    EXCLUDED.computeIfAbsent(target.uuid(), (UUID id) -> new ConcurrentHashMap<>()).merge(attacker, untilMillis, Math::max);
  }

  /** Whether {@link #exclude} keeps Death Mark off {@code target} for {@code attacker} now. */
  public static boolean isExcluded(LivingRef target, UUID attacker) {
    Map<UUID, Long> attackers = target == null ? null : EXCLUDED.get(target.uuid());
    Long until = attackers == null || attacker == null ? null : attackers.get(attacker);
    return until != null && until > AdaptApi.clock().millis();
  }

  /** The player whose execution killed {@code victim} within the last second; null otherwise. */
  public static @Nullable UUID executedBy(LivingRef victim) {
    Execution execution = victim == null ? null : EXECUTED.get(victim.uuid());
    return execution != null && AdaptApi.clock().millis() - execution.at() <= KILL_MEMORY_MILLIS
        ? execution.player() : null;
  }

  private static @Nullable DeathMark deathMark() {
    return AdaptApi.content().adaptation(DeathMark.ID).filter(DeathMark.class::isInstance).map(DeathMark.class::cast)
        .orElse(null);
  }

  private static void remember(Map<UUID, Execution> map, UUID key, Execution value) {
    if (map.size() >= HARD_MAX_TRACKED) {
      long now = AdaptApi.clock().millis();
      map.values().removeIf((Execution old) -> now - old.at() > KILL_MEMORY_MILLIS);
      if (map.size() >= HARD_MAX_TRACKED) {
        return;
      }
    }
    map.put(key, value);
  }

  static void clear() {
    EXECUTED.clear();
    EXCLUDED.clear();
  }

  private record Execution(UUID player, long at) {
  }
}
