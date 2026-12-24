package art.arcane.adapt.engine;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.engine.adaptation.PlayerStateRegistry;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Finds the right clicks that use the held item but not the block they name: Paper posts one for a click at a creature
 * with a block behind it. The verdict is taken when the click arrives, so a block click a handler took is not one.
 *
 * <p>A block click that changed the held item is posted again with the block use denied, on its tick or the next. That
 * is the same click, not another.
 */
final class WithheldBlockClicks {
  private static final Map<UUID, Arrival> LAST = PlayerStateRegistry.newPlayerMap();

  private WithheldBlockClicks() {
  }

  /** Whether {@code click} arrived with its block use denied and is a click of its own. Every handler has to ask. */
  static boolean arrivedWithheld(PlayerInteractEvent click) {
    if (click.action() != InteractAction.RIGHT_CLICK_BLOCK) {
      return false;
    }
    UUID player = click.player().uuid();
    Arrival last = LAST.get(player);
    if (last != null && last.dispatch() == click.dispatchId()) {
      return last.withheld();
    }
    long now = AdaptCore.platform().host().currentTick();
    boolean echo = last != null && last.hand() == click.hand() && now >= last.tick() && now - last.tick() <= UseDebounce.LATE_TICKS;
    boolean withheld = !echo && click.useBlock() == UseResult.DENY;
    LAST.put(player, new Arrival(click.dispatchId(), click.hand(), echo ? last.tick() : now, withheld));
    return withheld;
  }

  private record Arrival(long dispatch, @Nullable Hand hand, long tick, boolean withheld) {
  }
}
