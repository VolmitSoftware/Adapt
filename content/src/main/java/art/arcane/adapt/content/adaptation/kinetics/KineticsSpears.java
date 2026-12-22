package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * The spear test Charge Lance, Impale Pin, Phalanx Reach and Dead Zone read: a real spear, or an item a pair ability
 * counts as one for that player. {@link ItemKinds#isSpear} stays the global test the other spear abilities use.
 */
public final class KineticsSpears {
  private static final Map<Id, BiPredicate<PlayerRef, ItemRef>> COUNTS = new ConcurrentHashMap<>();

  private KineticsSpears() {
  }

  public static boolean holds(PlayerRef player, ItemRef item) {
    if (ItemKinds.isSpear(item)) {
      return true;
    }
    if (item == null || COUNTS.isEmpty()) {
      return false;
    }
    for (BiPredicate<PlayerRef, ItemRef> counts : COUNTS.values()) {
      if (counts.test(player, item)) {
        return true;
      }
    }
    return false;
  }

  /** Counts items {@code counts} accepts as spears for that player until the subscription is cancelled. */
  public static Subscription register(Id source, BiPredicate<PlayerRef, ItemRef> counts) {
    COUNTS.put(source, counts);
    return () -> COUNTS.remove(source, counts);
  }
}
