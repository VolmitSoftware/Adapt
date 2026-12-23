package art.arcane.adapt.testkit;

import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalEntry;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Mob with a target and recorded attack timers. A creeper ({@code minecraft:creeper}) has a fuse of 30 ticks; other
 * types refuse the fuse calls, as the platforms do.
 */
public class FakeMob extends FakeLiving implements MobRef {
  private static final Id CREEPER = Id.minecraft("creeper");

  private final Goals goals = new Goals();
  private LivingRef target;
  private int commandTicks;
  private boolean aware = true;
  private boolean playerCreated;
  private int attackDelay;
  private int specialDelay;
  private int swell;
  private int maxFuse = 30;

  public FakeMob(Id type, Loc location) {
    super(type, location);
  }

  public static FakeMob at(FakeWorld world, Id type, double x, double y, double z) {
    return world.add(new FakeMob(type, new Loc(world, x, y, z)));
  }

  @Override
  public LivingRef target() {
    return target;
  }

  @Override
  public void setTarget(LivingRef target) {
    this.target = target;
  }

  @Override
  public boolean commandAttack(LivingRef target, int ticks) {
    if (target == null || !target.isValid() || !isValid()) {
      return false;
    }
    this.target = target;
    commandTicks = Math.max(0, ticks);
    return true;
  }

  /** Ticks the last {@link #commandAttack} asked the target to be held for. */
  public int commandTicks() {
    return commandTicks;
  }

  @Override
  public boolean delayAttack(int ticks) {
    attackDelay += Math.max(0, ticks);
    if (CREEPER.equals(type())) {
      swell = Math.max(0, swell - Math.max(0, ticks));
    }
    return true;
  }

  /** Total ticks {@link #delayAttack} pushed the attack back by. */
  public int attackDelay() {
    return attackDelay;
  }

  @Override
  public boolean delaySpecial(int ticks) {
    specialDelay += Math.max(0, ticks);
    return true;
  }

  /** Total ticks {@link #delaySpecial} pushed the special attack back by. */
  public int specialDelay() {
    return specialDelay;
  }

  /** Sets a creeper's current swell. */
  public FakeMob swell(int ticks) {
    swell = ticks;
    return this;
  }

  public int swell() {
    return swell;
  }

  public int maxFuse() {
    return maxFuse;
  }

  @Override
  public int fuse() {
    return CREEPER.equals(type()) ? swell : 0;
  }

  @Override
  public boolean resetFuse() {
    if (!CREEPER.equals(type())) {
      return false;
    }
    swell = 0;
    return true;
  }

  @Override
  public boolean setMaxFuse(int ticks) {
    if (!CREEPER.equals(type())) {
      return false;
    }
    maxFuse = Math.max(1, ticks);
    return true;
  }

  @Override
  public boolean isAware() {
    return aware;
  }

  @Override
  public void setAware(boolean aware) {
    this.aware = aware;
  }

  @Override
  public boolean pathTo(Loc destination, double speed) {
    return true;
  }

  @Override
  public boolean hasPath() {
    return false;
  }

  @Override
  public void stopPathing() {
  }

  @Override
  public void lookAt(Loc target) {
  }

  @Override
  public boolean rangedAttack(LivingRef target) {
    return false;
  }

  @Override
  public boolean isPlayerCreated() {
    return playerCreated;
  }

  @Override
  public void setPlayerCreated(boolean created) {
    playerCreated = created;
  }

  @Override
  public int weatheringStage() {
    return 0;
  }

  @Override
  public boolean isWaxed() {
    return false;
  }

  @Override
  public void setWeathering(int stage, boolean waxed) {
  }

  @Override
  public CopperGolemState copperGolemState() {
    return CopperGolemState.IDLE;
  }

  @Override
  public void setCopperGolemState(CopperGolemState state) {
  }

  @Override
  public void setBurnsInDaylight(boolean burns) {
  }

  @Override
  public MobGoalsRef goals() {
    return goals;
  }

  private static final class Goals implements MobGoalsRef {
    private final List<GoalEntry> entries = new ArrayList<>();

    @Override
    public List<GoalEntry> all() {
      return List.copyOf(entries);
    }

    @Override
    public List<GoalEntry> withKey(Id key) {
      return entries.stream().filter((GoalEntry entry) -> entry.key().equals(key)).toList();
    }

    @Override
    public GoalEntry add(int priority, AdaptGoal goal) {
      GoalEntry entry = new GoalEntry() {
        @Override
        public Id key() {
          return goal.key();
        }

        @Override
        public int priority() {
          return priority;
        }

        @Override
        public Set<GoalFlag> flags() {
          return Set.of();
        }

        @Override
        public boolean isCustom() {
          return true;
        }

        @Override
        public Object unwrap() {
          return goal;
        }
      };
      entries.add(entry);
      return entry;
    }

    @Override
    public void restore(GoalEntry entry) {
      entries.add(entry);
    }

    @Override
    public void restore(GoalEntry entry, int priority) {
      entries.add(entry);
    }

    @Override
    public void remove(GoalEntry entry) {
      entries.remove(entry);
    }

    @Override
    public List<GoalEntry> removeAll(Id key) {
      List<GoalEntry> removed = withKey(key);
      entries.removeAll(removed);
      return removed;
    }

    @Override
    public boolean has(Id key) {
      return !withKey(key).isEmpty();
    }
  }
}
