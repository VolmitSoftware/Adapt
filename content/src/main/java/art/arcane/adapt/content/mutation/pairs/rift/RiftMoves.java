package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.adaptation.rift.upgraded.Voidborn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;

/**
 * Tells the rift teleports apart for the Rift pair abilities: a blink, a Phase Step, a pearl or a Void Skin save. A
 * mutated Rift fuses Rift Blink into Phase Step and Void Skin into Voidborn, so pair abilities usually see Phase Step
 * blinks and Voidborn saves.
 */
public final class RiftMoves {
  private RiftMoves() {
  }

  /** A Rift Blink, not a Phase Step and not a Void Skin save. */
  public static boolean isBlink(PlayerTeleportEvent e) {
    return RiftTeleports.kind(e) == RiftTeleports.Kind.BLINK && !escaping(e.player());
  }

  /** A Phase Step blink. */
  public static boolean isPhase(PlayerTeleportEvent e) {
    return RiftTeleports.kind(e) == RiftTeleports.Kind.PHASE;
  }

  /** A thrown ender pearl landing. */
  public static boolean isPearl(PlayerTeleportEvent e) {
    return e.cause() == TeleportCause.ENDER_PEARL;
  }

  /** The blink Void Skin or Voidborn makes to save a player from a killing hit. */
  public static boolean isVoidSave(PlayerTeleportEvent e) {
    return RiftTeleports.kind(e) == RiftTeleports.Kind.BLINK && escaping(e.player());
  }

  private static boolean escaping(PlayerRef player) {
    RiftVoidSkin skin = PairAbility.owned(RiftVoidSkin.ID, RiftVoidSkin.class);
    Voidborn voidborn = PairAbility.owned(Voidborn.ID, Voidborn.class);
    return (skin != null && skin.escape.isEscaping(player)) || (voidborn != null && voidborn.escape.isEscaping(player));
  }
}
