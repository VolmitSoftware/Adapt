package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * What counts as a bare hand for the Unarmed adaptations: no tool in either hand, plus any item a pair ability has
 * said a fist may hold.
 */
public final class UnarmedHands {
  private static final Map<Id, BiPredicate<PlayerRef, ItemRef>> ACCEPTED = new ConcurrentHashMap<>();

  private UnarmedHands() {
  }

  /** Lets items {@code accepts} approves for a player count as a fist; the same key again replaces its predicate. */
  public static Subscription acceptFist(Id key, BiPredicate<PlayerRef, ItemRef> accepts) {
    ACCEPTED.put(key, accepts);
    return () -> ACCEPTED.remove(key, accepts);
  }

  /** Whether some pair ability lets {@code item} count as a fist for {@code player}. */
  public static boolean accepts(PlayerRef player, ItemRef item) {
    for (BiPredicate<PlayerRef, ItemRef> accepts : ACCEPTED.values()) {
      if (accepts.test(player, item)) {
        return true;
      }
    }
    return false;
  }

  /** Whether the item in a hand is no tool, or is one a fist may hold. */
  public static boolean fist(PlayerRef player, ItemRef item) {
    return !ItemKinds.isTool(item) || accepts(player, item);
  }

  /** Both hands the player holds are fists. */
  public static boolean bare(PlayerRef player) {
    return bare(player, player.inventory().mainHand(), player.inventory().offHand());
  }

  /** Both given hand items are fists for the player, for events that carry the hands they are about to hold. */
  public static boolean bare(PlayerRef player, ItemRef mainHand, ItemRef offHand) {
    return fist(player, mainHand) && fist(player, offHand);
  }

  /** The item in a hand is a melee weapon a fist may not hold. */
  public static boolean weapon(PlayerRef player, ItemRef item) {
    return ItemKinds.isMelee(item) && !accepts(player, item);
  }
}
