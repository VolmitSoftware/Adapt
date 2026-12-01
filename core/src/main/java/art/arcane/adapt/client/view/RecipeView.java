package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One recipe the adaptation {@code adaptationId} unlocks at {@code requiredLevel}, as its page draws it. {@code inputs}
 * depend on the kind: a shaped recipe's cells row by row, {@code width} to a row, with {@link Item#NONE} for an empty
 * cell; a shapeless recipe's ingredients; a cooking recipe's one input then the block that cooks it (a furnace, smoker,
 * blast furnace or campfire); a stonecutting recipe's one input; a smithing recipe's template,
 * base and addition (the template may be {@link Item#NONE}); a brew's base bottle then its ingredient; a mix's bottles
 * then its ingredient; a station recipe's station block, then the item at its centre, then the items set around it in
 * order, as a plinth infusion's lodestone, centre item and four pedestal items. Recipes sharing {@code group} belong
 * together on the page, such as a brew and its stronger brew.
 */
public record RecipeView(String adaptationId, Kind kind, int requiredLevel, String group, int width, List<Item> inputs,
                         Item result) {
  public RecipeView {
    Objects.requireNonNull(adaptationId, "adaptationId");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(group, "group");
    Objects.requireNonNull(result, "result");
    inputs = List.copyOf(inputs);
  }

  public enum Kind {
    SHAPED,
    SHAPELESS,
    COOKING,
    STONECUTTING,
    SMITHING,
    BREWING,
    MIXING,
    STATION
  }

  /**
   * An item as a slot shows it: its icon, {@code count} of it, and its name: {@code name} when the server names it,
   * otherwise the client's own words for the language key {@code nameKey}, otherwise for the icon's item. A potion lists
   * its effects. {@code alternatives} are the other items the slot takes, as any plank fills a plank slot; a slot shows
   * this item and then each of them in turn, one every {@link #CYCLE_TICKS} ticks. An alternative has none of its own.
   */
  public record Item(IconRef icon, String name, String nameKey, int count, List<Effect> effects, List<Item> alternatives) {
    public static final Item NONE = new Item(IconRef.item("minecraft:air"), "", "", 0, List.of());
    /** Game ticks each choice of a slot with alternatives stays in view. */
    public static final int CYCLE_TICKS = 20;

    public Item {
      Objects.requireNonNull(icon, "icon");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(nameKey, "nameKey");
      effects = List.copyOf(effects);
      alternatives = List.copyOf(alternatives);
      for (Item alternative : alternatives) {
        if (!alternative.alternatives().isEmpty()) {
          throw new IllegalArgumentException("An alternative has no alternatives of its own");
        }
      }
    }

    /** An item that is the only one its slot takes. */
    public Item(IconRef icon, String name, String nameKey, int count, List<Effect> effects) {
      this(icon, name, nameKey, count, effects, List.of());
    }

    public boolean empty() {
      return count <= 0;
    }

    /** This item, then each alternative: every item the slot takes, in the order the slot shows them. */
    public List<Item> choices() {
      if (alternatives.isEmpty()) {
        return List.of(this);
      }
      List<Item> choices = new ArrayList<>(1 + alternatives.size());
      choices.add(new Item(icon, name, nameKey, count, effects));
      choices.addAll(alternatives);
      return List.copyOf(choices);
    }

    /** The choice in view {@code ticks} game ticks into the cycle. */
    public Item shown(long ticks) {
      if (alternatives.isEmpty()) {
        return this;
      }
      int choice = (int) Math.floorMod(ticks / CYCLE_TICKS, (long) alternatives.size() + 1);
      return choice == 0 ? this : alternatives.get(choice - 1);
    }
  }

  /** A potion effect: its id, amplifier (0 for level I), duration in ticks and whether it harms. */
  public record Effect(String effectId, int amplifier, int durationTicks, boolean harmful) {
    public Effect {
      Objects.requireNonNull(effectId, "effectId");
    }
  }
}
