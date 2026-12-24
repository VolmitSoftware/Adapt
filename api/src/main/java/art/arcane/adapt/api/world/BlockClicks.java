package art.arcane.adapt.api.world;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** Who a right click on a block belongs to, decided the way vanilla decides it. */
@ApiStatus.Experimental
public final class BlockClicks {
  private BlockClicks() {
  }

  /**
   * Whether vanilla gives this click to the clicked block before the held item: a right click without sneaking on a
   * block that does something when used, such as a furnace opening or a door swinging. A custom item leaves such a
   * click to the block, as a held snowball does; sneaking hands it back to the item.
   */
  public static boolean opensBlock(PlayerInteractEvent e) {
    BlockRef block = e.clickedBlock();
    return e.action() == InteractAction.RIGHT_CLICK_BLOCK && block != null && !e.player().isSneaking()
        && AdaptApi.platform().host().items().isInteractable(block.type());
  }

  /**
   * The block a click is about: the one clicked, or for a click on air the one in sight within {@code reach}. Null when
   * there is none, or when the click went to a creature in front of it or the block's use was denied.
   */
  public static @Nullable BlockRef aimed(PlayerInteractEvent e, double reach) {
    if (e.clickedBlock() != null) {
      return e.clickedBlock();
    }
    return e.blockWithheld() ? null : e.player().targetBlock(reach);
  }
}
