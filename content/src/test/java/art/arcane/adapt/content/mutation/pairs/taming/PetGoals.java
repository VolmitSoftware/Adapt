package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalEntry;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Set;

/** The goal selectors of a {@link PetMob}, holding vanilla goals by key, as Bukkit shows them (priority -1). */
final class PetGoals implements MobGoalsRef {
  private final List<GoalEntry> installed = new ArrayList<>();
  private boolean ticking;

  /** Goals as a tamed wolf has them: following its owner among others. */
  static PetGoals wolf() {
    PetGoals goals = new PetGoals();
    goals.installed.add(vanilla(Id.minecraft("sit_when_ordered_to")));
    goals.installed.add(vanilla(Id.minecraft("follow_owner")));
    goals.installed.add(vanilla(Id.minecraft("random_stroll")));
    return goals;
  }

  /**
   * Runs {@code during} inside the selector's tick, as a bite runs inside the wolf's attack goal. The game iterates its
   * goals then, so changing them fails, as it does on the server.
   */
  void tick(Runnable during) {
    ticking = true;
    try {
      during.run();
    } finally {
      ticking = false;
    }
  }

  private void changing() {
    if (ticking) {
      throw new ConcurrentModificationException("goals changed during the selector's tick");
    }
  }

  private static GoalEntry vanilla(Id key) {
    return new GoalEntry() {
      @Override
      public Id key() {
        return key;
      }

      @Override
      public int priority() {
        return -1;
      }

      @Override
      public Set<GoalFlag> flags() {
        return Set.of();
      }

      @Override
      public boolean isCustom() {
        return false;
      }

      @Override
      public Object unwrap() {
        return this;
      }
    };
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
    throw new UnsupportedOperationException();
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
