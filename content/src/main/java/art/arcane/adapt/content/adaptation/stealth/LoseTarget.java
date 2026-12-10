package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Makes a mob lose its target for good: a plain target clear is undone by the mob's target goals or brain on its next
 * tick. Mobs Silent Step cannot fool only have their target cleared, as before, and take it straight back.
 */
public final class LoseTarget {
  private static final Set<Id> DEFAULT_SEES_THROUGH = StealthCore.DEFAULT_TARGETING_BLACKLIST.stream()
      .map((String type) -> Id.minecraft(type.toLowerCase(Locale.ROOT)))
      .collect(Collectors.toUnmodifiableSet());

  private LoseTarget() {
  }

  /** Makes {@code mob} lose its target, on the mob's own thread. */
  public static void drop(MobRef mob) {
    AdaptApi.scheduler().runEntity(mob, () -> dropOwned(mob));
  }

  /** {@link #drop} for a caller already on the mob's thread. */
  public static void dropOwned(MobRef mob) {
    if (seesThrough(mob)) {
      mob.setTarget(null);
      return;
    }
    AdaptApi.platform().host().animals().forgetAggro(mob);
  }

  /** Whether {@code mob} is a type Silent Step cannot fool, such as a warden or the Wither. */
  public static boolean seesThrough(EntityRef mob) {
    StealthCore silentStep = AdaptApi.content().adaptation(StealthCore.ID)
        .filter(StealthCore.class::isInstance).map(StealthCore.class::cast).orElse(null);
    return silentStep != null ? silentStep.isTargetBlacklistType(mob.type()) : DEFAULT_SEES_THROUGH.contains(mob.type());
  }
}
