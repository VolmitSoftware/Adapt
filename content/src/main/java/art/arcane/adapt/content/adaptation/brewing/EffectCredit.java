package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who gets the kill when poison, wither, fire or bleeding finishes a creature. Paths that set a creature burning or
 * bleeding, or apply an effect no potion event reports, mark it; poison and wither fall back to {@link EffectOwners}.
 */
public final class EffectCredit {
  public static final Id POISON = Id.minecraft("poison");
  public static final Id WITHER = Id.minecraft("wither");
  public static final Id FIRE = Id.adapt("credit/fire");
  public static final Id BLEED = Id.adapt("credit/bleed");
  private static final Map<UUID, Map<Id, Mark>> MARKS = new ConcurrentHashMap<>();

  private EffectCredit() {
  }

  private record Mark(UUID owner, long untilMillis) {
  }

  /** Credits {@code owner} with {@code effect} on {@code target} until {@code untilMillis}. */
  public static void mark(LivingRef target, Id effect, UUID owner, long untilMillis) {
    long now = AdaptApi.clock().millis();
    Map<Id, Mark> marks = MARKS.computeIfAbsent(target.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    marks.values().removeIf((Mark mark) -> mark.untilMillis() <= now);
    marks.put(effect, new Mark(owner, untilMillis));
  }

  /** The player credited with damage of {@code cause} on {@code target}, or null when nobody is. */
  public static @Nullable UUID owner(LivingRef target, DamageCause cause) {
    Id effect = effectOf(cause);
    if (effect == null) {
      return null;
    }
    Map<Id, Mark> marks = MARKS.get(target.uuid());
    Mark mark = marks == null ? null : marks.get(effect);
    if (mark != null && mark.untilMillis() > AdaptApi.clock().millis()) {
      return mark.owner();
    }
    return POISON.equals(effect) || WITHER.equals(effect) ? EffectOwners.owner(target, effect) : null;
  }

  /** The credited effect behind a damage cause; bleeding deals magic damage. */
  static @Nullable Id effectOf(DamageCause cause) {
    return switch (cause) {
      case POISON -> POISON;
      case WITHER -> WITHER;
      case FIRE, FIRE_TICK -> FIRE;
      case MAGIC -> BLEED;
      default -> null;
    };
  }

  static void forget(UUID target) {
    MARKS.remove(target);
  }

  static void clear() {
    MARKS.clear();
  }
}
