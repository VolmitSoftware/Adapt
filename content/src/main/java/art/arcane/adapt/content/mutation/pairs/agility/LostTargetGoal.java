package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Set;

/** A mob that just lost the runner turns its head side to side looking for them, until {@code until}. */
final class LostTargetGoal implements AdaptGoal {
  static final Id KEY = Id.adapt("agility/lost_target");
  private static final double SWEEP_DEGREES = 80D;
  private static final double STEP_DEGREES = 12D;
  private static final double LOOK_DISTANCE = 4D;

  private final MobRef mob;
  private final long until;
  private double baseYaw;
  private double offset;
  private double step = STEP_DEGREES;

  LostTargetGoal(MobRef mob, long until) {
    this.mob = mob;
    this.until = until;
  }

  /** Makes {@code mob} look around for {@code ticks}, replacing a search it is already running. */
  static void start(MobRef mob, int ticks) {
    mob.goals().removeAll(KEY);
    mob.goals().add(1, new LostTargetGoal(mob, System.currentTimeMillis() + (ticks * 50L)));
  }

  @Override
  public Id key() {
    return KEY;
  }

  @Override
  public Set<GoalFlag> flags() {
    return Set.of(GoalFlag.LOOK);
  }

  @Override
  public boolean shouldActivate() {
    return mob.isValid() && !mob.isDead() && mob.target() == null && System.currentTimeMillis() < until;
  }

  @Override
  public void start() {
    baseYaw = mob.location().yaw();
    offset = 0D;
    step = STEP_DEGREES;
  }

  @Override
  public void tick() {
    offset += step;
    if (Math.abs(offset) >= SWEEP_DEGREES) {
      step = -step;
    }
    double yaw = Math.toRadians(baseYaw + offset);
    Loc eye = mob.location().add(0D, mob.height() * 0.85D, 0D);
    mob.lookAt(eye.add(-Math.sin(yaw) * LOOK_DISTANCE, 0D, Math.cos(yaw) * LOOK_DISTANCE));
  }

  @Override
  public boolean tickEveryTick() {
    return true;
  }
}
