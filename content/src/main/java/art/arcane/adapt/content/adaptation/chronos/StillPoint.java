package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Time Bomb, Stasis Field, Aberrant Touch and Temporal Echo: a hit on a mob inside your own Stasis Field
 * adds more than one Aberrant Touch stack.
 */
public final class StillPoint {
  public static final Id ID = Id.adapt("chronos/still_point");
  public static final List<Id> MEMBERS = List.of(ChronosTimeBomb.ID, ChronosStasisField.ID, ChronosAberrantTouch.ID,
      ChronosTemporalEcho.ID);

  private StillPoint() {
  }

  /** The Aberrant Touch stacks one hit of {@code attacker}'s adds to {@code target}: the Mastery's on a mob their own live field holds, else 1. */
  static int stacks(ChronosAberrantTouch touch, PlayerRef attacker, LivingRef target) {
    if (target instanceof PlayerRef || !touch.mastery(attacker, ID) || !(touch.getSkill().getAdaptations().stream()
        .filter(ChronosStasisField.class::isInstance).findFirst().orElse(null) instanceof ChronosStasisField field)
        || field.holdsUntil(attacker.uuid(), target) <= System.currentTimeMillis()) {
      return 1;
    }
    return Math.max(1, touch.getConfig().masteryStillPointStacks);
  }
}
