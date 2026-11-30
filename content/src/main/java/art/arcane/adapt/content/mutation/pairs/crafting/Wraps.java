package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Hand wraps: leather wound for the off hand, worn down by punches; Hand Wraps makes them, its partners read them. */
final class Wraps {
  static final Id BASE = Id.minecraft("leather");
  static final String NAME_KEY = "mutated.signature.crafting.unarmed.first.name";
  private static final DataKey<Integer> LEFT = DataKey.adapt("hand_wraps_left", DataCodecs.INT);
  private static final DataKey<Integer> MAX = DataKey.adapt("hand_wraps_max", DataCodecs.INT);

  private Wraps() {
  }

  /** Fresh wraps lasting {@code punches}. */
  static ItemRef create(int punches) {
    ItemRef wraps = AdaptApi.platform().host().items().create(BASE, 1);
    wraps.setDisplayName(TextFormat.WHITE + Text.key(NAME_KEY).resolve());
    wraps.data().set(MAX, punches);
    return withLeft(wraps, punches);
  }

  static boolean is(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && item.data().get(MAX) != null;
  }

  static int left(ItemRef wraps) {
    Integer left = wraps.data().get(LEFT);
    return left == null ? 0 : left;
  }

  static int max(ItemRef wraps) {
    Integer max = wraps.data().get(MAX);
    return max == null ? 0 : max;
  }

  /** The wraps lasting {@code punches} more, up to a new top of {@code max}. */
  static ItemRef withMax(ItemRef wraps, int max) {
    ItemRef raised = wraps.copy();
    raised.data().set(MAX, max);
    return withLeft(raised, max);
  }

  /** A copy of the wraps with {@code left} punches remaining and its lore line refreshed. */
  static ItemRef withLeft(ItemRef wraps, int left) {
    ItemRef worn = wraps.copy();
    int kept = Math.max(0, Math.min(max(worn), left));
    worn.data().set(LEFT, kept);
    List<String> lore = new ArrayList<>();
    for (String line : worn.lore()) {
      if (!line.startsWith(TextFormat.GRAY + "[")) {
        lore.add(line);
      }
    }
    lore.add(TextFormat.GRAY + "[" + kept + " / " + max(worn) + "]");
    worn.setLore(lore);
    return worn;
  }
}
