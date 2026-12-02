package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalEntry;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Goals of a test mob: Adapt goals added and removed, no vanilla ones. */
final class AgilityGoals implements MobGoalsRef {
  private final List<GoalEntry> installed = new ArrayList<>();

  @Override
  public List<GoalEntry> all() {
    return List.copyOf(installed);
  }

  @Override
  public List<GoalEntry> withKey(Id key) {
    return installed.stream().filter((GoalEntry entry) -> entry.key().equals(key)).toList();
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
        return goal.flags();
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
    installed.add(entry);
    return entry;
  }

  @Override
  public void restore(GoalEntry entry) {
    installed.add(entry);
  }

  @Override
  public void restore(GoalEntry entry, int priority) {
    installed.add(entry);
  }

  @Override
  public void remove(GoalEntry entry) {
    installed.remove(entry);
  }

  @Override
  public List<GoalEntry> removeAll(Id key) {
    List<GoalEntry> removed = withKey(key);
    installed.removeAll(removed);
    return removed;
  }

  @Override
  public boolean has(Id key) {
    return !withKey(key).isEmpty();
  }
}
