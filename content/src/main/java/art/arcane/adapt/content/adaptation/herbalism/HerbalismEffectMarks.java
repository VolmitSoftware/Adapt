package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Effects an ability granted, remembered by entity because effects carry no tags. Kept in memory only; a mark ends at
 * its expiry, when the entity dies or leaves, or when the effect is gone.
 */
public final class HerbalismEffectMarks {
  private static final Map<UUID, Map<Id, Long>> MARKS = new ConcurrentHashMap<>();

  private HerbalismEffectMarks() {
  }

  public static void mark(LivingRef entity, Id effect, long untilMillis) {
    long now = System.currentTimeMillis();
    for (Map<Id, Long> marks : MARKS.values()) {
      marks.values().removeIf((Long until) -> until <= now);
    }
    MARKS.values().removeIf(Map::isEmpty);
    if (untilMillis <= now) {
      return;
    }
    MARKS.computeIfAbsent(entity.uuid(), (UUID ignored) -> new ConcurrentHashMap<>()).put(effect, untilMillis);
  }

  public static boolean marked(LivingRef entity, Id effect) {
    Map<Id, Long> marks = MARKS.get(entity.uuid());
    if (marks == null) {
      return false;
    }
    if (entity.isDead() || !entity.isValid()) {
      MARKS.remove(entity.uuid());
      return false;
    }
    Long until = marks.get(effect);
    if (until == null) {
      return false;
    }
    if (until <= System.currentTimeMillis() || !entity.hasEffect(effect)) {
      marks.remove(effect);
      if (marks.isEmpty()) {
        MARKS.remove(entity.uuid(), marks);
      }
      return false;
    }
    return true;
  }
}
