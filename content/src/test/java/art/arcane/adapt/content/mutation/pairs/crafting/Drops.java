package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** A kill's drop of one type, from the drops or from the killer's inventory when a skill moved it there. */
final class Drops {
  private Drops() {
  }

  static ItemRef of(CraftingBench craft, EntityDeathEvent death, Id type) {
    for (ItemRef drop : death.drops()) {
      if (drop != null && type.equals(drop.type())) {
        return drop;
      }
    }
    for (ItemRef item : craft.bench.player.inventory().contents()) {
      if (item != null && type.equals(item.type())) {
        return item;
      }
    }
    throw new AssertionError("no " + type + " dropped");
  }
}
