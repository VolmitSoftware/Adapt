package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.content.adaptation.crafting.PortableStations;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;

/** Whether a click or a Portable Stations key press opens a Portable Table, as Portable Tables reads it. */
final class PortableUse {
  private PortableUse() {
  }

  static boolean clicks(PlayerInteractEvent e) {
    InteractAction action = e.action();
    return e.hand() == Hand.MAIN_HAND
        && (action == InteractAction.RIGHT_CLICK_AIR || action == InteractAction.LEFT_CLICK_AIR
        || action == InteractAction.LEFT_CLICK_BLOCK)
        && BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_PORTABLE_STATION);
  }

  static boolean opens(PlayerRef player) {
    return PortableStations.station(player.inventory().mainHand().type()) != null
        && Parents.learned(player, CraftingStations.ID);
  }
}
