package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGoals;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.function.Supplier;

/**
 * Sends a bee somewhere. A bee ignores path orders, since its own goals take its navigation back at once, so it is
 * pushed there instead, a little every other tick, as Bee Shepherd pulls bees.
 */
public final class BeeFlight {
  /** Ticks between two pushes. */
  public static final int PUSH_TICKS = 2;
  private static final double PUSH = 0.25D;
  private static final double KEEP = 0.6D;

  private BeeFlight() {
  }

  /**
   * Pushes the bee toward {@code to}, read again before each push so a moving target is followed, for up to
   * {@code ticks} ticks or until the bee is within {@code reach} of it. {@code speed} scales the push.
   */
  public static void fly(MobRef bee, Supplier<Loc> to, double speed, double reach, int ticks) {
    if (HerbalismGoals.go(bee, HerbalismGoals.FLIGHT, to, speed, reach, ticks)) {
      return;
    }
    push(bee, to, speed, reach, ticks);
  }

  private static void push(MobRef bee, Supplier<Loc> to, double speed, double reach, int ticks) {
    Loc goal = to.get();
    if (ticks <= 0 || goal == null || !bee.isValid() || bee.isDead() || !bee.location().sameWorld(goal)) {
      return;
    }
    Vec3 toward = goal.position().subtract(bee.location().position());
    if (toward.lengthSquared() <= reach * reach) {
      return;
    }
    bee.setTarget(null);
    bee.setVelocity(bee.velocity().multiply(KEEP).add(toward.normalize().multiply(PUSH * speed)));
    AdaptApi.scheduler().runEntity(bee, () -> push(bee, to, speed, reach, ticks - PUSH_TICKS), PUSH_TICKS);
  }
}
