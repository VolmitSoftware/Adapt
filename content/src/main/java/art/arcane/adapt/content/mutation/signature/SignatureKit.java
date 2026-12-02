package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** What several signatures share: the Chronos clock gesture. */
final class SignatureKit {
  static final Id CLOCK = Id.minecraft("clock");
  private static final Set<UUID> REFUSED = ConcurrentHashMap.newKeySet();

  private SignatureKit() {
  }

  /** Sneak and swap hands with a clock in either hand, the Chronos Trigger's gesture, until the trigger is rebound. */
  static boolean clockSwap(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    return BindingRoute.vanilla(player, ChronosDeclarations.TRIGGER) && player.isSneaking()
        && (CLOCK.equals(player.inventory().mainHand().type()) || CLOCK.equals(player.inventory().offHand().type()));
  }

  /** The clock gesture reached the signature, which turned it down with feedback; it keeps the swap. */
  static void refuse(PlayerRef player) {
    REFUSED.add(player.uuid());
  }

  /** Takes the swap when the signature used or refused it, so Rewind and Second Chance leave it. */
  static void settle(PlayerSwapHandItemsEvent e, boolean used) {
    if (taken(e.player(), used)) {
      e.setCancelled(true);
    }
  }

  /** Whether the signature used or refused the gesture, so the Chronos Trigger goes no further. */
  static boolean taken(PlayerRef player, boolean used) {
    return REFUSED.remove(player.uuid()) || used;
  }
}
