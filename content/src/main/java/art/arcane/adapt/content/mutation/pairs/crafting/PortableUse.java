package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.content.adaptation.crafting.PortableStations;
import art.arcane.adapt.platform.entity.PlayerRef;

/** Whether a click opened a Portable Table, as Portable Tables reads it. */
final class PortableUse {
  private PortableUse() {
  }

  /**
   * Whether the click opened a Portable Table. Read after the click is handled: a click Crafting Stations refuses
   * (cooldown, hunger, preferences) leaves no window open.
   */
  static boolean opened(PlayerRef player) {
    return player.hasOpenContainer() && PortableStations.station(player.inventory().mainHand().type()) != null
        && Parents.learned(player, CraftingStations.ID);
  }
}
