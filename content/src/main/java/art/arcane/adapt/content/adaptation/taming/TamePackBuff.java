package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;

/** Timed speed and regeneration on a pet near its owner, granted again while the pet stays there. */
public final class TamePackBuff {
  private static final Id REGENERATION = Id.minecraft("regeneration");

  private TamePackBuff() {
  }

  /** Grants the buffs for {@code durationTicks} on the pet's thread; speed is keyed to {@code owner}'s name. */
  public static void apply(Adaptation<?> owner, LivingRef pet, int amplifier, int durationTicks, boolean speed,
                           boolean regeneration) {
    if (durationTicks > 0 && speed) {
      AdaptAttributeService.get().applyTimed(
          pet,
          owner.getId().toString(),
          "speed",
          Attributes.MOVEMENT_SPEED,
          speedScalar(amplifier),
          AttributeOperation.ADD_MULTIPLIED_TOTAL,
          durationTicks);
    }
    if (regeneration) {
      regenerate(pet, amplifier, durationTicks);
    }
  }

  /**
   * Regeneration for {@code durationTicks} on the pet's thread, safe to grant again at any pace. It heals only when its remaining ticks divide by an interval, so a refresh adds whole intervals to what is
   * left instead of starting over before that tick is reached.
   */
  public static void regenerate(LivingRef pet, int amplifier, int durationTicks) {
    EffectInstance active = pet.effect(REGENERATION);
    int ticks = durationTicks;
    if (active != null && active.amplifier() == amplifier) {
      int remaining = active.durationTicks();
      if (remaining < 0 || remaining >= durationTicks) {
        return;
      }
      int interval = healInterval(amplifier);
      ticks = remaining + (durationTicks - remaining + interval - 1) / interval * interval;
    }
    pet.addEffect(EffectInstance.of(REGENERATION, ticks, amplifier).withParticles(false).withIcon(false));
  }

  /** Ticks between two heals of vanilla Regeneration. */
  private static int healInterval(int amplifier) {
    return Math.max(1, 50 >> amplifier);
  }

  static double speedScalar(int amplifier) {
    return 0.2D * (Math.max(0, amplifier) + 1);
  }
}
