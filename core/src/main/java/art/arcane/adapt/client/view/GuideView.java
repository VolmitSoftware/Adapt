package art.arcane.adapt.client.view;

import java.util.List;
import java.util.Objects;

/**
 * One skill's guide in the viewer's language: its pages in list order. Every page is sent; which of them a player sees,
 * and which show as locked, follows from the player's levels through {@link GuideGate}.
 */
public record GuideView(String skillId, List<Entry> entries) {
  public GuideView {
    Objects.requireNonNull(skillId, "skillId");
    entries = List.copyOf(entries);
  }

  /**
   * One page: listed under {@code section}, drawn with {@code icon} and {@code title}. {@code adaptationId} is empty for a
   * page every player of the skill sees; otherwise {@code level} of it unlocks the page and {@code unlock} names that
   * adaptation and level in words.
   */
  public record Entry(String id, String section, RecipeView.Item icon, String title, String adaptationId, int level, String unlock,
                      List<Block> blocks) {
    public Entry {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(section, "section");
      Objects.requireNonNull(icon, "icon");
      Objects.requireNonNull(title, "title");
      Objects.requireNonNull(adaptationId, "adaptationId");
      Objects.requireNonNull(unlock, "unlock");
      blocks = List.copyOf(blocks);
    }

    public boolean gated() {
      return !adaptationId.isEmpty();
    }
  }

  /** One part of a page, drawn top to bottom. */
  public sealed interface Block {
  }

  /** A line of text, wrapped to the page. */
  public record Line(String text) implements Block {
    public Line {
      Objects.requireNonNull(text, "text");
    }
  }

  /** A crafting diagram, drawn as the adaptation pages draw recipes. */
  public record Recipe(RecipeView recipe) implements Block {
    public Recipe {
      Objects.requireNonNull(recipe, "recipe");
    }
  }

  /**
   * One step done in the world, numbered {@code number} from 1 among the page's steps: {@code text} over the items it
   * takes in order and its {@code result} ({@link RecipeView.Item#NONE} for none).
   */
  public record Step(int number, String text, List<RecipeView.Item> items, RecipeView.Item result) implements Block {
    public Step {
      Objects.requireNonNull(text, "text");
      Objects.requireNonNull(result, "result");
      items = List.copyOf(items);
    }
  }

  /** A short label and the items it names in a row. */
  public record Row(String label, List<RecipeView.Item> items) implements Block {
    public Row {
      Objects.requireNonNull(label, "label");
      items = List.copyOf(items);
    }
  }
}
