package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Arrows caught on a shield: the item a shot leaves, tipped effects kept, and handing it to the player. */
final class CaughtArrows {
  private CaughtArrows() {
  }

  /** The arrow item the shot carries, or a plain arrow when it carries none. */
  static ItemRef item(ProjectileRef shot) {
    ItemRef carried = shot.item();
    if (carried != null && !carried.isEmpty()) {
      return carried.copyWithAmount(1);
    }
    return AdaptApi.platform().host().items().create(Id.minecraft("arrow"), 1);
  }

  /** Puts the item in the inventory, dropping what does not fit at the player's feet. */
  static void give(PlayerRef p, ItemRef item) {
    for (ItemRef left : p.inventory().addItem(item)) {
      p.world().dropItem(p.location().position(), left);
    }
  }
}
