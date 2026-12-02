package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Arrows caught on a shield: the item a shot leaves, tipped effects kept, and handing it to the player. */
final class CaughtArrows {
  private static final int STICK_TICKS = 10;
  private CaughtArrows() {
  }

  /**
   * Whether a blocked shot may become an item: never a trident, which stays its thrower's, nor a player's arrow that
   * could not be picked up (Infinity, creative or a multishot extra).
   */
  static boolean catchable(ProjectileRef shot) {
    return !RangedProjectiles.TRIDENT.equals(shot.type())
        && (!(shot.shooter() instanceof PlayerRef) || shot.pickupRule() == ArrowPickup.ALLOWED);
  }

  /** The arrow item the shot carries, or a plain arrow when it carries none. */
  static ItemRef item(ProjectileRef shot) {
    ItemRef carried = shot.item();
    if (carried != null && !carried.isEmpty()) {
      return carried.copyWithAmount(1);
    }
    return AdaptApi.platform().host().items().create(Id.minecraft("arrow"), 1);
  }

  /**
   * Hands the caught item over from {@code from}: where fly-ins are drawn it sticks in the shield for a moment and
   * flies in before the insert shows; elsewhere it goes straight in.
   */
  static void give(PlayerRef p, ItemRef item, Loc from) {
    if (!GuardFx.flyIn(item, from, p)) {
      give(p, item);
      return;
    }
    GuardFx.layer(p, LayerSpec.of(BlockingDeclarations.LAYER_STUCK_ARROW).item(item).forTicks(STICK_TICKS));
    if (!AdaptApi.scheduler().runEntity(p, () -> give(p, item), FlyInSpec.SINGLE.travelTicks())) {
      give(p, item);
    }
  }

  /** Puts the item in the inventory, dropping what does not fit at the player's feet. */
  static void give(PlayerRef p, ItemRef item) {
    for (ItemRef left : p.inventory().addItem(item)) {
      p.world().dropItem(p.location().position(), left);
    }
  }
}
