package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The push and the effects the earth moves of Blocking leading Excavation put on a creature. */
final class EarthShove {
  static final Id SLOWNESS = Id.minecraft("slowness");
  static final Id BLINDNESS = Id.minecraft("blindness");

  private EarthShove() {
  }

  /** Throws {@code target} along the level part of {@code away} at {@code speed}, up at {@code lift}, keeping a quarter of its own motion. */
  static void shove(LivingRef target, Vec3 away, double speed, double lift) {
    Vec3 flat = away.withY(0D);
    Vec3 level = flat.lengthSquared() > 1.0E-4D ? flat.normalize() : new Vec3(1D, 0D, 0D);
    target.setVelocity(target.velocity().multiply(0.25D).add(level.multiply(speed).withY(lift)));
  }

  static void effect(LivingRef target, Id effect, int ticks, int amplifier) {
    if (ticks > 0) {
      target.addEffect(EffectInstance.of(effect, ticks, amplifier).withParticles(false));
    }
  }
}
