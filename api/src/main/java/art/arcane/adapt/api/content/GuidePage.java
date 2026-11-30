package art.arcane.adapt.api.content;

import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One page of a skill's guide: how to make or use one thing. Pages are listed under their {@code section} in the order
 * the skill gives them. A page that names an adaptation shows to a player who has it at {@code level} or above, and as
 * locked to a player one level short of it; others do not see it until then.
 *
 * @param id         unique within the skill, such as {@code crook}
 * @param section    the heading the page is listed under
 * @param title      the page's title
 * @param icon       the item standing for the page in the list
 * @param adaptation the adaptation that unlocks it, or null for a page every player of the skill sees
 * @param level      the adaptation level that unlocks it, 1 or more; ignored without an adaptation
 * @param blocks     the page's content, top to bottom
 */
@ApiStatus.Experimental
public record GuidePage(String id, Text section, Text title, GuideItem icon, @Nullable Id adaptation, int level,
                        List<GuideBlock> blocks) {
  public GuidePage {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(section, "section");
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(icon, "icon");
    if (id.isEmpty()) {
      throw new IllegalArgumentException("guide page id is empty");
    }
    level = adaptation == null ? 0 : Math.max(1, level);
    blocks = List.copyOf(blocks);
  }

  /** Starts a page every player of the skill sees. */
  public static Builder builder(String id, Text section, Text title, GuideItem icon) {
    return new Builder(id, section, title, icon);
  }

  /** Builds a {@link GuidePage} block by block. */
  @ApiStatus.Experimental
  public static final class Builder {
    private final String id;
    private final Text section;
    private final Text title;
    private final GuideItem icon;
    private final List<GuideBlock> blocks = new ArrayList<>();
    private Id adaptation;
    private int level;

    private Builder(String id, Text section, Text title, GuideItem icon) {
      this.id = id;
      this.section = section;
      this.title = title;
      this.icon = icon;
    }

    /** Shows the page from level {@code unlockLevel} of {@code unlockedBy}. */
    public Builder unlockedBy(Id unlockedBy, int unlockLevel) {
      adaptation = Objects.requireNonNull(unlockedBy, "unlockedBy");
      level = unlockLevel;
      return this;
    }

    /** Adds {@code block} under the ones added before. */
    public Builder add(GuideBlock block) {
      blocks.add(Objects.requireNonNull(block, "block"));
      return this;
    }

    /** Adds a line of text. */
    public Builder line(Text text) {
      return add(GuideBlock.line(text));
    }

    /** Adds the diagram of the recipe registered as {@code recipe}. */
    public Builder craft(Id recipe) {
      return add(GuideBlock.craft(recipe));
    }

    /** Adds a step done in the world. */
    public Builder step(Text text, List<GuideItem> items, @Nullable GuideItem result) {
      return add(GuideBlock.step(text, items, result));
    }

    /** Adds a labelled row of items. */
    public Builder row(Text label, List<GuideItem> items) {
      return add(GuideBlock.row(label, items));
    }

    public GuidePage build() {
      return new GuidePage(id, section, title, icon, adaptation, level, blocks);
    }
  }
}
