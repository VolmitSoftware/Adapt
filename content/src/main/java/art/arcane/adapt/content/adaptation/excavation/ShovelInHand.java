package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The shovel a player digs with: the main-hand shovel, or with an empty main hand the virtual shovel a bare-hand
 * source such as Mole Hands lends. A virtual shovel is never given, has no enchantments and takes no durability.
 */
public final class ShovelInHand {
  private static final Map<Object, Function<PlayerRef, @Nullable ItemRef>> BARE_HANDS = new ConcurrentHashMap<>();

  private ShovelInHand() {
  }

  /** The main-hand shovel, or a bare-hand source's virtual shovel when the main hand is empty; null otherwise. */
  public static @Nullable ItemRef resolve(PlayerRef player) {
    ItemRef main = player.inventory().mainHand();
    if (ItemKinds.isShovel(main)) {
      return main;
    }
    return bare(main) ? virtual(player) : null;
  }

  /** The virtual shovel a bare-hand source lends {@code player}, whatever they hold now; null without one. */
  public static @Nullable ItemRef virtual(PlayerRef player) {
    for (Function<PlayerRef, @Nullable ItemRef> source : BARE_HANDS.values()) {
      ItemRef virtual = source.apply(player);
      if (virtual != null && ItemKinds.isShovel(virtual)) {
        return virtual;
      }
    }
    return null;
  }

  /** True for an empty hand. */
  public static boolean bare(@Nullable ItemRef item) {
    return item == null || item.isEmpty() || item.type().isAir();
  }

  /** Lends an empty main hand a virtual shovel from {@code source} until the subscription is cancelled. */
  public static Subscription bareHands(Function<PlayerRef, @Nullable ItemRef> source) {
    Object key = new Object();
    BARE_HANDS.put(key, source);
    return () -> BARE_HANDS.remove(key, source);
  }
}
