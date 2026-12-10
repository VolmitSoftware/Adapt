package art.arcane.adapt.testkit;

import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

/** Right clicks as a platform posts them. */
public final class Clicks {
  private Clicks() {
  }

  /**
   * A right click with the item in {@code hand} on the block under the player whose block use is denied, as a claim
   * plugin that only guards blocks leaves it. {@code useItem} is the item use the platform reports.
   */
  public static PlayerInteractEvent onDeniedBlock(PlayerRef player, Hand hand, UseResult useItem) {
    Loc at = player.location();
    BlockRef block = at.world().blockAt(at.blockPos().offset(0, -1, 0));
    return new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, hand, player.inventory().hand(hand), block,
        BlockFace.UP, null, UseResult.DENY, useItem);
  }
}
