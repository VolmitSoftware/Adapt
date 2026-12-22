package art.arcane.adapt.api.mutation;

import art.arcane.adapt.platform.entity.EntityRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * What a signature did. A lasting effect names the entity it follows and how long it runs, so the
 * engine can play the quiet lingering tick for exactly that long.
 *
 * <p>A run in which nothing landed starts no cooldown and plays no cue. A landed run that is not voiced starts the
 * cooldown but plays neither the pair's sounds nor the hand gesture.
 *
 * @param landed       whether the effect did anything
 * @param voiced       whether the engine plays the pair's activation sounds and hand gesture for it
 * @param lingerOn     the entity a lasting effect follows; null for an instant one
 * @param lastingTicks how many ticks a lasting effect runs; 0 for an instant one
 */
@ApiStatus.Experimental
public record Outcome(boolean landed, boolean voiced, @Nullable EntityRef lingerOn, int lastingTicks) {
  /** Nothing happened, such as no valid target in reach. */
  public static final Outcome MISSED = new Outcome(false, false, null, 0);
  /** The effect happened at once and is over. */
  public static final Outcome INSTANT = new Outcome(true, true, null, 0);
  /**
   * The effect happened at once and is over, but repeats a use that already sounded, such as a refresh inside a
   * running window or the second target of one use. It plays no activation sound and no hand gesture.
   */
  public static final Outcome QUIET = new Outcome(true, false, null, 0);

  /** An effect that landed and runs on {@code entity} for {@code ticks} ticks, at least 1. */
  public static Outcome lasting(EntityRef entity, int ticks) {
    return new Outcome(true, true, entity, Math.max(1, ticks));
  }

  /** Whether this is a landed effect with an entity to follow and a duration above 0. */
  public boolean lasts() {
    return landed && lingerOn != null && lastingTicks > 0;
  }
}
