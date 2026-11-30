package art.arcane.adapt.api.content;

import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/** One part of a {@link GuidePage}, drawn top to bottom in the order the page lists them. */
@ApiStatus.Experimental
public sealed interface GuideBlock {
  /** A line of text, wrapped to the page. */
  static GuideBlock line(Text text) {
    return new Line(text);
  }

  /**
   * The crafting diagram of the recipe registered as {@code recipe} by any adaptation of the skill, drawn as the
   * adaptation pages draw recipes. A recipe the server does not register, as one turned off in config, is left out.
   */
  static GuideBlock craft(Id recipe) {
    return new Craft(recipe);
  }

  /** One step done in the world: {@code text} over the items it takes in order, and what it makes, if anything. */
  static GuideBlock step(Text text, List<GuideItem> items, @Nullable GuideItem result) {
    return new Step(text, items, result);
  }

  /** A short label and the items it names in a row, such as which bodies a part fits. */
  static GuideBlock row(Text label, List<GuideItem> items) {
    return new Row(label, items);
  }

  /** @param text the line */
  @ApiStatus.Experimental
  record Line(Text text) implements GuideBlock {
    public Line {
      Objects.requireNonNull(text, "text");
    }
  }

  /** @param recipe the recipe's key */
  @ApiStatus.Experimental
  record Craft(Id recipe) implements GuideBlock {
    public Craft {
      Objects.requireNonNull(recipe, "recipe");
    }
  }

  /**
   * @param text   what to do
   * @param items  the items and blocks it takes, in order
   * @param result what it makes, or null
   */
  @ApiStatus.Experimental
  record Step(Text text, List<GuideItem> items, @Nullable GuideItem result) implements GuideBlock {
    public Step {
      Objects.requireNonNull(text, "text");
      items = List.copyOf(items);
    }
  }

  /**
   * @param label the row's label
   * @param items the items it names
   */
  @ApiStatus.Experimental
  record Row(Text label, List<GuideItem> items) implements GuideBlock {
    public Row {
      Objects.requireNonNull(label, "label");
      items = List.copyOf(items);
    }
  }
}
