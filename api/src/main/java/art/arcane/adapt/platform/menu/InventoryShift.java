package art.arcane.adapt.platform.menu;

import org.jetbrains.annotations.ApiStatus;

/**
 * What a menu does when its viewer shift-clicks a stack in their own inventory below it. The host cancels the vanilla
 * move before calling it, so the stack stays where it was unless the handler takes from it.
 */
@FunctionalInterface
@ApiStatus.AvailableSince("1.0.0")
public interface InventoryShift {
  /**
   * Handles one shift-click, on the viewer's owning thread.
   *
   * @param session the menu session the click belongs to
   * @param slot the clicked slot of the viewer's inventory, numbered as {@code PlayerInventoryRef} numbers them
   */
  void shifted(MenuSession session, int slot);
}
