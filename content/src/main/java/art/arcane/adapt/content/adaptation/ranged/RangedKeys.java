package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** The Bow Key: the swap-hands key pressed with a bow or crossbow in the main hand, shared by the abilities that use it. */
public final class RangedKeys {
  private static final Id BOW = Id.minecraft("bow");

  private RangedKeys() {
  }

  /**
   * The player when {@code e} is a Bow Key press for {@code owner}: a bow or crossbow in the main hand, not sneaking, and
   * {@code owner} active for them. The swap is cancelled so nothing moves and a draw in progress carries on. The first
   * ability to claim a press cancels it, so later ones get null.
   */
  public static @Nullable PlayerRef bowKey(PlayerSwapHandItemsEvent e, PairAbility<?> owner) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().mainHand();
    if (e.isCancelled() || player.isSneaking() || held == null || held.isEmpty()
        || !(BOW.equals(held.type()) || RangedBows.CROSSBOW.equals(held.type()))
        || !owner.isEnabled() || owner.getActiveLevel(player) <= 0) {
      return null;
    }
    e.setCancelled(true);
    return player;
  }
}
