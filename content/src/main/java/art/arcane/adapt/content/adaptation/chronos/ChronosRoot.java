package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Aberrant Touch's root: heavy slowness and a dead stop. */
public final class ChronosRoot {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  private ChronosRoot() {
  }

  /** A root for abilities that promise a freeze: a creeper's fuse stops with it. */
  public static void freeze(LivingRef target, int durationTicks, int amplifier) {
    root(target, durationTicks, amplifier);
    FrozenFuse.hold(target, durationTicks);
  }

  /** Where entities tick for real the root stops the target's ticks outright; elsewhere heavy Slowness and a stop. */
  public static void root(LivingRef target, int durationTicks, int amplifier) {
    if (ChronosTime.freeze(target, durationTicks)) {
      return;
    }
    target.addEffect(EffectInstance.of(SLOWNESS, durationTicks, amplifier).withAmbient(true));
    target.setVelocity(Vec3.ZERO);
  }
}
