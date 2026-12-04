package art.arcane.adapt.api.item;

import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Data a potion carries about who brewed it or how it was used, never about what it is. A brewing stand ignores these
 * marks when it matches a bottle to a {@link BrewingRecipe}'s base.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class BrewMarks {
  private static final Set<Id> MARKS = ConcurrentHashMap.newKeySet();

  private BrewMarks() {
  }

  /** Declares {@code key} a brew mark. */
  public static void register(DataKey<?> key) {
    MARKS.add(key.id());
  }

  /** A copy of {@code item} without its brew marks. */
  public static ItemRef unmarked(ItemRef item) {
    ItemRef copy = item.copy();
    for (Id mark : MARKS) {
      copy.data().remove(mark);
    }
    return copy;
  }
}
