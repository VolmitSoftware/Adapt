package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;

/** Runs the Regeneration on a fake creature the way a server tick does. */
public final class VanillaRegeneration {
  private static final Id REGENERATION = Id.minecraft("regeneration");

  private VanillaRegeneration() {
  }

  /** One server tick: it heals when the ticks left divide by its interval, then counts down. False without the effect. */
  public static boolean tick(FakeLiving living) {
    EffectInstance active = living.effect(REGENERATION);
    if (active == null) {
      return false;
    }
    int interval = 50 >> active.amplifier();
    boolean heals = interval <= 0 || active.durationTicks() % interval == 0;
    living.removeEffect(REGENERATION);
    if (active.durationTicks() > 1) {
      living.addEffect(EffectInstance.of(REGENERATION, active.durationTicks() - 1, active.amplifier()));
    }
    return heals;
  }
}
