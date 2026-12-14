package art.arcane.adapt.content.golem.plinth;

import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Where a plinth item display stands, as a share of its way into the core: 0 resting on its block, 1 shrunk to a seed
 * in the core. Pedestal items ride the vortex arms, each on its own window of the ritual so their starts and arrivals
 * fall a few ticks apart; the center item rises into the core and shrinks there as the last pedestal item arrives.
 * Translations are offsets from the display's resting position, so share 0 is the resting pose.
 */
final class PlinthMotion {
  static final float ITEM_SCALE = 0.5F;
  static final double IDLE_RADIANS_PER_TICK = Math.toRadians(4.5D);
  static final int GROW_TICKS = 6;
  static final int LEAVE_TICKS = 5;
  static final int BLOOM_TICKS = 8;
  static final int SEED_FADE_TICKS = 6;
  static final int REGROW_TICKS = 4;
  static final double SEED_SHARE = 0.2D;
  private static final double SPIN_BONUS = Math.PI;
  private static final double CORE_LIFT = InfusionVortex.CORE_HEIGHT - InfusionVortex.ITEM_HEIGHT;
  private static final double RESULT_LIFT = 0.15D;
  private static final double RESULT_RADIANS_PER_TICK = Math.toRadians(6D);
  private static final double LEAVE_RISE = 0.2D;
  private static final int MAX_STAGGER = 5;
  private static final int MIN_RETURN = 8;
  private static final int MAX_RETURN = 50;
  private static final double RETURN_RADIANS_PER_TICK = 0.35D;
  private static final Ease RESULT_GROW = Ease.outBack(1.4D);
  private static final float[] ARRIVAL_PITCH = {0.84F, 1F, 1.19F, 1.41F};

  private PlinthMotion() {
  }

  /** Ticks between one pedestal item's start or arrival and the next. */
  static int stagger(int duration) {
    return Math.max(1, Math.min(MAX_STAGGER, duration / 10));
  }

  /** The ritual tick the pedestal item on {@code slot} reaches the core; {@code duration} for the center item. */
  static int arrival(PlinthSlot slot, int duration) {
    int pedestal = PlinthSlot.PEDESTALS.indexOf(slot);
    return pedestal < 0 ? duration : duration - ((PlinthSlot.PEDESTALS.size() - 1 - pedestal) * stagger(duration));
  }

  static float arrivalPitch(PlinthSlot slot) {
    return ARRIVAL_PITCH[Math.max(0, PlinthSlot.PEDESTALS.indexOf(slot))];
  }

  /** How far into the core the item on {@code slot} is at ritual tick {@code tick}. */
  static double share(PlinthSlot slot, int tick, int duration) {
    int pedestal = PlinthSlot.PEDESTALS.indexOf(slot);
    if (pedestal < 0) {
      return clamp(tick / (double) duration);
    }
    int start = pedestal * stagger(duration);
    int end = arrival(slot, duration);
    return clamp((tick - start) / (double) Math.max(1, end - start));
  }

  /** The item's turn after {@code ticks} of a motion that began at {@code start} with the item at {@code share}. */
  static double spin(double start, int ticks, double share) {
    return start + (IDLE_RADIANS_PER_TICK * ticks) + (SPIN_BONUS * share * share);
  }

  /** The pose of the item on {@code slot} at {@code share} of its way in, turned to {@code spin}. */
  static Transform pose(PlinthSlot slot, double share, int duration, double spin) {
    return new Transform(offset(slot, share, duration), turn(spin), uniform(ITEM_SCALE * size(slot, share, duration)), Quat.IDENTITY);
  }

  /** The resting pose turned to {@code spin} at {@code size} of full size. */
  static Transform rest(double spin, double size) {
    return new Transform(Vec3.ZERO, turn(spin), uniform(ITEM_SCALE * size), Quat.IDENTITY);
  }

  /** A placed item growing in, {@code tick} ticks after it appeared. */
  static Transform grow(double spin, int tick) {
    return rest(spin + (IDLE_RADIANS_PER_TICK * tick), Ease.OUT_BACK.apply(tick / (double) GROW_TICKS));
  }

  /** An item easing out from {@code from}, {@code tick} ticks after it was taken. */
  static Transform leave(Transform from, int tick) {
    double share = tick / (double) LEAVE_TICKS;
    double size = 1D - Ease.IN_QUAD.apply(share);
    return new Transform(from.translation().add(0D, LEAVE_RISE * Ease.OUT_QUAD.apply(share), 0D), from.leftRotation(),
        from.scale().multiply(size), Quat.IDENTITY);
  }

