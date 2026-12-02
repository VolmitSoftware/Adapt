package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Slowed and stopped time where entities tick for real: a slowed creature skips a share of its ticks, so its AI,
 * attacks and limbs all run slower, and a stopped one gets none. Elsewhere every caller keeps its Slowness.
 */
public final class ChronosTime {
  private static final double SHARE_PER_STACK = 0.15D;
  private static final double SLOWEST = 0.1D;

  private ChronosTime() {
  }

  /** Whether entity ticks can be scaled here. */
  public static boolean real() {
    return TimePort.current().entitiesAvailable();
  }

  /** The effect a slow applies here: {@code adapt:slowed_time} where ticks scale, Slowness elsewhere. */
  public static Id slowEffect() {
    return real() ? AdaptIds.Effects.SLOWED_TIME : Id.minecraft("slowness");
  }

  /** The tick rate of a creature slowed with this amplifier: each stack takes {@value #SHARE_PER_STACK} more. */
  public static double slowFactor(int amplifier) {
    return Math.max(SLOWEST, 1D - SHARE_PER_STACK * (Math.max(0, amplifier) + 1));
  }

  /** Slows {@code target}'s ticks for {@code ticks} under the slowed-time effect; false where ticks do not scale. */
  public static boolean slow(LivingRef target, int ticks, int amplifier) {
    if (!real() || !TimePort.current().scale(target, slowFactor(amplifier), Math.max(1, ticks))) {
      return false;
    }
    target.addEffect(EffectInstance.of(AdaptIds.Effects.SLOWED_TIME, Math.max(1, ticks), Math.max(0, amplifier))
        .withAmbient(true));
    return true;
  }

  /** Stops {@code target}'s ticks for {@code ticks}; false where ticks do not scale. */
  public static boolean freeze(EntityRef target, int ticks) {
    if (!real() || !TimePort.current().scale(target, 0D, Math.max(1, ticks))) {
      return false;
    }
    if (target instanceof LivingRef living) {
      living.addEffect(EffectInstance.of(AdaptIds.Effects.SLOWED_TIME, Math.max(1, ticks), 9).withAmbient(true));
    }
    return true;
  }

  /** Lets a frozen or slowed entity run at its own rate again. */
  public static void release(EntityRef target) {
    if (real()) {
      TimePort.current().clear(target);
    }
  }
}
