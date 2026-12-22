package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/** The composter click the Herbalism compost abilities read. */
final class HerbalismG5Parts {
  static final Id COMPOSTER = Id.minecraft("composter");

  private HerbalismG5Parts() {
  }

  /**
   * The composter this click runs a Compost Cascade on, or null. Read it before the cascade's own monitor handler, at a
   * priority under {@code MONITOR}.
   */
  static @Nullable BlockRef cascadeTarget(PlayerInteractEvent e) {
    BlockRef composter = e.clickedBlock();
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || e.useBlock() == UseResult.DENY
        || composter == null || !COMPOSTER.equals(composter.type()) || !player.isSneaking()
        || player.hasCooldown(COMPOSTER) || HerbalismParts.level(HerbalismCompostCascade.ID, player) <= 0) {
      return null;
    }
    return composter;
  }
}
