package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

/** Bare handed punches with wraps on, for the Unarmed pair tests. */
final class WrapsBench {
  private WrapsBench() {
  }

  static EntityDamageByEntityEvent punch(CraftingBench craft) {
    craft.bench.player.holding(FakeItem.empty());
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2D);
    return craft.bench.kit.hit(craft.bench.player, zombie, 2D, false);
  }
}