  /** The ticks the item takes to unwind from {@code share} back to its block along the way it came. */
  static int returnTicks(PlinthSlot slot, double share, int duration) {
    double travel = PlinthSlot.PEDESTALS.contains(slot) ? InfusionVortex.angle(share * duration, duration) : 0D;
    long ticks = Math.round(6D + (14D * share) + (travel / RETURN_RADIANS_PER_TICK));
    return (int) Math.max(MIN_RETURN, Math.min(MAX_RETURN, ticks));
  }

  /** The share of an unwinding item {@code tick} of {@code length} ticks after it turned back at {@code from}. */
  static double unwinding(double from, int tick, int length) {
    return from * (1D - Ease.IN_OUT_SINE.apply(tick / (double) length));
  }

  /**
   * An item going home along the way it came, {@code tick} ticks after it turned back at {@code from} turned to
   * {@code spin}. A seed the result has already replaced first grows back over {@code regrow} ticks.
   */
  static Transform homeward(PlinthSlot slot, double from, int duration, double spin, int tick, int regrow, int length) {
    if (tick < regrow) {
      Transform seed = pose(slot, from, duration, spin + (IDLE_RADIANS_PER_TICK * tick));
      return seed.withScale(seed.scale().multiply(Ease.OUT_QUAD.apply(tick / (double) regrow)));
    }
    double share = unwinding(from, tick - regrow, length);
    return pose(slot, share, duration, spin + (IDLE_RADIANS_PER_TICK * tick) + (SPIN_BONUS * ((share * share) - (from * from))));
  }

  /** A seed fading into the core as the result grows, {@code tick} ticks after the last ingredient arrived. */
  static Transform fading(Transform seed, int tick) {
    return seed.withScale(seed.scale().multiply(1D - Ease.IN_QUAD.apply(tick / (double) SEED_FADE_TICKS)));
  }

  /** The result growing out of the core, {@code tick} ticks after the last ingredient arrived; translation from the center item's rest. */
  static Transform result(int tick) {
    double share = tick / (double) BLOOM_TICKS;
    double height = CORE_LIFT + ((RESULT_LIFT - CORE_LIFT) * Ease.SMOOTH.apply(share));
    return new Transform(new Vec3(0D, height, 0D), turn(RESULT_RADIANS_PER_TICK * tick),
        uniform(ITEM_SCALE * RESULT_GROW.apply(share)), Quat.IDENTITY);
  }

  /** The result sinking back into the core from {@code from} when its craft fails after it appeared. */
  static Transform withdrawn(Transform from, int tick) {
    double share = Ease.IN_QUAD.apply(tick / (double) REGROW_TICKS);
    Vec3 core = new Vec3(0D, CORE_LIFT, 0D);
    return new Transform(from.translation().add(core.subtract(from.translation()).multiply(share)), from.leftRotation(),
        from.scale().multiply(1D - share), Quat.IDENTITY);
  }

  /** The turn about the vertical axis {@code rotation} holds. */
  static double spinOf(Quat rotation) {
    return 2D * Math.atan2(rotation.y(), rotation.w());
  }

  private static Vec3 offset(PlinthSlot slot, double share, int duration) {
    if (slot == PlinthSlot.CENTER) {
      return new Vec3(0D, CORE_LIFT * Ease.SMOOTH.apply(share / InfusionVortex.LIFT_END), 0D);
    }
    double turn = Math.atan2(slot.dz(), slot.dx()) + InfusionVortex.angle(share * duration, duration);
    double radius = InfusionVortex.radius(share);
    return new Vec3((Math.cos(turn) * radius) - slot.dx(), InfusionVortex.height(share) - InfusionVortex.ITEM_HEIGHT,
        (Math.sin(turn) * radius) - slot.dz());
  }

  private static double size(PlinthSlot slot, double share, int duration) {
    double from = slot == PlinthSlot.CENTER ? 1D - (2D * stagger(duration) / duration) : InfusionVortex.SWIRL_END;
    double shrink = Ease.IN_OUT_SINE.apply((share - from) / (1D - from));
    return 1D - ((1D - SEED_SHARE) * shrink);
  }

  private static Quat turn(double radians) {
    return Quat.axisAngle(0F, 1F, 0F, (float) (radians % (Math.PI * 2D)));
  }

  private static Vec3 uniform(double scale) {
    return new Vec3(scale, scale, scale);
  }

  private static double clamp(double value) {
    return Math.max(0D, Math.min(1D, value));
  }
}
