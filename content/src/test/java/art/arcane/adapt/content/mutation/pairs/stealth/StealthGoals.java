package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalEntry;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Set;

/** Goals of a {@link StealthPairMob}: Adapt goals only, polled by a selector tick as the server polls them. */
final class StealthGoals implements MobGoalsRef {
  private final List<GoalEntry> installed = new ArrayList<>();
  private boolean ticking;

  /**
   * Asks every goal whether it would start, as the selector does each tick while it iterates its goals; changing them
   * then fails, as it does on the server.
   */
  void tick() {
    ticking = true;
    try {
      for (GoalEntry entry : installed) {
        if (entry.unwrap() instanceof AdaptGoal goal) {
          goal.shouldActivate();
        }
      }
    } finally {
      ticking = false;
    }
  }

  private void changing() {
    if (ticking) {
      throw new ConcurrentModificationException("goals changed during the selector's tick");
    }
  }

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
    changing();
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
    changing();
    installed.add(entry);
  }

  @Override
  public void restore(GoalEntry entry, int priority) {
    changing();
    installed.add(entry);
  }

  @Override
  public void remove(GoalEntry entry) {
    changing();
    installed.remove(entry);
  }

  @Override
  public List<GoalEntry> removeAll(Id key) {
    changing();
    List<GoalEntry> removed = withKey(key);
    installed.removeAll(removed);
    return removed;
  }

  @Override
  public boolean has(Id key) {
    return !withKey(key).isEmpty();
  }
}
