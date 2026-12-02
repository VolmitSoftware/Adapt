package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Optional;

/**
 * What a sword carries from Excavation's sword pairs, as a registered item component: Barrow Blade's whetstone edge
 * (the held sword shines while it lasts) and Mud-Coated Edge's coat (hits left). Writes do nothing where items take no
 * registered components.
 */
public final class SwordCoats {
  public static final ItemComponent.Definition<String> COAT =
      ItemComponent.of(Id.adapt("excavation/sword_coat"), DataCodecs.STRING);
  private static final String WHET = "whet:";
  private static final String MUD = "mud:";

  private SwordCoats() {
  }

  /** Marks the held sword whetted until {@code untilMillis} and lights its glint; false where it took no component. */
  public static boolean whet(PlayerRef player, long untilMillis) {
    ItemRef sword = player.inventory().mainHand();
    if (!ItemKinds.isSword(sword) || sword.hasGlint() && !whetted(sword)) {
      return false;
    }
    if (!COAT.write(sword, WHET + untilMillis)) {
      return false;
    }
    sword.setGlintOverride(Boolean.TRUE);
    if (sword.itemModel() == null) {
      ItemVariants.apply(sword, ItemVariants.BARROW_WHET);
    }
    player.inventory().setMainHand(sword);
    return true;
  }

  /** Clears an expired whetstone edge from the held sword. */
  public static void dull(PlayerRef player) {
    ItemRef sword = player.inventory().mainHand();
    Optional<String> coat = COAT.read(sword);
    if (coat.isEmpty() || !coat.get().startsWith(WHET)) {
      return;
    }
    long until;
    try {
      until = Long.parseLong(coat.get().substring(WHET.length()));
    } catch (NumberFormatException malformed) {
      until = 0L;
    }
    if (until > System.currentTimeMillis()) {
      return;
    }
    COAT.remove(sword);
    sword.setGlintOverride(null);
    ItemVariants.clear(sword, ItemVariants.BARROW_WHET);
    player.inventory().setMainHand(sword);
  }

  /** Coats the held sword in mud for {@code hits} hits; false where it took no component. */
  public static boolean mud(PlayerRef player, int hits) {
    ItemRef sword = player.inventory().mainHand();
    if (!ItemKinds.isSword(sword) || whetted(sword) || !COAT.write(sword, MUD + Math.max(1, hits))) {
      return false;
    }
    coat(sword, hits);
    player.inventory().setMainHand(sword);
    return true;
  }

  /** Wears one hit off the held sword's mud coat; returns the hits left. */
  public static int wearMud(PlayerRef player) {
    ItemRef sword = player.inventory().mainHand();
    Optional<String> coat = COAT.read(sword);
    if (coat.isEmpty() || !coat.get().startsWith(MUD)) {
      return 0;
    }
    int left;
    try {
      left = Integer.parseInt(coat.get().substring(MUD.length())) - 1;
    } catch (NumberFormatException malformed) {
      left = 0;
    }
    if (left > 0) {
      COAT.write(sword, MUD + left);
    } else {
      COAT.remove(sword);
    }
    coat(sword, left);
    player.inventory().setMainHand(sword);
    return Math.max(0, left);
  }

  /** Draws the mud layer for {@code hits} left, thinning toward the guard as it wears; none once it is gone. */
  private static void coat(ItemRef sword, int hits) {
    boolean ours = sword.itemModel() == null;
    for (ItemVariants.Variant variant : ItemVariants.MUD_COAT) {
      if (ItemVariants.shows(sword, variant)) {
        ItemVariants.clear(sword, variant);
        ours = true;
      }
    }
    if (ours && hits > 0) {
      ItemVariants.apply(sword, ItemVariants.MUD_COAT.get(Math.min(ItemVariants.MUD_COAT.size(), hits) - 1));
    }
  }

  private static boolean whetted(ItemRef sword) {
    Optional<String> coat = COAT.read(sword);
    return coat.isPresent() && coat.get().startsWith(WHET);
  }
}
