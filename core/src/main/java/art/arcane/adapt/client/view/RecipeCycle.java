package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * How a recipe group turns while a page shows it, the same for every UI. A group of one recipe never turns: each of its
 * slots shows its own choices, one every {@link RecipeView.Item#CYCLE_TICKS} ticks ({@link RecipeView.Item#shown}). A
 * group of several shows its recipes in turn, each for {@link #turns} cycles, as many as its slot with the most choices
 * has (at most {@link #MOST_TURNS}), so every choice of every slot comes into view once per turn; a slot starts at its
 * first choice when its recipe comes into view.
 */
public final class RecipeCycle {
  /** The most cycles one recipe of a group stays in view, which bounds the frames a slot steps through. */
  public static final int MOST_TURNS = 32;
  /** Milliseconds in a game tick, for clients that keep time in milliseconds. */
  public static final long TICK_MILLIS = 50L;

  private RecipeCycle() {
  }

  /** The recipe in view and how many ticks it has been in view. */
  public record Turn(int member, long ticks) {
  }

  /** How many cycles {@code recipe} stays in view in a group: its slot with the most choices, from 1 to {@link #MOST_TURNS}. */
  public static int turns(RecipeView recipe) {
    int most = 1 + recipe.result().alternatives().size();
    for (RecipeView.Item input : recipe.inputs()) {
      most = Math.max(most, 1 + input.alternatives().size());
    }
    return Math.min(MOST_TURNS, most);
  }

  /** The recipe of {@code group} in view {@code ticks} ticks after the page opened. */
  public static Turn at(List<RecipeView> group, long ticks) {
    if (group.size() <= 1) {
      return new Turn(0, ticks);
    }
    long round = 0L;
    for (RecipeView recipe : group) {
      round += (long) turns(recipe) * RecipeView.Item.CYCLE_TICKS;
    }
    long into = Math.floorMod(ticks, round);
    for (int member = 0; member < group.size(); member++) {
      long span = (long) turns(group.get(member)) * RecipeView.Item.CYCLE_TICKS;
      if (into < span) {
        return new Turn(member, into);
      }
      into -= span;
    }
    throw new IllegalStateException("a tick past the round");
  }

  /** One frame of a slot: the recipe in view and the item the slot shows. */
  public record Frame(RecipeView recipe, RecipeView.Item item) {
  }

  /**
   * What one slot shows over a round of {@code group}, a frame every {@link RecipeView.Item#CYCLE_TICKS} ticks;
   * {@code slot} picks the slot's item out of each recipe ({@link RecipeView.Item#NONE} where a recipe leaves it empty).
   */
  public static List<Frame> frames(List<RecipeView> group, Function<RecipeView, RecipeView.Item> slot) {
    List<Frame> frames = new ArrayList<>();
    for (RecipeView recipe : group) {
      RecipeView.Item item = slot.apply(recipe);
      int turns = group.size() == 1 ? item.choices().size() : turns(recipe);
      for (int turn = 0; turn < turns; turn++) {
        frames.add(new Frame(recipe, item.shown((long) turn * RecipeView.Item.CYCLE_TICKS)));
      }
    }
    return List.copyOf(frames);
  }
}
