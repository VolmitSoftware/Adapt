package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/** Telling a Compost Cascade click apart, for the abilities that feed the cascade. */
final class HerbalismG4Parts {
  static final Id COMPOSTER = Id.minecraft("composter");
  static final int FULL_COMPOSTER = 8;

  private HerbalismG4Parts() {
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
        || player.hasCooldown(COMPOSTER) || HerbalismParts.level(HerbalismCompostCascade.ID, player) <= 0
        || !BindingRoute.vanilla(player, HerbalismDeclarations.COMPOST_CASCADE)) {
      return null;
    }
    return composter;
  }

  /** The composter a press of the Compost Cascade binding runs a cascade on, or null. */
  static @Nullable BlockRef pressTarget(PlayerRef player) {
    BlockRef composter = HerbalismCompostCascade.aimedComposter(player);
    return composter == null || player.hasCooldown(COMPOSTER)
        || HerbalismParts.level(HerbalismCompostCascade.ID, player) <= 0 ? null : composter;
  }

  /** The composter's fill level, from 0 to {@link #FULL_COMPOSTER}; -1 when it is not a composter. */
  static int level(BlockRef composter) {
    String level = composter.state().property("level");
    if (level == null) {
      return -1;
    }
    try {
      return Integer.parseInt(level);
    } catch (NumberFormatException ignored) {
      return -1;
    }
  }

  /** Raises the composter by {@code levels}, at most to full; the levels that did not fit. */
  static int fill(BlockRef composter, int levels) {
    int now = level(composter);
    if (now < 0 || levels <= 0) {
      return Math.max(0, levels);
    }
    int raised = Math.min(FULL_COMPOSTER, now + levels);
    composter.setState(composter.state().with("level", Integer.toString(raised)), true);
    return levels - (raised - now);
  }
}
