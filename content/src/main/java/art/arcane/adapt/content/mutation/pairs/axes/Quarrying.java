package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import java.util.ArrayList;
import java.util.List;

/**
 * Stone and ore broken by an axe ability, as the pickaxe of the axe's tier would break it, smelted as Autosmelt
 * smelts ore, and handed to the player.
 */
final class Quarrying {
  private static final Id AIR = Id.minecraft("air");

  private Quarrying() {
  }

  /** The pickaxe of the same tier as {@code axe}. */
  static Id pickaxeFor(Id axe) {
    String path = axe.isMinecraft() && axe.path().endsWith("_axe") ? axe.path() : "iron_axe";
    return Id.minecraft(path.substring(0, path.length() - "_axe".length()) + "_pickaxe");
  }

  /**
   * Breaks {@code block} as {@code player} would with the pickaxe of {@code axe}'s tier, if they may break it, and puts
   * its drops, ore smelted, into their inventory. False when it was not broken.
   */
  static boolean quarry(PlayerRef player, BlockRef block, Id axe) {
    ItemOps items = AdaptApi.platform().host().items();
    ItemRef pickaxe = items.create(pickaxeFor(axe), 1);
    Id type = block.type();
    if (block.isAir() || block.isLiquid()) {
      return false;
    }
    List<ItemRef> drops = new ArrayList<>(block.drops(pickaxe, player));
    Id ingot = PickaxeAutosmelt.getIngotFor(type);
    block.setType(AIR, true);
    for (ItemRef drop : drops) {
      ItemRef given = ingot != null && drop.type().path().startsWith("raw_") ? items.create(ingot, drop.amount()) : drop;
      AxeFidelity.flyIn(given, block.center(), player);
      for (ItemRef left : player.inventory().addItem(given)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    return true;
  }
}
