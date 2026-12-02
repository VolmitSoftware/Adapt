package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Real mob goals for Herbalism's creatures on the modded tier: a goal takes over a mob's movement until its job is
 * done, in place of repeated velocity pushes or path orders the mob's own goals overrule.
 */
public final class HerbalismGoals {
  public static final Id FLIGHT = Id.adapt("herbalism/bee_flight");
  public static final Id ATTACK = Id.adapt("herbalism/bee_attack");
  public static final Id GRAZE = Id.adapt("herbalism/graze");
  public static final Id TEMPT = Id.adapt("herbalism/flower_tempt");
  private static final int REPATH_TICKS = 10;
  private static final int CLEANUP_GRACE_TICKS = 20;

  private HerbalismGoals() {
  }

  /** Whether creatures take Adapt goals here instead of pushes. */
  public static boolean available() {
    return AdaptApi.platform().host().supports(EngineFeature.REGISTERED_CONTENT);
  }

  /**
   * Moves {@code mob} toward {@code to}, read each repath, until within {@code reach} or {@code ticks} pass, then
   * removes the goal. False where goals are not used.
   */
  public static boolean go(MobRef mob, Id key, Supplier<Loc> to, double speed, double reach, int ticks) {
    return install(mob, new Travel(mob, key, to, speed, reach, ticks, null), ticks);
  }

  /** As {@link #go}, and the mob attacks {@code target} once it arrives. */
  public static boolean attack(MobRef mob, LivingRef target, double speed, int ticks) {
    return install(mob, new Travel(mob, ATTACK, target::location, speed, 1.2D, ticks, target), ticks);
  }

  /** Holds {@code mob} at {@code spot} for {@code ticks}: it walks there and stays, grazing. */
  public static boolean hold(MobRef mob, Id key, Loc spot, double speed, int ticks) {
    return install(mob, new Travel(mob, key, () -> spot, speed, -1D, ticks, null), ticks);
  }

  private static boolean install(MobRef mob, Travel goal, int ticks) {
    if (!available() || !mob.isValid()) {
      return false;
    }
    MobGoalsRef goals = mob.goals();
    if (goals == null) {
      return false;
    }
    goals.removeAll(goal.key);
    goals.add(0, goal);
    AdaptApi.scheduler().runEntity(mob, () -> {
      MobGoalsRef current = mob.isValid() ? mob.goals() : null;
      if (current != null) {
        current.removeAll(goal.key);
      }
    }, Math.max(1, ticks) + CLEANUP_GRACE_TICKS);
    return true;
  }

  private static final class Travel implements AdaptGoal {
    private final MobRef mob;
    private final Id key;
    private final Supplier<Loc> to;
    private final double speed;
    private final double reach;
    private final @Nullable LivingRef target;
    private int ticksLeft;
    private int repath;

    private Travel(MobRef mob, Id key, Supplier<Loc> to, double speed, double reach, int ticks,
                   @Nullable LivingRef target) {
      this.mob = mob;
      this.key = key;
      this.to = to;
      this.speed = speed;
      this.reach = reach;
      this.ticksLeft = ticks;
      this.target = target;
    }

    @Override
    public Id key() {
      return key;
    }

    @Override
    public Set<GoalFlag> flags() {
      return target == null ? EnumSet.of(GoalFlag.MOVE, GoalFlag.LOOK)
          : EnumSet.of(GoalFlag.MOVE, GoalFlag.LOOK, GoalFlag.TARGET);
    }

    @Override
    public boolean shouldActivate() {
      if (ticksLeft <= 0 || !mob.isValid() || mob.isDead()) {
        return false;
      }
      Loc goal = to.get();
      if (goal == null || !goal.sameWorld(mob.location())) {
        return false;
      }
      return reach < 0D || mob.location().distanceSquared(goal) > reach * reach || target != null;
    }

    @Override
    public void start() {
      repath = 0;
    }

    @Override
    public void tick() {
      ticksLeft--;
      Loc goal = to.get();
      if (goal == null) {
        return;
      }
      mob.lookAt(goal);
      if (target != null && target.isValid() && !target.isDead()
          && mob.location().distanceSquared(goal) <= reach * reach) {
        mob.setTarget(target);
        ticksLeft = 0;
        return;
      }
      if (--repath <= 0) {
        repath = REPATH_TICKS;
        mob.pathTo(goal, speed);
      }
    }

    @Override
    public void stop() {
      mob.stopPathing();
    }

    @Override
    public boolean tickEveryTick() {
      return true;
    }
  }
}
