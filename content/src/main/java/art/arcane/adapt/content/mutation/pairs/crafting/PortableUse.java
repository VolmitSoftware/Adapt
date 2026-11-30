package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.content.adaptation.crafting.PortableStations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;

/** Whether a click opens a Portable Table, as Portable Tables reads it. */
final class PortableUse {
  private PortableUse() {
  }

  static boolean opens(PlayerInteractEvent e) {
    InteractAction action = e.action();
    return e.hand() == Hand.MAIN_HAND
        && (action == InteractAction.RIGHT_CLICK_AIR || action == InteractAction.LEFT_CLICK_AIR
        || action == InteractAction.LEFT_CLICK_BLOCK)
        && PortableStations.station(e.player().inventory().mainHand().type()) != null
        && Parents.learned(e.player(), CraftingStations.ID);
  }
}
